"""Hypothetical annual equity lots held by the shared demo account."""
import json
from bisect import bisect_left
from concurrent.futures import ThreadPoolExecutor
from datetime import date, datetime, timedelta, timezone
from decimal import Decimal as D
from flask import current_app
from research import cached, remote

# Quantities use today's share basis. Offline prices are illustrative INR marks.
EQUITIES = (
    ("NSE","RELIANCE","Reliance Industries","Energy",42,1340,8),
    ("BSE","TCS","Tata Consultancy Services","Technology",16,2550,7),
    ("NSE","ICICIBANK","ICICI Bank","Banking",38,1330,7),
    ("BSE","SUNPHARMA","Sun Pharmaceutical Industries","Healthcare",21,1830,5),
    ("NSE","LT","Larsen & Toubro","Industrials",10,3700,5),
    ("BSE","ITC","ITC","Consumer staples",70,410,4),
    ("NSE","BHARTIARTL","Bharti Airtel","Telecom",18,1900,4),
)
SCHEDULE = tuple([date(2021,12,6)] + [date(year,12,1) for year in range(2022,2027)])
CENT=D(".01")
IST=timezone(timedelta(hours=5,minutes=30))


def closes(ticker, today):
    first=int(datetime(2021,12,5,tzinfo=IST).timestamp())
    last=int(datetime.combine(today+timedelta(days=1),datetime.min.time(),IST).timestamp())
    url=f"https://query1.finance.yahoo.com/v8/finance/chart/{ticker}?period1={first}&period2={last}&interval=1d"
    chart=json.loads(remote(url))["chart"]["result"][0]
    if chart["meta"]["symbol"].upper()!=ticker:
        raise ValueError("Instrument mismatch")
    daily={}
    for stamp,close in zip(chart["timestamp"], chart["indicators"]["quote"][0]["close"]):
        if close is not None:
            value=D(str(close))
            if value.is_finite() and value>0:
                daily[datetime.fromtimestamp(stamp,IST).date()]=value.quantize(CENT)
    days=sorted(daily)
    lots=[]
    for planned in SCHEDULE:
        idx=bisect_left(days,planned)
        if idx==len(days) or (days[idx]-planned).days>10:
            raise ValueError("Incomplete history")
        lots.append((days[idx],daily[days[idx]]))
    return lots,days[-1],daily[days[-1]]


def holdings():
    app=current_app._get_current_object()
    today=datetime.now(IST).date()
    def one(spec):
        market,symbol,name,sector,qty,sample,target=spec
        ticker=symbol+(".NS" if market=="NSE" else ".BO")
        with app.app_context():
            response=cached("demo-equity:"+ticker+str(today),1800,lambda:closes(ticker,today))
        if response.get("data"):
            buys,as_of,mark=response["data"]
            source="Yahoo Finance closes" if response["status"]=="available" else "Cached Yahoo Finance closes"
        else:
            as_of=date(2026,12,4)
            mark=D(sample)
            rates=(D(".70"),D(".76"),D(".85"),D(".94"),D("1.05"),D(".99"))
            buys=[(day,(mark*rate).quantize(CENT)) for day,rate in zip(SCHEDULE,rates)]
            source="Illustrative prices"
        lots=[(day,qty,px,px*qty) for day,px in buys]
        units=qty*len(lots)
        cost=sum(lot[3] for lot in lots)
        value=units*mark
        return dict(market=market,symbol=symbol,name=name,sector=sector,quantity=units,cost=cost,
                    average=cost/units,mark=mark,value=value,as_of=as_of.isoformat(),target=target,
                    lots=lots,source=source,percent=100*(value/cost-1))
    with ThreadPoolExecutor(max_workers=len(EQUITIES)) as pool:
        return list(pool.map(one,EQUITIES))
