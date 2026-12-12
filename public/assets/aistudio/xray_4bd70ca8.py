"""Compare disclosed or illustrative holdings using percentage weights."""
from bisect import bisect_right
from datetime import date, timedelta
from decimal import Decimal, InvalidOperation

from flask import Blueprint, Response, render_template, request

from replay import read_csv

bp = Blueprint("xray", __name__)

SAMPLE_CSV = """fund,symbol,sector,weight
Sample Broad Equity,TCS,Technology,12
Sample Broad Equity,INFY,Technology,10
Sample Broad Equity,HDFCBANK,Financials,15
Sample Broad Equity,RELIANCE,Energy,10
Sample Technology Tilt,TCS,Technology,25
Sample Technology Tilt,INFY,Technology,20
Sample Technology Tilt,HDFCBANK,Financials,5
Sample Technology Tilt,SUNPHARMA,Healthcare,5
"""
SAMPLE = [dict(zip(("fund", "symbol", "sector", "weight"), row.split(",")))
          for row in SAMPLE_CSV.splitlines()[1:]]


def analyze(rows):
    funds = {}
    classifications = {}
    for row in rows:
        name = row["fund"].strip()
        symbol = row["symbol"].strip().upper()
        sector = row["sector"].strip()
        try:
            weight = Decimal(row["weight"])
            if not weight.is_finite() or not 0 < weight <= 100 or weight != weight.quantize(Decimal(".0001")):
                raise ValueError
        except (ValueError, InvalidOperation) as error:
            raise ValueError("Weights must be above 0 and at most 100%, with up to four decimals.") from error
        if not name or len(name) > 100 or not symbol or len(symbol) > 32 or not sector or len(sector) > 70:
            raise ValueError("Each row needs a fund name, security identifier, and sector.")
        holdings = funds.setdefault(name, {})
        if symbol in holdings:
            raise ValueError("List each holding only once per fund.")
        if classifications.setdefault(symbol, sector) != sector:
            raise ValueError("Use the same sector for a security in both funds.")
        holdings[symbol] = weight
    if len(funds) != 2:
        raise ValueError("Upload holdings for exactly two funds.")
    (left_name, left), (right_name, right) = funds.items()
    coverage = (sum(left.values()), sum(right.values()))
    if max(coverage) > 100:
        raise ValueError("Weights for each fund must total 100% or less.")
    overlap = [(symbol, left[symbol], right[symbol], min(left[symbol], right[symbol]))
               for symbol in left.keys() & right.keys()]
    overlap.sort(key=lambda row: (-row[3], row[0]))
    sectors = {}
    for index, holdings in enumerate((left, right)):
        for symbol, weight in holdings.items():
            sectors.setdefault(classifications[symbol], [Decimal(0), Decimal(0)])[index] += weight
    return {"left": left_name, "right": right_name, "coverage": coverage, "overlap": overlap,
            "weighted_overlap": sum((row[3] for row in overlap), Decimal(0)),
            "sectors": sorted(sectors.items(), key=lambda item: (-max(item[1]), item[0]))}


def analyze_nav(rows, names):
    observations = {name: {} for name in names}
    for row in rows:
        fund = row["fund"].strip()
        try:
            day = date.fromisoformat(row["date"])
            nav = Decimal(row["nav"])
            expense = Decimal(row["expense_ratio"]) if row["expense_ratio"].strip() else None
            if fund not in observations or not nav.is_finite() or not 0 < nav <= 1_000_000:
                raise ValueError
            if expense is not None and (not expense.is_finite() or not 0 <= expense <= 100):
                raise ValueError
            if day in observations[fund]:
                raise ValueError
        except (ValueError, InvalidOperation) as error:
            raise ValueError("Use matching fund names, unique ISO dates, positive NAVs and expense ratios from 0% to 100%.") from error
        observations[fund][day] = (nav, expense)
    metrics = []
    for fund, records in observations.items():
        if len(records) < 2:
            raise ValueError("The NAV CSV needs at least two observations for each fund.")
        dates = sorted(records)
        peak = records[dates[0]][0]
        drawdown = Decimal(0)
        rolling = []
        latest_rolling = None
        for day in dates:
            nav = records[day][0]
            peak = max(peak, nav)
            drawdown = min(drawdown, 100 * (nav / peak - 1))
            target = day - timedelta(days=90)
            prior_index = bisect_right(dates, target) - 1
            if prior_index >= 0 and target - dates[prior_index] <= timedelta(days=7):
                growth = 100 * (nav / records[dates[prior_index]][0] - 1)
                rolling.append(growth)
                if day == dates[-1]:
                    latest_rolling = growth
        latest, expense = records[dates[-1]]
        metrics.append({"fund": fund, "start": dates[0], "end": dates[-1], "nav": latest, "expense": expense,
                        "drawdown": drawdown, "latest_rolling": latest_rolling,
                        "average_rolling": sum(rolling) / len(rolling) if rolling else None, "windows": len(rolling)})
    return metrics


@bp.route("/research/fund-xray", methods=["GET", "POST"])
def index():
    result = error = None
    nav_metrics = []
    sample = request.method == "GET"
    try:
        rows = SAMPLE if sample else read_csv("holdings", ["fund", "symbol", "sector", "weight"])
        if rows is None:
            raise ValueError("Choose a fund holdings CSV.")
        result = analyze(rows)
        nav_rows = read_csv("nav_history", ["date", "fund", "nav", "expense_ratio"])
        if nav_rows is not None:
            nav_metrics = analyze_nav(nav_rows, (result["left"], result["right"]))
    except ValueError as exc:
        error = str(exc)
    return render_template("xray.html", result=result, sample=sample, error=error, nav_metrics=nav_metrics)


@bp.get("/research/fund-xray/template.csv")
def template():
    return Response(SAMPLE_CSV, mimetype="text/csv",
                    headers={"Content-Disposition": 'attachment; filename="finsight-fund-holdings.csv"'})
