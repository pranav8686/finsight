"""Compare holdings under identical hypothetical or user-supplied price paths."""
import csv
import io
import json
from contextlib import closing
from datetime import date
from decimal import Decimal, InvalidOperation

from flask import Blueprint, Response, render_template, request, session

from studio import ASSETS, SCENARIOS, STARTING_CASH, connect, price

bp = Blueprint("replay", __name__)
SCENARIO_PATHS = {
    **{key: (label, {symbol: round(value * 10_000) for symbol, value in moves.items()})
       for key, (label, moves) in SCENARIOS.items() if key != "baseline"},
    "tech_selloff": ("Technology sell-off", {"TCS": -1800, "INFY": -2200, "NIFTYBEES": -450}),
    "rates": ("Rate surprise", {"HDFCBANK": -1150, "TATAMOTORS": -700, "NIFTYBEES": -400}),
}
DEMO = {"TCS": 10, "INFY": 25, "HDFCBANK": 5, "NIFTYBEES": 10}
REVISION = {"TCS": 5, "INFY": 10, "HDFCBANK": 5, "NIFTYBEES": 100}
MAX_QUANTITY = 100_000
MAX_UPLOAD_BYTES = 24_576
MAX_SESSIONS = 60


def costs(holdings, quotes):
    return sum(qty * quotes[symbol] for symbol, qty in holdings.items() if qty)


def workbench(source):
    day = 12
    if source == "paper":
        with closing(connect()) as db, db:
            owner = session.get("studio_id")
            account = db.execute("SELECT cash, day FROM accounts WHERE id = ?", (owner,)).fetchone()
            holdings = {row["symbol"]: row["qty"] for row in db.execute(
                "SELECT symbol, qty FROM holdings WHERE account = ? AND qty > 0", (owner,))}
        if account:
            day = account["day"]
            quotes = {symbol: price(symbol, day) for symbol in ASSETS}
            return holdings, holdings.copy(), account["cash"] + costs(holdings, quotes), quotes
        return {}, {}, STARTING_CASH, {symbol: price(symbol, day) for symbol in ASSETS}
    return DEMO.copy(), REVISION.copy(), STARTING_CASH, {symbol: price(symbol, day) for symbol in ASSETS}


def read_csv(field, columns):
    upload = request.files.get(field)
    if not upload or not upload.filename:
        return None
    raw = upload.stream.read(MAX_UPLOAD_BYTES + 1)
    if len(raw) > MAX_UPLOAD_BYTES:
        raise ValueError("CSV files must be 24 KB or smaller.")
    try:
        reader = csv.DictReader(io.StringIO(raw.decode("utf-8-sig")), strict=True)
        if reader.fieldnames != columns:
            raise ValueError("CSV headers must be " + ", ".join(columns) + ".")
        rows = list(reader)
    except (UnicodeError, csv.Error) as error:
        raise ValueError("Upload a valid UTF-8 CSV file.") from error
    if not rows or any(None in row or None in row.values() for row in rows):
        raise ValueError("Every CSV row must have the same columns as the header.")
    return rows


def import_holdings(rows):
    holdings = {}
    for row in rows:
        symbol = row["symbol"].strip().upper()
        try:
            qty = int(row["quantity"])
        except ValueError as error:
            raise ValueError("Enter whole quantities in the holdings CSV.") from error
        if symbol not in ASSETS or symbol in holdings or not 0 <= qty <= MAX_QUANTITY:
            raise ValueError("Use unique FinSight symbols and quantities from 0 to 100,000.")
        holdings[symbol] = qty
    return holdings


def import_history(rows):
    sessions = {}
    for row in rows:
        symbol = row["symbol"].strip().upper()
        try:
            day = date.fromisoformat(row["date"]).isoformat()
            close = Decimal(row["close"])
            if not close.is_finite() or not Decimal("0.01") <= close <= 10_000_000 or close != close.quantize(Decimal(".01")):
                raise ValueError
        except (ValueError, InvalidOperation) as error:
            raise ValueError("Use YYYY-MM-DD dates and positive closing prices with up to two decimal places.") from error
        quotes = sessions.setdefault(day, {})
        if symbol not in ASSETS or symbol in quotes:
            raise ValueError("Use supported symbols and one closing price per date and symbol.")
        quotes[symbol] = int(close * 100)
    if not 2 <= len(sessions) <= MAX_SESSIONS:
        raise ValueError("Historical replay needs 2 to 60 trading dates.")
    return sorted(sessions.items())


def edited_holdings(previous):
    holdings = {}
    for symbol in ASSETS:
        try:
            quantity = int(request.form.get("qty_" + symbol, previous.get(symbol, 0)))
        except ValueError as error:
            raise ValueError("Enter whole revised quantities.") from error
        if not 0 <= quantity <= MAX_QUANTITY:
            raise ValueError("Each revised quantity must be between 0 and 100,000.")
        holdings[symbol] = quantity
    return holdings


def hypothetical(quotes, scenario, intensity):
    movements = SCENARIO_PATHS[scenario][1]
    return [(label, {symbol: round(value * (1 + movements.get(symbol, 0) * intensity * fraction / 1_000_000))
                     for symbol, value in quotes.items()})
            for label, fraction in (("Before", 0), ("Initial move", .35), ("Follow-through", .75), ("Full impact", 1))]


def calculate(original, revised, equity, steps):
    start = steps[0][1]
    symbols = [symbol for symbol in ASSETS if original.get(symbol, 0) or revised.get(symbol, 0)]
    if any(symbol not in marks for _, marks in steps for symbol in symbols):
        raise ValueError("The history CSV must include every held symbol on each trading date.")
    initial = costs(original, start)
    changed = costs(revised, start)
    if max(initial, changed) > equity:
        raise ValueError("The allocation exceeds starting equity. Reduce revised quantities or increase imported cash.")
    cash = (equity - initial, equity - changed)
    timeline = [{"label": label, "original": cash[0] + costs(original, marks),
                 "revised": cash[1] + costs(revised, marks)} for label, marks in steps]
    final = steps[-1][1]
    rows = []
    for symbol in symbols:
        before, after = original.get(symbol, 0), revised.get(symbol, 0)
        change = final[symbol] - start[symbol]
        rows.append({"symbol": symbol, "original_qty": before, "revised_qty": after,
                     "price_change": 100 * change / start[symbol], "original": before * change,
                     "revised": after * change, "delta": (after - before) * change})
    rows.sort(key=lambda row: abs(row["delta"]), reverse=True)
    return {"equity": equity, "timeline": timeline, "cash": cash, "rows": rows,
            "difference": timeline[-1]["revised"] - timeline[-1]["original"]}


def report_csv(result, label):
    output = io.StringIO()
    writer = csv.writer(output)
    writer.writerow(["Scenario", label])
    writer.writerow(["Starting equity INR", f'{result["equity"] / 100:.2f}'])
    writer.writerow(["Stage", "Original INR", "Revised INR"])
    for step in result["timeline"]:
        writer.writerow([step["label"], f'{step["original"] / 100:.2f}', f'{step["revised"] / 100:.2f}'])
    writer.writerow([])
    writer.writerow(["Symbol", "Original quantity", "Revised quantity", "Original impact INR", "Revised impact INR", "Difference INR"])
    for row in result["rows"]:
        writer.writerow([row["symbol"], row["original_qty"], row["revised_qty"],
                         *(f"{row[key] / 100:.2f}" for key in ("original", "revised", "delta"))])
    return Response(output.getvalue(), mimetype="text/csv",
                    headers={"Content-Disposition": 'attachment; filename="finsight-replay.csv"', "Cache-Control": "no-store"})


@bp.get("/replay/holdings-template.csv")
def holdings_template():
    return Response("symbol,quantity\r\nTCS,5\r\nNIFTYBEES,20\r\n", mimetype="text/csv",
                    headers={"Content-Disposition": 'attachment; filename="finsight-holdings.csv"'})


@bp.route("/replay", methods=["GET", "POST"])
def index():
    source = request.values.get("source", "demo")
    source = source if source in ("demo", "paper", "import") else "demo"
    scenario = request.values.get("scenario", "tech_selloff")
    scenario = scenario if scenario in SCENARIO_PATHS else "tech_selloff"
    original, revised, equity, quotes = workbench(source)
    if source == "import":
        original, revised = {}, {}
    intensity = 100
    history = None
    history_input = ""
    cash_input = "0"
    result = None
    error = None
    try:
        if request.method == "POST":
            intensity = request.form.get("intensity", 100, type=int)
            if not 25 <= intensity <= 200:
                raise ValueError("Choose an intensity between 25% and 200%.")
            if source == "import":
                rows = read_csv("holdings", ["symbol", "quantity"])
                if rows is None:
                    raw = request.form.get("original", "[]")
                    original = restore_positions(raw, import_holdings)
                else:
                    original = import_holdings(rows)
                    revised = original.copy()
                cash_input = request.form.get("cash", "0")
            history_rows = read_csv("history", ["date", "symbol", "close"])
            history_input = request.form.get("history_data", "")
            if history_rows is not None:
                history = import_history(history_rows)
                history_input = serialize(history_rows)
            elif request.form.get("clear_history"):
                history_input = ""
            elif history_input:
                history = restore_positions(history_input, import_history)
            if history:
                quotes = history[0][1]
                if source != "import":
                    available_cash = equity - costs(original, workbench(source)[3])
                    equity = available_cash + costs(original, quotes)
            if source == "import":
                try:
                    cash = Decimal(cash_input)
                    if not cash.is_finite() or not 0 <= cash <= 1_000_000_000 or cash != cash.quantize(Decimal(".01")):
                        raise ValueError
                except (ValueError, InvalidOperation) as exc:
                    raise ValueError("Enter available cash from ₹0 to ₹100 crore, with up to two decimals.") from exc
                if any(symbol not in quotes for symbol, qty in original.items() if qty):
                    raise ValueError("The first historical date must include every imported symbol.")
                equity = int(cash * 100) + costs(original, quotes)
            if request.form.get("action") != "load":
                revised = edited_holdings(revised)
        if source != "import" or request.method == "POST":
            steps = history or hypothetical(quotes, scenario, intensity)
            result = calculate(original, revised, equity, steps)
            if request.form.get("action") == "export":
                return report_csv(result, "Uploaded closing prices" if history else SCENARIO_PATHS[scenario][0])
    except (ValueError, KeyError) as exc:
        error = str(exc) if isinstance(exc, ValueError) else "The first historical date must include all original holdings."
    return render_template("replay.html", assets={s:a for s,a in ASSETS.items() if s!="TATAMOTORS" or original.get(s)}, original=original, revised=revised, quotes=quotes,
                           source=source, scenario=scenario, scenarios=SCENARIO_PATHS, intensity=intensity,
                           cash_input=cash_input, history_input=history_input, historical=bool(history),
                           original_input=[{"symbol": symbol, "quantity": qty} for symbol, qty in original.items()],
                           result=result, error=error)


def serialize(rows):
    return json.dumps(rows, separators=(",", ":"))


def restore_positions(raw, parser):
    try:
        if len(raw) > MAX_UPLOAD_BYTES * 4:
            raise ValueError
        rows = json.loads(raw)
        if not isinstance(rows, list) or any(not isinstance(row, dict) for row in rows):
            raise ValueError
        return parser(rows)
    except (ValueError, TypeError, AttributeError, KeyError) as exc:
        raise ValueError("Reload the CSV to restore the replay inputs.") from exc
