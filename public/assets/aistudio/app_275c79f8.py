"""
FinSight - Market explorer and research data
=============================================================================
Flask web app on top of MySQL (relational core, stored procedures, views, triggers)
and MongoDB (news sentiment + activity logs).

    pip install -r requirements.txt
    python app.py            ->  http://127.0.0.1:5000

First run: if the MySQL password is wrong/missing you are asked for it once (see config.py).

Pages
  /explore     Explore (indices, top movers, search)      /markets   Stocks & funds browser
  /stock/<sym> Stock detail + chart + trade               /fund/<code> Mutual fund detail + NAV chart + invest
  /watchlist   /orders   /alerts   /calculators          /dbms   Research data
"""
from flask import (Flask, render_template, request, redirect, url_for, flash,
                   jsonify, session)
import mysql.connector
import random

import config
import market
import features
import studio
import research
import replay
import xray
import portfolio
import community
import finance
import lab
from db import (get_mysql_connection, get_mongo_db, fetch_all, ensure_db_access,
                run_migrations, upsert_price)
from werkzeug.security import generate_password_hash, check_password_hash

app = Flask(__name__)
app.secret_key = config.CFG["secret_key"]
app.register_blueprint(features.bp)
app.register_blueprint(studio.bp)
app.register_blueprint(research.bp)
app.register_blueprint(replay.bp)
app.register_blueprint(xray.bp)
app.register_blueprint(portfolio.bp)
app.register_blueprint(community.bp)
app.register_blueprint(finance.bp)
app.register_blueprint(lab.bp)


def _safe_next():
    """Only allow redirects to local paths (blocks open-redirect tricks)."""
    target = request.args.get("next") or request.form.get("next") or ""
    return target if target.startswith("/") and not target.startswith("//") else None


@app.errorhandler(mysql.connector.Error)
def handle_db_error(err):
    if getattr(err, "errno", None) == 1045:          # wrong / missing MySQL password
        return redirect(url_for("setup_db"))
    return ("<h2 style='font-family:sans-serif'>Database error</h2>"
            f"<p style='font-family:sans-serif'>{err}</p>"
            "<p style='font-family:sans-serif'>Check that MySQL is running and that the <code>finsight</code> database "
            "exists (run <code>setup/00_ALL_IN_ONE_mysql.sql</code> in MySQL Workbench).</p>"), 500


_db_state = {"ok": False}


@app.before_request
def check_database_first():
    """Until MySQL accepts our login, send every page view to the password page."""
    if (request.blueprint in ("studio", "research", "replay", "xray", "portfolio", "community", "finance", "lab") or _db_state["ok"]
            or request.endpoint in ("setup_db", "static") or request.path.startswith("/api/")):
        return None
    try:
        get_mysql_connection().close()
        _db_state["ok"] = True
    except mysql.connector.Error as err:
        if err.errno == 1045:
            return redirect(url_for("setup_db"))
    return None


@app.route("/setup-db", methods=["GET", "POST"])
def setup_db():
    """Type the MySQL password in the browser (works even when the app was started without a terminal)."""
    error = None
    if request.method == "POST":
        user = (request.form.get("user") or config.CFG["mysql_user"]).strip()
        pw = request.form.get("password", "")
        previous = (config.CFG["mysql_user"], config.CFG["mysql_password"])
        config.CFG.update(mysql_user=user, mysql_password=pw)
        try:
            get_mysql_connection().close()
        except mysql.connector.Error as exc:
            config.CFG.update(mysql_user=previous[0], mysql_password=previous[1])
            error = ("The database 'finsight' does not exist yet - run setup/00_ALL_IN_ONE_mysql.sql in MySQL Workbench first."
                     if exc.errno == 1049 else (exc.msg or str(exc)))
        else:
            if request.form.get("remember"):
                config.save_local(mysql_user=user, mysql_password=pw)
            run_migrations()
            flash("Connected to MySQL.", "success")
            return redirect(url_for("features.home"))
    return render_template("db_setup.html", error=error, user=config.CFG["mysql_user"])


@app.route("/dbms")
def dashboard():
    data = {}

    # ---------------- MySQL: Overview stats ----------------
    conn = get_mysql_connection()
    cursor = conn.cursor(dictionary=True)

    data["overview"] = {
        "investors": fetch_all(cursor, "SELECT COUNT(*) AS cnt FROM investor")[0]["cnt"],
        "portfolios": fetch_all(cursor, "SELECT COUNT(*) AS cnt FROM portfolio")[0]["cnt"],
        "assets": fetch_all(cursor, "SELECT COUNT(*) AS cnt FROM asset")[0]["cnt"],
        "transactions": fetch_all(cursor, "SELECT COUNT(*) AS cnt FROM transaction_tbl")[0]["cnt"],
        "total_invested": fetch_all(cursor, """
            SELECT ROUND(SUM(quantity * avg_buy_price), 2) AS total FROM holding
        """)[0]["total"],
    }

    # ---------------- MySQL: Portfolio summary (uses the view) ----------------
    data["portfolios"] = fetch_all(cursor, """
        SELECT portfolio_name, investor_name, num_assets, total_invested
        FROM vw_portfolio_summary
        ORDER BY total_invested DESC
    """)

    # ---------------- MySQL: Holding detail (uses the view) ----------------
    data["holdings"] = fetch_all(cursor, """
        SELECT investor_name, portfolio_name, symbol, sector_name, quantity, invested_value
        FROM vw_holding_detail
        ORDER BY invested_value DESC
        LIMIT 15
    """)

    # ---------------- MySQL: Featured queries ----------------

    # Join: assets by sector
    data["q_assets_by_sector"] = fetch_all(cursor, """
        SELECT a.symbol, a.name, a.asset_type, s.sector_name
        FROM asset a
        JOIN sector s ON a.sector_id = s.sector_id
        ORDER BY s.sector_name
    """)

    # Aggregate: total invested per sector
    data["q_sector_totals"] = fetch_all(cursor, """
        SELECT s.sector_name,
               COUNT(DISTINCT a.asset_id) AS num_assets,
               ROUND(SUM(h.quantity * h.avg_buy_price), 2) AS total_invested
        FROM sector s
        JOIN asset a ON s.sector_id = a.sector_id
        JOIN holding h ON a.asset_id = h.asset_id
        GROUP BY s.sector_id, s.sector_name
        ORDER BY total_invested DESC
    """)

    # Subquery: investors above average total transaction value
    data["q_top_investors"] = fetch_all(cursor, """
        SELECT i.name, ROUND(SUM(t.quantity * t.price), 2) AS total_txn_value
        FROM investor i
        JOIN portfolio p ON i.investor_id = p.investor_id
        JOIN transaction_tbl t ON p.portfolio_id = t.portfolio_id
        GROUP BY i.investor_id, i.name
        HAVING SUM(t.quantity * t.price) > (
            SELECT AVG(txn_val) FROM (
                SELECT SUM(t2.quantity * t2.price) AS txn_val
                FROM transaction_tbl t2
                JOIN portfolio p2 ON t2.portfolio_id = p2.portfolio_id
                GROUP BY p2.investor_id
            ) AS sub
        )
        ORDER BY total_txn_value DESC
    """)

    # ---------------- MySQL: dropdown data for the write-forms ----------------
    data["portfolio_list"] = fetch_all(cursor, """
        SELECT portfolio_id, portfolio_name FROM portfolio ORDER BY portfolio_name
    """)
    data["asset_list"] = fetch_all(cursor, """
        SELECT asset_id, symbol, name FROM asset ORDER BY symbol
    """)
    data["investor_list"] = fetch_all(cursor, """
        SELECT investor_id, name, kyc_status FROM investor ORDER BY name
    """)

    # ---------------- MySQL: "My Portfolio" (personalized, Groww-style) ----------------
    if "investor_id" in session:
        my_id = session["investor_id"]
        data["logged_in"] = True
        data["investor_name"] = session.get("investor_name")

        data["my_holdings"] = fetch_all(cursor, """
            WITH ranked_prices AS (
                SELECT asset_id, price_date, close_price,
                       ROW_NUMBER() OVER (PARTITION BY asset_id ORDER BY price_date DESC, price_id DESC) AS rn
                FROM market_price
            )
            SELECT
                h.portfolio_id, p.portfolio_name, a.asset_id, a.symbol, a.name AS asset_name,
                COALESCE(s.sector_name, 'Other') AS sector_name,
                h.quantity, h.avg_buy_price,
                (h.quantity * h.avg_buy_price) AS invested_value,
                cur.close_price AS current_price,
                prev.close_price AS prev_close,
                (h.quantity * COALESCE(cur.close_price, h.avg_buy_price)) AS current_value,
                ((COALESCE(cur.close_price, h.avg_buy_price) - h.avg_buy_price) * h.quantity) AS gain_loss,
                CASE WHEN h.avg_buy_price > 0
                     THEN ((COALESCE(cur.close_price, h.avg_buy_price) - h.avg_buy_price) / h.avg_buy_price * 100)
                     ELSE 0 END AS gain_loss_pct,
                CASE WHEN prev.close_price > 0 AND cur.close_price IS NOT NULL
                     THEN ((cur.close_price - prev.close_price) / prev.close_price * 100)
                     ELSE 0 END AS day_change_pct
            FROM holding h
            JOIN portfolio p ON h.portfolio_id = p.portfolio_id
            JOIN asset a ON h.asset_id = a.asset_id
            LEFT JOIN sector s ON a.sector_id = s.sector_id
            LEFT JOIN ranked_prices cur ON cur.asset_id = a.asset_id AND cur.rn = 1
            LEFT JOIN ranked_prices prev ON prev.asset_id = a.asset_id AND prev.rn = 2
            WHERE p.investor_id = %s
            ORDER BY current_value DESC
        """, (my_id,))

        total_invested = sum(float(h["invested_value"]) for h in data["my_holdings"])
        total_current = sum(float(h["current_value"]) for h in data["my_holdings"])
        total_gain_loss = total_current - total_invested
        total_gain_loss_pct = (total_gain_loss / total_invested * 100) if total_invested else 0

        day_change_value = sum(
            float(h["current_value"]) * (float(h["day_change_pct"] or 0) / 100)
            for h in data["my_holdings"]
        )
        day_change_pct = (day_change_value / total_current * 100) if total_current else 0

        data["my_total_invested"] = total_invested
        data["my_total_current"] = total_current
        data["my_gain_loss"] = total_gain_loss
        data["my_gain_loss_pct"] = total_gain_loss_pct
        data["my_day_change"] = day_change_value
        data["my_day_change_pct"] = day_change_pct

        # Sector allocation for the donut chart (aggregate in Python -- simpler
        # than a second DB round trip, and the dataset is tiny)
        sector_alloc = {}
        for h in data["my_holdings"]:
            sector_alloc[h["sector_name"]] = sector_alloc.get(h["sector_name"], 0) + float(h["current_value"])
        data["my_sector_alloc"] = [{"label": k, "value": round(v, 2)} for k, v in sector_alloc.items()]

        # My own portfolios only, for the transaction form dropdown
        data["my_portfolio_list"] = fetch_all(cursor, """
            SELECT portfolio_id, portfolio_name FROM portfolio WHERE investor_id = %s ORDER BY portfolio_name
        """, (my_id,))
    else:
        data["logged_in"] = False

    cursor.close()
    conn.close()

    # ---------------- MongoDB: News sentiment ----------------
    data.update(news=[], sentiment_by_ticker=[], activity_by_type=[], news_count=0,
                activity_count=0, mongo_ok=True)
    try:
        mongo_db = get_mongo_db()

        data["news"] = list(mongo_db.news_sentiment.find(
            {}, {"_id": 0}
        ).sort("published_at", -1))

        sentiment_pipeline = [
            {"$unwind": "$tickers"},
            {"$group": {
                "_id": "$tickers",
                "avg_sentiment": {"$avg": "$sentiment_score"},
                "num_articles": {"$sum": 1}
            }},
            {"$sort": {"avg_sentiment": -1}}
        ]
        data["sentiment_by_ticker"] = list(mongo_db.news_sentiment.aggregate(sentiment_pipeline))

        activity_pipeline = [
            {"$group": {"_id": "$action_type", "count": {"$sum": 1}}},
            {"$sort": {"count": -1}}
        ]
        data["activity_by_type"] = list(mongo_db.user_activity_log.aggregate(activity_pipeline))

        data["news_count"] = mongo_db.news_sentiment.count_documents({})
        data["activity_count"] = mongo_db.user_activity_log.count_documents({})
    except Exception as exc:          # MongoDB off: keep the rest of the console working
        print(f"[mongo] unavailable: {type(exc).__name__}: {exc}")
        data["mongo_ok"] = False

    return render_template("index.html", data=data)


# ============================================================
# MARKETS - browse NSE stocks and every mutual fund scheme
# ============================================================

@app.route("/markets")
def markets():
    return render_template("markets.html")


@app.route("/api/nse-stocks")
def api_nse_stocks():
    q = request.args.get("q", "")
    results = market.search_stocks(q, 50)
    return jsonify({"results": results, "total_available": len(market.get_nse_equity_list()),
                    "source": market.nse_source()})


@app.route("/api/mf-schemes")
def api_mf_schemes():
    q = request.args.get("q", "")
    results = market.search_funds(q, 50)
    return jsonify({"results": results, "total_available": len(market.get_amfi_nav_list()),
                    "source": market.amfi_source()})


@app.route("/api/quote/<symbol>")
def api_quote(symbol):
    q = market.live_quote(symbol)
    if not q:
        return jsonify({"symbol": symbol, "price": None, "error": "Could not fetch live price"})
    return jsonify({"symbol": symbol, "price": q["price"], "fetched_at": q["fetched_at"]})


@app.route("/api/market-pulse")
def market_pulse():
    return jsonify(market.pulse())


# ============================================================
# LIVE PRICE REFRESH (console)
# ============================================================

@app.route("/fetch-live-prices", methods=["POST"])
def fetch_live_prices():
    """Pull current NSE prices for every stock asset (one batch call) into market_price."""
    conn = get_mysql_connection()
    cursor = conn.cursor(dictionary=True)
    assets = fetch_all(cursor, "SELECT asset_id, symbol FROM asset WHERE asset_type IN ('STOCK', 'ETF')")
    quotes = market.batch_quotes([a["symbol"] for a in assets])

    wcur = conn.cursor()
    updated, failed = 0, []
    for a in assets:
        q = quotes.get(a["symbol"].upper())
        if not q:
            failed.append(a["symbol"])
            continue
        upsert_price(wcur, a["asset_id"], q["price"])
        updated += 1
    conn.commit()
    wcur.close()
    cursor.close()
    conn.close()

    if failed:
        flash(f"Fetched {updated} live prices. Could not fetch: {', '.join(failed)}", "error")
    else:
        flash(f"Fetched {updated} real live prices from Yahoo Finance (NSE).", "success")
    return redirect(url_for("dashboard"))


# ============================================================
# AUTH ROUTES
# ============================================================

@app.route("/signup", methods=["GET", "POST"])
def signup():
    if request.method == "GET":
        return render_template("signup.html")

    name = request.form.get("name", "").strip()
    email = request.form.get("email", "").strip().lower()
    phone = request.form.get("phone", "").strip()
    dob = request.form.get("dob") or None
    risk_profile = request.form.get("risk_profile", "MEDIUM")
    password = request.form.get("password", "")
    confirm_password = request.form.get("confirm_password", "")

    if not all([name, email, password]):
        flash("Name, email, and password are required.", "error")
        return redirect(url_for("signup"))

    if password != confirm_password:
        flash("Passwords do not match.", "error")
        return redirect(url_for("signup"))

    conn = get_mysql_connection()
    cursor = conn.cursor(dictionary=True)

    try:
        existing = fetch_all(cursor, "SELECT investor_id FROM investor WHERE email = %s", (email,))
        if existing:
            flash("An account with that email already exists. Try logging in instead.", "error")
            return redirect(url_for("signup"))

        password_hash = generate_password_hash(password)

        cursor.execute("""
            INSERT INTO investor (name, email, phone, dob, kyc_status, risk_profile, password_hash)
            VALUES (%s, %s, %s, %s, 'PENDING', %s, %s)
        """, (name, email, phone or None, dob, risk_profile, password_hash))
        new_investor_id = cursor.lastrowid

        # Give the new investor a starter portfolio so they have somewhere
        # to hold assets right away (My Portfolio would otherwise be empty
        # with no way to buy into it, since transactions need a portfolio_id)
        cursor.execute("""
            INSERT INTO portfolio (investor_id, portfolio_name, strategy_type)
            VALUES (%s, 'My First Portfolio', 'GROWTH')
        """, (new_investor_id,))

        conn.commit()

        session["investor_id"] = new_investor_id
        session["investor_name"] = name

        flash(f"Welcome to FinSight, {name}! Your account and starter portfolio are ready.", "success")
        return redirect(_safe_next() or url_for("features.home"))

    except mysql.connector.Error as err:
        conn.rollback()
        flash(f"Signup failed: {err.msg}", "error")
        return redirect(url_for("signup"))
    finally:
        cursor.close()
        conn.close()


@app.route("/login", methods=["GET", "POST"])
def login():
    if request.method == "GET":
        demo_email = None
        if config.CFG.get("demo_password"):
            try:
                conn = get_mysql_connection()
                cur = conn.cursor()
                cur.execute("SELECT email FROM investor WHERE password_hash IS NOT NULL ORDER BY investor_id LIMIT 1")
                row = cur.fetchone()
                demo_email = row[0] if row else None
                cur.close()
                conn.close()
            except Exception:
                pass
        return render_template("login.html", demo_email=demo_email,
                               demo_password=config.CFG.get("demo_password"))

    email = request.form.get("email", "").strip().lower()
    password = request.form.get("password", "")

    conn = get_mysql_connection()
    cursor = conn.cursor(dictionary=True)
    rows = fetch_all(cursor, "SELECT investor_id, name, password_hash FROM investor WHERE email = %s", (email,))
    cursor.close()
    conn.close()

    if not rows or not rows[0]["password_hash"] or not check_password_hash(rows[0]["password_hash"], password):
        flash("Incorrect email or password.", "error")
        return redirect(url_for("login", next=_safe_next()))

    session["investor_id"] = rows[0]["investor_id"]
    session["investor_name"] = rows[0]["name"]

    flash(f"Welcome back, {rows[0]['name']}.", "success")
    return redirect(_safe_next() or url_for("features.home"))


@app.route("/logout")
def logout():
    session.clear()
    flash("You've been logged out.", "success")
    return redirect(url_for("features.home"))


# ============================================================
# WRITE ROUTES -- these actually modify the database
# ============================================================

@app.route("/simulate-market", methods=["POST"])
def simulate_market():
    """
    Simulates a live market tick: nudges every asset's latest close price
    by a small random percentage (like real intraday movement), and
    inserts/updates today's market_price row for each asset.
    """
    conn = get_mysql_connection()
    cursor = conn.cursor(dictionary=True)

    assets = fetch_all(cursor, "SELECT asset_id FROM asset")

    for a in assets:
        asset_id = a["asset_id"]

        latest = fetch_all(cursor, """
            SELECT close_price FROM market_price
            WHERE asset_id = %s ORDER BY price_date DESC, price_id DESC LIMIT 1
        """, (asset_id,))

        if not latest:
            continue  # skip assets with no price history yet

        old_price = float(latest[0]["close_price"])
        # Random walk: +/- up to 2%
        new_price = round(old_price * random.uniform(0.98, 1.02), 2)
        volume_tick = random.randint(100, 5000)

        cursor.execute("""
            INSERT INTO market_price (asset_id, price_date, open_price, high_price, low_price, close_price, volume)
            VALUES (%s, CURDATE(), %s, %s, %s, %s, %s)
            ON DUPLICATE KEY UPDATE
                close_price = VALUES(close_price),
                high_price  = GREATEST(high_price, VALUES(close_price)),
                low_price   = LEAST(low_price, VALUES(close_price)),
                volume      = volume + VALUES(volume)
        """, (asset_id, old_price, new_price, new_price, new_price, volume_tick))

    conn.commit()
    cursor.close()
    conn.close()

    flash("Market tick simulated \u2014 prices updated.", "success")
    return redirect(url_for("dashboard"))


@app.route("/add-transaction", methods=["POST"])
def add_transaction():
    """
    Places a real BUY or SELL transaction by calling the stored procedures
    you built in 06_PLSQL (add_buy_transaction / sell_asset).
    """
    portfolio_id = request.form.get("portfolio_id", type=int)
    asset_id = request.form.get("asset_id", type=int)
    txn_type = request.form.get("txn_type")
    quantity = request.form.get("quantity", type=float)
    price = request.form.get("price", type=float)

    if not all([portfolio_id, asset_id, txn_type, quantity, price]):
        flash("All fields are required to place a transaction.", "error")
        return redirect(url_for("dashboard"))

    conn = get_mysql_connection()
    cursor = conn.cursor()

    try:
        if txn_type == "BUY":
            cursor.callproc("add_buy_transaction", [portfolio_id, asset_id, quantity, price])
        elif txn_type == "SELL":
            cursor.callproc("sell_asset", [portfolio_id, asset_id, quantity, price])
        else:
            raise ValueError("Invalid transaction type")

        conn.commit()
        flash(f"{txn_type} transaction placed successfully.", "success")
    except mysql.connector.Error as err:
        conn.rollback()
        flash(f"Transaction failed: {err.msg}", "error")
    finally:
        cursor.close()
        conn.close()

    return redirect(url_for("dashboard"))


@app.route("/update-kyc", methods=["POST"])
def update_kyc():
    """
    Updates an investor's KYC status directly through the updatable
    vw_investor_kyc view from 07_Views -- demonstrates a live edit
    flowing through a view rather than the base table directly.
    """
    investor_id = request.form.get("investor_id", type=int)
    kyc_status = request.form.get("kyc_status")

    if not investor_id or kyc_status not in ("PENDING", "VERIFIED", "REJECTED"):
        flash("Invalid KYC update request.", "error")
        return redirect(url_for("dashboard"))

    conn = get_mysql_connection()
    cursor = conn.cursor()
    cursor.execute(
        "UPDATE vw_investor_kyc SET kyc_status = %s WHERE investor_id = %s",
        (kyc_status, investor_id)
    )
    conn.commit()
    cursor.close()
    conn.close()

    flash("Investor KYC status updated.", "success")
    return redirect(url_for("dashboard"))


def init():
    """Check the database connection (asking for the password if needed) and run migrations."""
    if ensure_db_access():
        run_migrations()


if __name__ == "__main__":
    init()
    print("\nFinSight is running ->  http://127.0.0.1:5000   (Ctrl+C to stop)\n")
    app.run(use_reloader=False)

