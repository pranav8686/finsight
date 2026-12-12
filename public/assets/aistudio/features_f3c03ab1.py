"""
Groww-style product features (Flask blueprint):
Explore home, stock + mutual-fund detail pages with charts, buy/sell (paper trading through
your MySQL stored procedures), watchlist, orders, price alerts, SIP / lumpsum calculators,
and the search API.
"""
from functools import wraps

import mysql.connector
from flask import (Blueprint, flash, jsonify, redirect, render_template,
                   request, session, url_for)

import market
from db import (ensure_asset, fetch_all, get_mysql_connection, latest_db_price,
                upsert_price)

bp = Blueprint("features", __name__)


# --------------------------------------------------------------------------- helpers
def login_required(view):
    @wraps(view)
    def wrapper(*args, **kwargs):
        if not session.get("investor_id"):
            flash("Please log in to continue.", "error")
            return redirect(url_for("login", next=request.full_path.rstrip("?")))
        return view(*args, **kwargs)
    return wrapper


def _f(v, default=0.0):
    try:
        return float(v)
    except (TypeError, ValueError):
        return default


def _back(default_endpoint="features.home"):
    target = request.form.get("back") or ""
    if target.startswith("/") and not target.startswith("//"):
        return redirect(target)
    return redirect(url_for(default_endpoint))


def _my_portfolios(cur, investor_id):
    return fetch_all(cur, "SELECT portfolio_id, portfolio_name FROM portfolio "
                          "WHERE investor_id = %s ORDER BY portfolio_name", (investor_id,))


def _stock_name(cur, symbol):
    rows = fetch_all(cur, "SELECT name FROM asset WHERE symbol = %s", (symbol,))
    return rows[0]["name"] if rows else (market.nse_name(symbol) or symbol)


# --------------------------------------------------------------------------- explore (home)
@bp.route("/explore")
def home():
    summary = None
    inv = session.get("investor_id")
    if inv:
        conn = get_mysql_connection()
        cur = conn.cursor(dictionary=True)
        try:
            row = fetch_all(cur, """
                SELECT COALESCE(SUM(h.quantity * h.avg_buy_price), 0) AS invested,
                       COALESCE(SUM(h.quantity * COALESCE(lp.close_price, h.avg_buy_price)), 0) AS current_value,
                       COUNT(h.asset_id) AS n
                FROM holding h
                JOIN portfolio p ON p.portfolio_id = h.portfolio_id
                LEFT JOIN vw_latest_price lp ON lp.asset_id = h.asset_id
                WHERE p.investor_id = %s
            """, (inv,))[0]
            invested, current = _f(row["invested"]), _f(row["current_value"])
            summary = {"invested": invested, "current": current, "n": row["n"],
                       "pnl": current - invested,
                       "pnl_pct": (current - invested) / invested * 100 if invested else 0.0}
        finally:
            cur.close()
            conn.close()
    return render_template("home.html", summary=summary)


# --------------------------------------------------------------------------- stock detail
@bp.route("/stock/<symbol>")
def stock(symbol):
    symbol = symbol.upper().strip()
    inv = session.get("investor_id")
    portfolios, in_watchlist, held_qty = [], False, 0.0
    conn = get_mysql_connection()
    cur = conn.cursor(dictionary=True)
    try:
        name = _stock_name(cur, symbol)
        if inv:
            portfolios = _my_portfolios(cur, inv)
            in_watchlist = bool(fetch_all(cur, """
                SELECT 1 FROM watchlist w JOIN asset a ON a.asset_id = w.asset_id
                WHERE w.investor_id = %s AND a.symbol = %s""", (inv, symbol)))
            held_qty = _f(fetch_all(cur, """
                SELECT COALESCE(SUM(h.quantity), 0) AS q FROM holding h
                JOIN portfolio p ON p.portfolio_id = h.portfolio_id
                JOIN asset a ON a.asset_id = h.asset_id
                WHERE p.investor_id = %s AND a.symbol = %s""", (inv, symbol))[0]["q"])
    finally:
        cur.close()
        conn.close()
    return render_template("stock.html", symbol=symbol, name=name, portfolios=portfolios,
                           in_watchlist=in_watchlist, held_qty=held_qty)


@bp.route("/api/stock/<symbol>/quote")
def api_stock_quote(symbol):
    q = market.live_quote(symbol)
    if not q:
        return jsonify({"symbol": symbol.upper(), "price": None, "error": "Live price unavailable"})
    return jsonify(q)


@bp.route("/api/history/<symbol>")
def api_history(symbol):
    return jsonify(market.history(symbol, request.args.get("range", "1y").lower()))


# --------------------------------------------------------------------------- mutual fund detail
@bp.route("/fund/<code>")
def fund(code):
    inv = session.get("investor_id")
    portfolios, in_watchlist, held_units = [], False, 0.0
    listed = market.fund_from_list(code)
    conn = get_mysql_connection()
    cur = conn.cursor(dictionary=True)
    try:
        if inv:
            portfolios = _my_portfolios(cur, inv)
            sym = f"MF{code}"
            in_watchlist = bool(fetch_all(cur, """
                SELECT 1 FROM watchlist w JOIN asset a ON a.asset_id = w.asset_id
                WHERE w.investor_id = %s AND a.symbol = %s""", (inv, sym)))
            held_units = _f(fetch_all(cur, """
                SELECT COALESCE(SUM(h.quantity), 0) AS q FROM holding h
                JOIN portfolio p ON p.portfolio_id = h.portfolio_id
                JOIN asset a ON a.asset_id = h.asset_id
                WHERE p.investor_id = %s AND a.symbol = %s""", (inv, sym))[0]["q"])
    finally:
        cur.close()
        conn.close()
    return render_template("fund.html", code=code, listed=listed, portfolios=portfolios,
                           in_watchlist=in_watchlist, held_units=held_units)


@bp.route("/api/fund/<code>")
def api_fund(code):
    detail = market.mf_detail(code)
    if detail:
        return jsonify(detail)
    listed = market.fund_from_list(code)
    if listed:        # mfapi.in unreachable: still show the latest AMFI NAV, just without history
        return jsonify({"code": str(code), "name": listed["scheme_name"], "nav": _f(listed["nav"], None),
                        "date": listed["date"], "returns": {}, "history": {}, "partial": True})
    return jsonify({"error": "Fund details unavailable right now"}), 200


# --------------------------------------------------------------------------- trading (paper)
@bp.route("/trade", methods=["POST"])
@login_required
def trade():
    inv = session["investor_id"]
    kind = request.form.get("kind", "stock")
    ref = (request.form.get("ref") or "").strip()
    txn_type = request.form.get("txn_type", "BUY")
    portfolio_id = request.form.get("portfolio_id", type=int)

    if txn_type not in ("BUY", "SELL") or not ref or not portfolio_id or kind not in ("stock", "fund"):
        flash("Invalid order.", "error")
        return _back()

    conn = get_mysql_connection()
    cur = conn.cursor()
    try:
        cur.execute("SELECT 1 FROM portfolio WHERE portfolio_id = %s AND investor_id = %s", (portfolio_id, inv))
        if not cur.fetchone():
            flash("That portfolio is not yours.", "error")
            return _back()

        if kind == "stock":
            symbol, asset_type, exchange = ref.upper(), "STOCK", "NSE"
            name = market.nse_name(symbol) or symbol
            price = market.fetch_live_price(symbol) or latest_db_price(cur, symbol) or _f(request.form.get("price"), None)
        else:
            detail = market.mf_detail(ref)
            listed = market.fund_from_list(ref)
            symbol, asset_type, exchange = f"MF{ref}", "MUTUAL_FUND", "AMFI"
            name = (detail or {}).get("name") or (listed or {}).get("scheme_name") or symbol
            price = (detail or {}).get("nav") or _f((listed or {}).get("nav"), None) or latest_db_price(cur, symbol)

        if not price or price <= 0:
            flash("Could not get a price right now - please try again in a moment.", "error")
            return _back()

        if kind == "fund" and txn_type == "BUY":
            amount = _f(request.form.get("amount"))
            qty = round(amount / price, 4)
            if amount <= 0 or qty <= 0:
                flash("Enter an amount to invest.", "error")
                return _back()
        else:
            qty = round(_f(request.form.get("quantity")), 4)
            if qty <= 0:
                flash("Enter a quantity greater than zero.", "error")
                return _back()

        if txn_type == "SELL":
            cur.execute("SELECT asset_id FROM asset WHERE symbol = %s", (symbol,))
            row = cur.fetchone()
            if not row:
                flash(f"You do not hold {symbol}.", "error")
                return _back()
            asset_id = row[0]
            upsert_price(cur, asset_id, price)
        else:
            asset_id = ensure_asset(cur, symbol, name, asset_type, exchange, price)

        proc = "add_buy_transaction" if txn_type == "BUY" else "sell_asset"
        cur.callproc(proc, [portfolio_id, asset_id, qty, price])
        conn.commit()
        unit = "units" if kind == "fund" else "shares"
        flash(f"{txn_type} order executed: {qty:g} {unit} of {symbol} at ₹{price:,.2f}.", "success")
    except mysql.connector.Error as err:
        conn.rollback()
        flash(f"Order failed: {err.msg}", "error")
    finally:
        cur.close()
        conn.close()
    return _back()


# --------------------------------------------------------------------------- watchlist
@bp.route("/watchlist")
@login_required
def watchlist():
    inv = session["investor_id"]
    conn = get_mysql_connection()
    cur = conn.cursor(dictionary=True)
    try:
        rows = fetch_all(cur, """
            SELECT w.watchlist_id, a.symbol, a.name, a.asset_type, lp.close_price AS db_price
            FROM watchlist w
            JOIN asset a ON a.asset_id = w.asset_id
            LEFT JOIN vw_latest_price lp ON lp.asset_id = a.asset_id
            WHERE w.investor_id = %s ORDER BY w.watchlist_id DESC""", (inv,))
    finally:
        cur.close()
        conn.close()

    live = market.batch_quotes([r["symbol"] for r in rows if r["asset_type"] != "MUTUAL_FUND"])
    items = []
    for r in rows:
        is_fund = r["asset_type"] == "MUTUAL_FUND"
        q = live.get(r["symbol"].upper())
        items.append({
            "id": r["watchlist_id"], "symbol": r["symbol"], "name": r["name"], "is_fund": is_fund,
            "link": url_for("features.fund", code=r["symbol"][2:]) if is_fund
                    else url_for("features.stock", symbol=r["symbol"]),
            "price": q["price"] if q else (_f(r["db_price"], None) if r["db_price"] is not None else None),
            "change_pct": q["change_pct"] if q else None,
        })
    return render_template("watchlist.html", items=items)


@bp.route("/watchlist/add", methods=["POST"])
@login_required
def watchlist_add():
    inv = session["investor_id"]
    kind = request.form.get("kind", "stock")
    ref = (request.form.get("ref") or "").strip()
    if not ref:
        flash("Enter a symbol to add.", "error")
        return _back("features.watchlist")

    conn = get_mysql_connection()
    cur = conn.cursor()
    try:
        if kind == "fund":
            listed = market.fund_from_list(ref)
            detail = market.mf_detail(ref) if not listed else None
            name = (listed or {}).get("scheme_name") or (detail or {}).get("name")
            if not name:
                flash("Unknown mutual fund code.", "error")
                return _back("features.watchlist")
            asset_id = ensure_asset(cur, f"MF{ref}", name, "MUTUAL_FUND", "AMFI",
                                    _f((listed or detail or {}).get("nav"), None))
            label = name
        else:
            symbol = ref.upper()
            cur.execute("SELECT 1 FROM asset WHERE symbol = %s", (symbol,))
            known = bool(cur.fetchone()) or market.nse_name(symbol) is not None
            if not known:
                flash(f"'{symbol}' was not found among NSE stocks.", "error")
                return _back("features.watchlist")
            asset_id = ensure_asset(cur, symbol, market.nse_name(symbol) or symbol, "STOCK", "NSE")
            label = symbol
        cur.execute("INSERT IGNORE INTO watchlist (investor_id, asset_id) VALUES (%s, %s)", (inv, asset_id))
        added = cur.rowcount
        conn.commit()
        flash(f"{label} added to your watchlist." if added else f"{label} is already in your watchlist.",
              "success" if added else "error")
    except mysql.connector.Error as err:
        conn.rollback()
        flash(f"Could not update watchlist: {err.msg}", "error")
    finally:
        cur.close()
        conn.close()
    return _back("features.watchlist")


@bp.route("/watchlist/remove", methods=["POST"])
@login_required
def watchlist_remove():
    conn = get_mysql_connection()
    cur = conn.cursor()
    try:
        cur.execute("DELETE FROM watchlist WHERE watchlist_id = %s AND investor_id = %s",
                    (request.form.get("watchlist_id", type=int), session["investor_id"]))
        conn.commit()
        flash("Removed from watchlist.", "success")
    finally:
        cur.close()
        conn.close()
    return _back("features.watchlist")


# --------------------------------------------------------------------------- orders
@bp.route("/orders")
@login_required
def orders():
    inv = session["investor_id"]
    conn = get_mysql_connection()
    cur = conn.cursor(dictionary=True)
    try:
        rows = fetch_all(cur, """
            SELECT t.txn_id, t.txn_date, t.txn_type, t.txn_status, a.symbol, a.name, a.asset_type,
                   p.portfolio_name, t.quantity, t.price, (t.quantity * t.price) AS amount
            FROM transaction_tbl t
            JOIN portfolio p ON p.portfolio_id = t.portfolio_id
            JOIN asset a ON a.asset_id = t.asset_id
            WHERE p.investor_id = %s ORDER BY t.txn_id DESC""", (inv,))
        dividends = fetch_all(cur, """
            SELECT d.record_date, a.symbol, a.name, d.amount_per_share, SUM(h.quantity) AS qty,
                   SUM(h.quantity) * d.amount_per_share AS total
            FROM dividend d
            JOIN asset a ON a.asset_id = d.asset_id
            JOIN holding h ON h.asset_id = d.asset_id
            JOIN portfolio p ON p.portfolio_id = h.portfolio_id
            WHERE p.investor_id = %s
            GROUP BY d.dividend_id, d.record_date, a.symbol, a.name, d.amount_per_share
            ORDER BY d.record_date DESC""", (inv,))
    finally:
        cur.close()
        conn.close()
    bought = sum(_f(r["amount"]) for r in rows if r["txn_type"] == "BUY")
    sold = sum(_f(r["amount"]) for r in rows if r["txn_type"] == "SELL")
    return render_template("orders.html", rows=rows, dividends=dividends, bought=bought, sold=sold,
                           dividend_total=sum(_f(d["total"]) for d in dividends))


# --------------------------------------------------------------------------- price alerts
@bp.route("/alerts")
@login_required
def alerts():
    conn = get_mysql_connection()
    cur = conn.cursor(dictionary=True)
    try:
        rows = fetch_all(cur, """
            SELECT al.alert_id, a.symbol, a.name, al.condition_type, al.threshold_value, al.is_triggered,
                   lp.close_price AS last_price
            FROM alert al
            JOIN asset a ON a.asset_id = al.asset_id
            LEFT JOIN vw_latest_price lp ON lp.asset_id = a.asset_id
            WHERE al.investor_id = %s ORDER BY al.alert_id DESC""", (session["investor_id"],))
    finally:
        cur.close()
        conn.close()
    return render_template("alerts.html", rows=rows)


@bp.route("/alerts/add", methods=["POST"])
@login_required
def alerts_add():
    symbol = (request.form.get("symbol") or "").strip().upper()
    cond = request.form.get("condition_type")
    threshold = _f(request.form.get("threshold"), None)
    if cond not in ("PRICE_ABOVE", "PRICE_BELOW") or not symbol or not threshold or threshold <= 0:
        flash("Enter a symbol, a condition and a positive price.", "error")
        return redirect(url_for("features.alerts"))
    conn = get_mysql_connection()
    cur = conn.cursor()
    try:
        cur.execute("SELECT 1 FROM asset WHERE symbol = %s", (symbol,))
        if not cur.fetchone() and market.nse_name(symbol) is None:
            flash(f"'{symbol}' was not found among NSE stocks.", "error")
            return redirect(url_for("features.alerts"))
        asset_id = ensure_asset(cur, symbol, market.nse_name(symbol) or symbol, "STOCK", "NSE")
        cur.execute("INSERT INTO alert (investor_id, asset_id, condition_type, threshold_value) "
                    "VALUES (%s, %s, %s, %s)", (session["investor_id"], asset_id, cond, threshold))
        conn.commit()
        flash(f"Alert created for {symbol}.", "success")
    finally:
        cur.close()
        conn.close()
    return redirect(url_for("features.alerts"))


@bp.route("/alerts/delete", methods=["POST"])
@login_required
def alerts_delete():
    conn = get_mysql_connection()
    cur = conn.cursor()
    try:
        cur.execute("DELETE FROM alert WHERE alert_id = %s AND investor_id = %s",
                    (request.form.get("alert_id", type=int), session["investor_id"]))
        conn.commit()
        flash("Alert deleted.", "success")
    finally:
        cur.close()
        conn.close()
    return redirect(url_for("features.alerts"))


@bp.route("/alerts/check", methods=["POST"])
@login_required
def alerts_check():
    """Compare every untriggered alert against the current live price."""
    conn = get_mysql_connection()
    cur = conn.cursor(dictionary=True)
    triggered = 0
    try:
        pending = fetch_all(cur, """
            SELECT al.alert_id, al.asset_id, a.symbol, al.condition_type, al.threshold_value
            FROM alert al JOIN asset a ON a.asset_id = al.asset_id
            WHERE al.investor_id = %s AND al.is_triggered = 0 AND a.asset_type = 'STOCK'""",
                           (session["investor_id"],))
        live = market.batch_quotes([p["symbol"] for p in pending])
        wcur = conn.cursor()
        for p in pending:
            q = live.get(p["symbol"].upper())
            if not q:
                continue
            upsert_price(wcur, p["asset_id"], q["price"])
            hit = (p["condition_type"] == "PRICE_ABOVE" and q["price"] >= _f(p["threshold_value"])) or \
                  (p["condition_type"] == "PRICE_BELOW" and q["price"] <= _f(p["threshold_value"]))
            if hit:
                wcur.execute("UPDATE alert SET is_triggered = 1 WHERE alert_id = %s", (p["alert_id"],))
                triggered += 1
        conn.commit()
        wcur.close()
    finally:
        cur.close()
        conn.close()
    flash(f"Checked {len(pending)} alert(s) against live prices - {triggered} triggered.",
          "success")
    return redirect(url_for("features.alerts"))


# --------------------------------------------------------------------------- calculators + search
@bp.route("/calculators")
def calculators():
    return render_template("calculators.html")


@bp.route("/api/search")
def api_search():
    q = (request.args.get("q") or "").strip()
    if len(q) < 2:
        return jsonify({"stocks": [], "funds": []})
    return jsonify({
        "stocks": market.search_stocks(q, 6),
        "funds": [{"code": f["scheme_code"], "name": f["scheme_name"], "nav": f["nav"]}
                  for f in market.search_funds(q, 6)],
    })
