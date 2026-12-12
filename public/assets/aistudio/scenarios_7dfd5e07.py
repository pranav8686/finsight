from contextlib import closing
import csv
import io
import json
from datetime import date, datetime, timezone
from decimal import Decimal
from flask import abort, render_template, request, redirect, url_for
import portfolio
from studio import ASSETS, account_id
from research import cached, remote
from urllib.parse import quote
from lab import bp, STOCKS


def workspace(db):
    db.execute("CREATE TABLE IF NOT EXISTS lab_imports(owner TEXT,kind TEXT,payload TEXT,PRIMARY KEY(owner,kind))")
    return {k:json.loads(v) for k,v in db.execute("SELECT kind,payload FROM lab_imports WHERE owner=?",(account_id(),))}


COLUMNS={"holdings":["market","symbol","quantity","average","mark"],"disclosures":["fund","symbol","weight","date"]}


def parse(kind,raw):
    reader=csv.DictReader(io.StringIO(raw.lstrip("\ufeff")),strict=True)
    if reader.fieldnames!=COLUMNS[kind]:
        raise ValueError("Expected headers: "+",".join(COLUMNS[kind]))
    rows=[]; seen=set(); sums={}; dates={}
    for line,r in enumerate(reader,2):
        if None in r or any(not v or not v.strip() for v in r.values()):
            raise ValueError(f"Line {line}: missing or extra field.")
        r={k:v.strip() for k,v in r.items()}
        r["symbol"]=r["symbol"].upper()
        if kind=="holdings":
            market=r["market"]=r["market"].upper()
            if market not in ("MF","NSE","BSE") or (market!="MF" and r["symbol"] not in STOCKS):
                raise ValueError(f"Line {line}: check exchange or use a supported stock ticker.")
            key=(market,r["symbol"]); nums=["quantity","average","mark"]
        else:
            day=date.fromisoformat(r["date"])
            if day>date.today() or dates.setdefault(r["fund"],day)!=day:
                raise ValueError("Use one past disclosure date per fund.")
            key=(r["fund"],r["symbol"]);nums=["weight"]
        for k in nums:
            v=Decimal(r[k])
            if not v.is_finite() or not 0<v<=1000000000 or (k=="quantity" and market!="MF" and v!=int(v)):
                raise ValueError(f"Line {line}: invalid {k}.")
        if kind=="disclosures":
            sums[key[0]]=sums.get(key[0],0)+Decimal(r["weight"])
            if sums[key[0]]>100: raise ValueError("Weights exceed 100% for a fund.")
        if key in seen:raise ValueError(f"Line {line}: duplicate holding.")
        seen.add(key);rows.append(r)
    if not rows:raise ValueError("Add at least one row.")
    return rows


@bp.route("/decision-lab/import",methods=["GET","POST"])
def imports():
    kind=request.values.get("kind","holdings")
    if kind not in COLUMNS:abort(400)
    raw="";rows=[];error=""
    with closing(portfolio.portfolio_db()) as db,db:
        existing=workspace(db)
        if request.method=="POST":
            portfolio.verify()
            try:
                upload=request.files.get("file")
                raw=(upload.stream.read(24577).decode("utf-8-sig") if upload and upload.filename else request.form.get("raw",""))
                if len(raw.encode("utf8"))>24576:raise ValueError("Maximum size is 24 KB.")
                rows=parse(kind,raw)
                if request.form.get("action")=="save":
                    db.execute("INSERT OR REPLACE INTO lab_imports VALUES(?,?,?)",(account_id(),kind,json.dumps(rows)))
                    return redirect(url_for("lab.index",tool="overlap" if kind=="disclosures" else "headline"))
            except (ValueError,ArithmeticError,csv.Error) as exc:error=str(exc)
    return render_template("lab_import.html",kind=kind,raw=raw,rows=rows,error=error,columns=COLUMNS[kind],count=len(existing.get(kind,[])),csrf=portfolio.token())


def actions(symbol):
    chart=json.loads(remote("https://query1.finance.yahoo.com/v8/finance/chart/"+quote(symbol+".NS")+"?range=5y&interval=1mo&events=div,splits"))["chart"]["result"][0]
    if chart["meta"]["symbol"]!=symbol+".NS":raise ValueError("Symbol mismatch")
    rows=[]
    for kind,events in chart.get("events",{}).items():
        for e in events.values():
            if kind in ("dividends","splits"):
                rows.append([datetime.fromtimestamp(e["date"],timezone.utc).date().isoformat(),kind,e.get("amount") if kind=="dividends" else e.get("splitRatio")])
    return sorted(rows,reverse=True)
