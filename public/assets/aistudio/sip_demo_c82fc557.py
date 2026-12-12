"""Reproducible five-year illustration for the public FinSight demo."""
import math
from datetime import date
from decimal import Decimal as D

from werkzeug.security import generate_password_hash

EMAIL = "demo@gmail.com"
PASSWORD = "Pranav@1234"
OWNER = "finsight-sip-demo-v1"
AS_OF = "2026-12-06"
# Direct growth plans, AMFI codes, and official HDFC NAV snapshot (4 Dec 2026).
PLANS = (
    ("HDFC Flexi Cap Fund", "118955", 5000, "2438.9620", 30),
    ("HDFC Mid Cap Fund", "118989", 4000, "231.5950", 25),
    ("HDFC Small Cap Fund", "130503", 3000, "156.4550", 20),
    ("HDFC Balanced Advantage Fund", "118968", 2500, "589.7740", 15),
    ("HDFC Short Term Fund", "119016", 1500, "35.5536", 10),
)


def fund_history(code):
    import json
    from datetime import datetime
    from research import remote
    payload = json.loads(remote("https://api.mfapi.in/mf/" + code))
    if str(payload["meta"]["scheme_code"]) != code:
        raise ValueError("Scheme mismatch")
    navs = {}
    for row in payload["data"]:
        day = datetime.strptime(row["date"], "%d-%m-%Y").date()
        nav = D(row["nav"])
        if day >= date(2022,1,1) and day <= date.today() and nav.is_finite() and nav > 0:
            navs[day] = nav
    return sorted(navs.items())


def history():
    from concurrent.futures import ThreadPoolExecutor
    from research import cached
    from flask import current_app
    app = current_app._get_current_object()
    def fetch_one(code):
        with app.app_context():
            result = cached("demo-nav:"+code, 1800, lambda: fund_history(code))
            return result.get("data") or []
    with ThreadPoolExecutor(max_workers=5) as pool:
        histories = list(pool.map(fetch_one, [p[1] for p in PLANS]))
    plans, years = [], {}
    for index,(name,code,monthly,snapshot,target) in enumerate(PLANS):
        navs = histories[index]
        first, last = {}, {}
        for day,nav in navs:
            first.setdefault((day.year,day.month), (day,nav))
            last[day.year] = nav
        complete = all((year,month) in first for year in range(2022,2027) for month in range(1,13))
        mark = D(snapshot)
        as_of = "2026-12-04"
        if navs and navs[-1][0].isoformat() >= as_of:
            as_of, mark = navs[-1][0].isoformat(), navs[-1][1]
        payments = []
        units = D(0)
        for month in range(60):
            year, m = 2022 + month // 12, month % 12 + 1
            if complete:
                day,nav = first[(year,m)]
            else:
                # Explicit illustration when historical provider coverage is incomplete.
                day = date(year,m,1)
                nav = (D(snapshot)*D(str((1.09 ** ((month-59)/12)) *
                       (1+.035*math.sin(month*.37+index))/(1+.035*math.sin(59*.37+index))))).quantize(D(".0001"))
            bought = (D(monthly)/nav).quantize(D(".000001"))
            units += bought
            payments.append((day.isoformat(),nav,bought))
            if m == 12:
                invested,value = years.get(year,(0,D(0)))
                end_nav = last[year] if complete else nav
                years[year] = invested+monthly*(month+1),value+units*end_nav
        cost = D(monthly*60)
        value = units*mark
        plans.append(dict(name=name,code=code,monthly=monthly,units=units,nav=mark,cost=cost,
                          value=value,gain=value-cost,percent=100*(value/cost-1),payments=payments,
                          target=target,as_of=as_of,verified=complete))
    return plans, years


def seed(db):
    with db:
        db.execute("CREATE TABLE IF NOT EXISTS demo_updates (version INTEGER PRIMARY KEY)")
        if db.execute("SELECT 1 FROM demo_updates WHERE version=1").fetchone():
            return
        db.execute("BEGIN IMMEDIATE")
        if not db.execute("INSERT OR IGNORE INTO demo_updates VALUES (1)").rowcount:
            return
        existing = db.execute("SELECT id FROM members WHERE email=?", (EMAIL,)).fetchone()
        if existing:
            if existing["id"] == OWNER:
                db.execute("UPDATE members SET password_hash=? WHERE id=?",
                           (generate_password_hash(PASSWORD), OWNER))
            return
        db.execute("INSERT OR IGNORE INTO members VALUES (?,?,?)",
                              (OWNER, EMAIL, generate_password_hash(PASSWORD)))
