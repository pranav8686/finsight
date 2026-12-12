"""Deterministic market replay and persistent paper portfolios."""
import csv
import io
import math
import os
import secrets
import sqlite3
from decimal import Decimal, InvalidOperation
from contextlib import closing
from pathlib import Path

from flask import Blueprint, current_app, abort, flash, redirect, render_template, request, session, url_for

bp = Blueprint("studio", __name__)
STARTING_CASH = 10_000_000  # paise
ASSETS = {
    "RELIANCE": ("Reliance Industries", "Energy", 148250),
    "TCS": ("Tata Consultancy Services", "Technology", 359175),
    "HDFCBANK": ("HDFC Bank", "Financials", 184620),
    "INFY": ("Infosys", "Technology", 161835),
    "TATAMOTORS": ("Tata Motors (legacy replay)", "Automotive", 72840),
    "SUNPHARMA": ("Sun Pharma", "Healthcare", 168755),
    "NIFTYBEES": ("Nifty 50 ETF", "Index ETF", 26830),
}
# Append instruments so legacy replay paths retain their symbol index.
FUNDS = {
    "UTI-N50": ("UTI Nifty 50 Index Fund", "Index mutual fund", 17000),
    "PPFAS-FLEXI": ("Parag Parikh Flexi Cap Fund", "Flexi-cap mutual fund", 9000),
    "HDFC-MID": ("HDFC Mid Cap Fund", "Mid-cap mutual fund", 19000),
}
ASSETS.update({
    "ICICIBANK": ("ICICI Bank", "Financials", 139000),
    "BHARTIARTL": ("Bharti Airtel", "Telecom", 190000),
    "ITC": ("ITC", "Consumer staples", 42500),
    "LT": ("Larsen & Toubro", "Industrials", 365000),
    "MARUTI": ("Maruti Suzuki", "Automotive", 1420000),
    "HINDUNILVR": ("Hindustan Unilever", "Consumer staples", 250000),
    **FUNDS,
    "TMPV": ("Tata Motors Passenger Vehicles", "Automotive", 40000),
    "TMCV": ("Tata Motors Commercial Vehicles", "Automotive", 35000),
})
SCENARIOS = {
    "baseline": ("Market replay", {}),
    "risk_off": ("Market sell-off", dict.fromkeys(ASSETS, -0.10)),
    "tech": ("Technology rally", {"TCS": 0.12, "INFY": 0.16}),
    "energy": ("Energy shock", {"RELIANCE": -0.18, "TATAMOTORS": -0.06}),
}


def connect():
    path = os.environ.get("FINSIGHT_PAPER_DB", Path(__file__).with_name("paper.local.sqlite3"))
    db = sqlite3.connect(path, timeout=10)
    db.row_factory = sqlite3.Row
    db.executescript("""
        CREATE TABLE IF NOT EXISTS accounts (
            id TEXT PRIMARY KEY, cash INTEGER NOT NULL CHECK(cash >= 0), day INTEGER NOT NULL
        );
        CREATE TABLE IF NOT EXISTS holdings (
            account TEXT NOT NULL, symbol TEXT NOT NULL,
            qty INTEGER NOT NULL CHECK(qty >= 0), cost INTEGER NOT NULL CHECK(cost >= 0),
            PRIMARY KEY(account, symbol)
        );
        CREATE TABLE IF NOT EXISTS trades (
            token TEXT PRIMARY KEY, account TEXT NOT NULL, day INTEGER NOT NULL,
            symbol TEXT NOT NULL, side TEXT NOT NULL, qty INTEGER NOT NULL,
            price INTEGER NOT NULL, cash_after INTEGER NOT NULL, realized INTEGER NOT NULL
        );
        CREATE TABLE IF NOT EXISTS alerts (
            id INTEGER PRIMARY KEY, account TEXT NOT NULL, symbol TEXT NOT NULL,
            direction TEXT NOT NULL CHECK(direction IN ('above', 'below')),
            target INTEGER NOT NULL CHECK(target > 0), triggered_day INTEGER
        );
        CREATE TABLE IF NOT EXISTS wallet_flows (
            account TEXT NOT NULL, reference TEXT NOT NULL, amount INTEGER NOT NULL,
            kind TEXT NOT NULL, balance INTEGER NOT NULL, created TEXT DEFAULT CURRENT_TIMESTAMP,
            PRIMARY KEY(account,reference)
        );
        CREATE TABLE IF NOT EXISTS wallet_orders (
            id TEXT PRIMARY KEY, account TEXT NOT NULL, amount INTEGER NOT NULL
        );
        CREATE INDEX IF NOT EXISTS alert_account ON alerts(account, triggered_day);
        CREATE INDEX IF NOT EXISTS trade_history ON trades(account, day);
    """)
    return db


def price(symbol, day):
    index = list(ASSETS).index(symbol)
    baseline = ASSETS[symbol][2]
    movement = 0.0015 * day + 0.033 * math.sin(day / 2.7 + index) + 0.019 * math.sin(day * 0.81)
    return round(baseline * (1 + movement))


def account_id():
    if "studio_id" not in session:
        session["studio_id"] = secrets.token_hex(24)
    return session["studio_id"]


def ensure_account(db, owner):
    db.execute("INSERT OR IGNORE INTO accounts VALUES (?, ?, 12)", (owner, STARTING_CASH))


@bp.app_template_filter("rupees")
def rupees(paise):
    whole, fraction = divmod(abs(paise), 100)
    digits = str(whole)
    tail = digits[-3:]
    head = digits[:-3]
    while head:
        tail = head[-2:] + "," + tail
        head = head[:-2]
    sign = "−" if paise < 0 else ""
    return f"{sign}₹{tail}.{fraction:02d}"


@bp.get("/")
def overview():
    owner = account_id()
    csrf = session.setdefault("studio_csrf", secrets.token_hex(24))
    symbol = request.args.get("symbol", "RELIANCE")
    scenario = request.args.get("scenario", "baseline")
    symbol = symbol if symbol in ASSETS else "RELIANCE"
    scenario = scenario if scenario in SCENARIOS else "baseline"
    with closing(connect()) as db, db:
        ensure_account(db, owner)
        account = db.execute("SELECT * FROM accounts WHERE id = ?", (owner,)).fetchone()
        holdings = db.execute("SELECT * FROM holdings WHERE account = ? AND qty > 0", (owner,)).fetchall()
        history = db.execute("SELECT * FROM trades WHERE account = ? ORDER BY day, rowid", (owner,)).fetchall()
        orders = history[-12:][::-1]
        alerts = db.execute("SELECT * FROM alerts WHERE account = ? ORDER BY id DESC", (owner,)).fetchall()
        realized = db.execute("SELECT COALESCE(SUM(realized), 0) FROM trades WHERE account = ?", (owner,)).fetchone()[0]
    day = account["day"]
    visible = {ticker: item for ticker, item in ASSETS.items()
               if ticker != "TATAMOTORS" or any(row["symbol"] == ticker for row in holdings)}
    if symbol not in visible:
        symbol = "RELIANCE"
    quotes = {ticker: price(ticker, day) for ticker in ASSETS}
    positions = [{**dict(row), "value": row["qty"] * quotes[row["symbol"]]} for row in holdings]
    invested = sum(row["value"] for row in positions)
    cost = sum(row["cost"] for row in positions)
    impacts = SCENARIOS[scenario][1]
    scenario_delta = sum(round(row["value"] * impacts.get(row["symbol"], 0)) for row in positions)
    sectors = {}
    for row in positions:
        sector = ASSETS[row["symbol"]][1]
        sectors[sector] = sectors.get(sector, 0) + row["value"]
    market = [(ticker, *asset[:2], quotes[ticker],
               100 * (quotes[ticker] / price(ticker, day - 1) - 1)) for ticker, asset in visible.items()]
    days = range(max(0, day - 29), day + 1)
    series = {ticker: [price(ticker, point) for point in days] for ticker in (symbol, "NIFTYBEES")}
    selected = next((row for row in positions if row["symbol"] == symbol), None)
    closes = series[symbol]
    swings = [abs(b / a - 1) * 100 for a, b in zip(closes, closes[1:])]
    swing = sum(swings) / len(swings) if swings else 0
    equity_series = portfolio_curve(history, day)
    return render_template("studio.html", account=account, assets=visible, market=market,
                           selected=selected, swing=swing, risk_level="High" if swing >= 2 else "Moderate" if swing >= 1 else "Low",
                           funds=FUNDS, positions=positions, orders=orders, alerts=alerts, realized=realized,
                           invested=invested, cost=cost, sectors=sectors,
                           scenarios=SCENARIOS, scenario=scenario, scenario_delta=scenario_delta,
                           symbol=symbol, quotes=quotes, series=series, starting_cash=STARTING_CASH,
                           csrf=csrf, trade_token=secrets.token_hex(24),
                           has_market_explorer="features.home" in current_app.view_functions,
                           equity_series=equity_series, history_benchmark=[price("NIFTYBEES", point) for point in range(day + 1)])


def portfolio_curve(history, current_day):
    cash = STARTING_CASH
    units = {}
    trades = iter(history)
    trade = next(trades, None)
    curve = []
    for day in range(current_day + 1):
        while trade is not None and trade["day"] == day:
            symbol = trade["symbol"]
            delta = trade["qty"] if trade["side"] == "BUY" else -trade["qty"]
            units[symbol] = units.get(symbol, 0) + delta
            cash -= delta * trade["price"]
            trade = next(trades, None)
        curve.append(cash + sum(qty * price(symbol, day) for symbol, qty in units.items()))
    return curve


@bp.post("/paper")
def paper():
    csrf = session.get("studio_csrf")
    if not csrf or not secrets.compare_digest(csrf, request.form.get("csrf", "")):
        abort(403)
    owner = account_id()
    action = request.form.get("action")
    symbol = request.form.get("symbol", "RELIANCE")
    if symbol not in ASSETS:
        abort(400)
    if symbol == "TATAMOTORS" and action in ("BUY", "add_alert"):
        flash("This legacy instrument is closed to new positions.", "error")
        return redirect(url_for("studio.overview"))
    try:
        with closing(connect()) as db, db:
            db.execute("BEGIN IMMEDIATE")
            ensure_account(db, owner)
            account = db.execute("SELECT * FROM accounts WHERE id = ?", (owner,)).fetchone()
            if action == "advance":
                expected_day = request.form.get("day", type=int)
                if account["day"] == expected_day and expected_day < 365:
                    next_day = expected_day + 1
                    db.execute("UPDATE accounts SET day = ? WHERE id = ?", (next_day, owner))
                    triggered = 0
                    for ticker in ASSETS:
                        quote = price(ticker, next_day)
                        changes = db.execute("""
                            UPDATE alerts SET triggered_day = ?
                            WHERE account = ? AND symbol = ? AND triggered_day IS NULL
                            AND ((direction = 'above' AND target <= ?) OR (direction = 'below' AND target >= ?))
                        """, (next_day, owner, ticker, quote, quote))
                        triggered += changes.rowcount
                    if triggered:
                        flash(f"Price alerts triggered: {triggered}.", "success")
            elif action == "add_alert":
                direction = request.form.get("direction")
                target = parse_target(request.form.get("target", ""))
                if direction not in ("above", "below"):
                    abort(400)
                quote = price(symbol, account["day"])
                triggered = account["day"] if (direction == "above" and quote >= target
                                               or direction == "below" and quote <= target) else None
                db.execute("INSERT INTO alerts(account, symbol, direction, target, triggered_day) VALUES (?, ?, ?, ?, ?)",
                           (owner, symbol, direction, target, triggered))
                flash("Price alert saved.", "success")
            elif action == "remove_alert":
                db.execute("DELETE FROM alerts WHERE account = ? AND id = ?",
                           (owner, request.form.get("alert_id", type=int)))
            elif action in ("BUY", "SELL"):
                execute_trade(db, account, symbol, action)
                flash("Paper order processed.", "success")
            else:
                abort(400)
    except ValueError as error:
        flash(str(error), "error")
    anchor = "#alerts" if action in ("add_alert", "remove_alert") else "#trade"
    return redirect(url_for("studio.overview", symbol=symbol) + anchor, code=303)


def parse_target(raw):
    try:
        value = Decimal(raw)
        if not value.is_finite() or not Decimal("0.01") <= value <= 1000000:
            raise ValueError
        paise = value * 100
        if paise != paise.to_integral_value():
            raise ValueError
        return int(paise)
    except (InvalidOperation, ValueError) as error:
        raise ValueError("Enter a target price between ₹0.01 and ₹10,00,000 with up to two decimal places.") from error


def execute_trade(db, account, symbol, side):
    owner = account["id"]
    qty = request.form.get("quantity", type=int)
    token = request.form.get("token", "")
    day = account["day"]
    if qty is None or not 1 <= qty <= 100000 or len(token) != 48:
        raise ValueError("Enter a quantity between 1 and 100,000.")
    if db.execute("SELECT 1 FROM trades WHERE token = ? AND account = ?", (token, owner)).fetchone():
        return
    if request.form.get("day", type=int) != day:
        raise ValueError("The replay day changed. Review the new quote and submit again.")
    unit_price = price(symbol, day)
    amount = qty * unit_price
    cash = account["cash"]
    holding = db.execute("SELECT qty, cost FROM holdings WHERE account = ? AND symbol = ?", (owner, symbol)).fetchone()
    held, cost = tuple(holding) if holding else (0, 0)
    realized = 0
    if side == "BUY":
        if amount > cash:
            raise ValueError("Insufficient virtual cash for this order.")
        held, cost, cash = held + qty, cost + amount, cash - amount
    else:
        if qty > held:
            raise ValueError("The portfolio does not hold enough units for this order.")
        released = cost if qty == held else cost * qty // held
        held, cost, cash = held - qty, cost - released, cash + amount
        realized = amount - released
    db.execute("UPDATE accounts SET cash = ? WHERE id = ?", (cash, owner))
    db.execute("""
        INSERT INTO holdings VALUES (?, ?, ?, ?)
        ON CONFLICT(account, symbol) DO UPDATE SET qty = excluded.qty, cost = excluded.cost
    """, (owner, symbol, held, cost))
    db.execute("INSERT INTO trades VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
               (token, owner, day, symbol, side, qty, unit_price, cash, realized))


@bp.get("/paper/statement.csv")
def statement():
    output = io.StringIO()
    writer = csv.writer(output)
    writer.writerow(["Replay day", "Symbol", "Side", "Quantity", "Unit price (INR)",
                     "Cash after (INR)", "Realized P/L (INR)"])
    with closing(connect()) as db:
        rows = db.execute("SELECT * FROM trades WHERE account = ? ORDER BY rowid", (account_id(),))
        for row in rows:
            writer.writerow([row["day"], row["symbol"], row["side"], row["qty"],
                             *(f"{row[key] / 100:.2f}" for key in ("price", "cash_after", "realized"))])
    return output.getvalue(), 200, {
        "Content-Type": "text/csv; charset=utf-8",
        "Content-Disposition": 'attachment; filename="finsight-paper-statement.csv"',
        "Cache-Control": "no-store",
    }
