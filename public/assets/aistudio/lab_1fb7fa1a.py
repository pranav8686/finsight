"""Read-only portfolio scenarios and a paper decision journal."""
from contextlib import closing
from decimal import Decimal
from datetime import date
from flask import Blueprint, render_template, request, session, redirect, url_for, abort
import portfolio
import sip_demo
import demo_equities
import research
from studio import ASSETS, FUNDS, STARTING_CASH, account_id, ensure_account, price, portfolio_curve

bp = Blueprint("lab", __name__)
TOOLS = {"compare":"Compare two buys","risk":"Set my loss limit","signals":"Signal report card",
         "allocate":"Next SIP allocation","pause":"SIP pause simulator","month":"Portfolio change",
         "withdraw":"Goal withdrawal planner","news":"Portfolio news","challenge":"Market replay challenge",
         "benchmark":"SIP benchmark","overlap":"Stock and fund overlap","journal":"Decision journal",
         "receipt":"Trade receipts","headline":"Test this headline","actions":"Corporate actions"}
STOCKS = [s for s in ASSETS if s not in FUNDS and s not in ("NIFTYBEES","TATAMOTORS")]
D = Decimal


def field(name, default, maximum):
    try:
        n = D(request.values.get(name,str(default)))
        if n.is_finite() and 0 <= n <= maximum:
            return n
    except ArithmeticError:
        pass
    abort(400, "Use a non-negative number within the displayed range.")


def historical_round(symbol):
    import json
    from datetime import datetime, timezone
    from urllib.parse import quote
    histories = []
    for ticker in (symbol+".NS","^NSEI"):
        path = "https://query1.finance.yahoo.com/v8/finance/chart/"+quote(ticker,safe="")
        chart = json.loads(research.remote(path+"?period1=1759276800&period2=1761955200&interval=1d"))["chart"]["result"][0]
        if chart["meta"].get("symbol") != ticker:
            raise ValueError("Instrument mismatch")
        closes = chart["indicators"]["quote"][0]["close"]
        histories.append({datetime.fromtimestamp(t,timezone.utc).date().isoformat():v
                          for t,v in zip(chart["timestamp"],closes) if research.number(v) and v>0})
    days=sorted(histories[0].keys() & histories[1].keys())[:11]
    if len(days)<11:
        raise ValueError("History incomplete")
    return [(d,histories[0][d],histories[1][d]) for d in days]


def annual_return(payments, end, value):
    years=[(end-date.fromisoformat(day)).days/365 for day,*_ in payments]
    if not years or min(years)<0 or max(years)==0 or value<=0:
        return "—"
    lo,hi=-.9999,10
    for _ in range(70):
        mid=(lo+hi)/2
        if sum((1+mid)**y for y in years)<value:
            lo=mid
        else:
            hi=mid
    return f"{100*mid:.2f}%"


@bp.route("/decision-lab", methods=["GET","POST"])
def index():
    tool=request.values.get("tool","compare")
    if tool not in TOOLS:
        abort(404)
    owner, member=account_id(),session.get("member")
    symbol=request.values.get("symbol","RELIANCE")
    other=request.values.get("other","TCS")
    if symbol not in STOCKS or other not in STOCKS:
        abort(400)
    budget=field("budget",10000,100000000)
    shock=field("shock",10,100)
    limit=field("limit",500,10000000)
    months=int(field("months",3,120))
    rate=field("rate",8,50)
    rows=[]; headers=[]; note=""; funds=[]; positions=[]; stories=[]
    with closing(portfolio.portfolio_db()) as db, db:
        from scenarios import workspace
        imported=workspace(db)
        ensure_account(db,owner)
        cash,day=db.execute("SELECT cash,day FROM accounts WHERE id=?",(owner,)).fetchone()
        paper=db.execute("SELECT * FROM holdings WHERE account=? AND qty>0",(owner,)).fetchall()
        trades=db.execute("SELECT * FROM trades WHERE account=? ORDER BY day,rowid",(owner,)).fetchall()
        saved=db.execute("SELECT * FROM investments WHERE owner=?",(member,)).fetchall()
        db.execute("CREATE TABLE IF NOT EXISTS decisions(id INTEGER PRIMARY KEY,owner TEXT,day INTEGER,symbol TEXT,choice TEXT,reason TEXT)")
        if request.method=="POST":
            portfolio.verify()
            choice=request.form.get("choice")
            reason=request.form.get("reason","").strip()
            if tool not in ("journal","challenge") or choice not in ("Buy","Hold cash") or not 1<=len(reason)<=300:
                abort(400)
            db.execute("INSERT INTO decisions(owner,day,symbol,choice,reason) VALUES(?,?,?,?,?)",
                       (owner,day,symbol,choice,reason))
            return redirect(url_for("lab.index",tool=tool,symbol=symbol,decision=db.execute("SELECT last_insert_rowid()").fetchone()[0]))
        journal=db.execute("SELECT * FROM decisions WHERE owner=? ORDER BY id DESC",(owner,)).fetchall()
    cash=D(cash)/100
    def add(name,value,cost,isfund,target=0,monthly=0):
        (funds if isfund else positions).append((name,D(value),D(cost),D(target),D(monthly)))
    needs_positions=tool in ("compare","risk","allocate","pause","withdraw","news","overlap","benchmark")
    if "holdings" in imported:
        saved=[dict(p,target="0") for p in imported["holdings"]]
    if needs_positions or tool=="headline":
        for p in paper:
            add(p["symbol"],D(p["qty"]*price(p["symbol"],day))/100,D(p["cost"])/100,p["symbol"] in FUNDS)
        for p in saved:
            add(p["symbol"],D(p["quantity"])*D(p["mark"]),D(p["quantity"])*D(p["average"]),p["market"]=="MF",p["target"])
        if member==sip_demo.OWNER and ("holdings" not in imported or tool=="benchmark"):
            plans,_=sip_demo.history()
            for p in plans:
                add(p["name"],p["value"],p["cost"],True,p["target"],p["monthly"])
            for p in demo_equities.holdings():
                add(p["symbol"],p["value"],p["cost"],False)
    total=cash+sum(p[1] for p in positions+funds)
    def money(n):return f"₹{n:,.2f}"
    def pct(n):return f"{100*n/total:.2f}%" if total else "—"
    def disclosure(f,s):
        for r in imported.get("disclosures",[]):
            if r["fund"].casefold()==f.casefold() and r["symbol"]==s:
                return D(r["weight"]),r["date"]
        if f in ("118955","HDFC Flexi Cap Fund") and s=="RELIANCE":
            return D("1.46"),"2026-10-31"
        return None,None
    def indirect(s):
        return sum(p[1]*(disclosure(p[0],s)[0] or 0)/100 for p in funds)
    if tool in ("compare","risk"):
        headers=["Stock","Shares","Cost","Cash left","Known stock weight after","Direct sector weight after","Known loss after shock","Added loss"]
        for s in dict.fromkeys([symbol,other] if tool=="compare" else [symbol]):
            px=D(price(s,day))/100
            spend=min(cash,budget)
            if tool=="risk" and shock: spend=min(spend,limit*100/shock)
            qty=int(spend/px); cost=qty*px
            direct=sum(p[1] for p in positions if p[0]==s)
            sector=sum(p[1] for p in positions if p[0] in ASSETS and ASSETS[p[0]][1]==ASSETS[s][1])
            exposure=direct+indirect(s)+cost
            rows.append([s,qty,money(cost),money(cash-cost),pct(exposure),pct(sector+cost),money(exposure*shock/100),money(cost*shock/100)])
        note="Each alternative uses the same opening wallet. Purchases use replay prices. Known exposure includes covered fund weights only."
    elif tool=="overlap":
        headers=["Holding","Exposure to "+symbol,"Basis"]
        rows=[[p[0],money(p[1]),"Direct shares"] for p in positions if p[0]==symbol]
        for p in funds:
            weight,asof=disclosure(p[0],symbol)
            rows.append([p[0],money(p[1]*weight/100) if weight is not None else "Unknown",f"{weight}% · {asof}" if asof else "Disclosure unavailable"])
    elif tool=="actions":
        from scenarios import actions
        headers=["Event date","Action","Dividend per share (INR) / split ratio"]
        result=research.cached("actions:"+symbol,3600,lambda:actions(symbol))
        rows=result.get("data",[])
        note="Five-year provider-reported dividends and splits. Bonus issues may be reported as splits. " + ("Feed unavailable." if result["status"]=="unavailable" else "Source: Yahoo Finance.")
    elif tool=="headline":
        sector=request.args.get("sector","Energy")
        move=field("move",5,100)*(-1 if request.args.get("direction","down")=="down" else 1)
        headers=["Holding","Known sector exposure","Scenario change"]
        change=D(0)
        for s in STOCKS:
            if ASSETS[s][1]!=sector:continue
            exposure=sum(p[1] for p in positions if p[0]==s)+indirect(s)
            if exposure:
                delta=exposure*move/100;change+=delta
                rows.append([s,money(exposure),money(delta)])
        note="Assumed sector move. Includes direct holdings and covered fund weights. Estimated change "+money(change)
        if request.args.get("lang")=="mr":
            note=f"गृहीत धरलेला बदल {move}%. उपलब्ध माहितीनुसार पोर्टफोलिओमधील अंदाजित बदल {money(change)}."
    elif tool=="allocate":
        headers=["Fund","Current value","Fund sleeve target","New contribution","Weight after"]
        sleeve=sum(p[1] for p in funds); targets=sum(p[3] for p in funds)
        if targets:
            gaps=[max(D(0),(sleeve+budget)*p[3]/targets-p[1]) for p in funds]
            gap=sum(gaps)
            for p,g in zip(funds,gaps):
                amount=budget*g/gap if gap else 0
                rows.append([p[0],money(p[1]),f"{100*p[3]/targets:.1f}%",money(amount),f"{100*(p[1]+amount)/(sleeve+budget):.1f}%" if sleeve+budget else "—"])
        note="Positive fund targets are normalized within the fund sleeve. Contributions fill underweight positions in proportion to their gaps."
    elif tool=="pause":
        headers=["Plan","Monthly SIP","Skipped contributions","Estimated value missed at end of pause"]
        for name,monthly in [(p[0],p[4]) for p in funds if p[4]] or [("Custom monthly SIP",budget)]:
            future=sum(float(monthly)*(1+float(rate)/1200)**i for i in range(months))
            rows.append([name,money(monthly),money(monthly*months),money(future)])
        note="End-of-month contributions and an assumed annual rate compounded monthly."
    elif tool=="month":
        headers=["Replay interval","Opening trading equity","Closing trading equity","Investment gain"]
        curve=portfolio_curve(trades,day)
        for start in range(0,day,30):
            stop=min(start+30,day)
            rows.append([f"Days {start}–{stop}",money(curve[start]/100),money(curve[stop]/100),money((curve[stop]-curve[start])/100)])
        note="30-session replay intervals. Trading equity excludes external cash flows. Wallet deposits and withdrawals use calendar timestamps."
        with closing(portfolio.connect()) as db:
            flows=db.execute("SELECT substr(created,1,7),sum(max(amount,0)),sum(max(-amount,0)) FROM wallet_flows WHERE account=? GROUP BY 1",(owner,)).fetchall()
            stories=[f"{m} · Deposits {money(a/100)} · Withdrawals {money(b/100)}" for m,a,b in flows]
    elif tool=="withdraw":
        headers=["Funding source","Cash raised","Estimated realized gain","Value remaining"]
        remaining=budget-min(cash,budget)
        rows=[["Paper cash",money(min(cash,budget)),"—",money(max(0,cash-budget))]]
        for p in sorted(positions+funds,key=lambda p:-p[1]):
            if remaining<=0:break
            amount=min(p[1],remaining)
            if amount:
                rows.append([p[0],money(amount),money(amount*(1-p[2]/p[1])),money(p[1]-amount)])
                remaining-=amount
        note=f"Value-based estimate using largest holdings first, before taxes, fees and whole-share rounding. Unfunded amount {money(remaining)}."
    elif tool=="news":
        headers=["Held company","Position value","Latest indexed coverage"]
        for s in dict.fromkeys(p[0] for p in positions if p[0] in ASSETS):
            rows.append([s,money(sum(p[1] for p in positions if p[0]==s)),ASSETS[s][0]])
        if indirect("RELIANCE") and not any(r[0]=="RELIANCE" for r in rows):
            rows.append(["RELIANCE",money(indirect("RELIANCE")),"Reliance Industries"])
        note="Open dated headlines for the selected company. Values refer to direct holdings, or covered indirect exposure when held only through funds."
    elif tool=="receipt":
        headers=["Day","Stock","Qty","Released cost","Sale proceeds","Replay charges","Net realized","Cash after"]
        for t in reversed(trades):
            if t["side"]=="SELL":
                gross=t["qty"]*t["price"]
                rows.append([t["day"],t["symbol"],t["qty"],money((gross-t["realized"])/100),money(gross/100),money(0),money(t["realized"]/100),money(t["cash_after"]/100)])
        note="Replay trades currently charge zero fees. Each receipt uses the executed ledger amounts."
    elif tool=="benchmark":
        headers=["Plan","Invested","Plan value","Index fund value","Difference","Plan XIRR","Index XIRR"]
        note="UTI Nifty 50 Direct Growth benchmark. Uses the first published NAV on or after each payment and values both at the plan valuation date. Incomplete history is flagged."
        if member==sip_demo.OWNER:
            from bisect import bisect_left,bisect_right
            navs=research.cached("benchmark-120716",1800,lambda:sip_demo.fund_history("120716")).get("data",[])
            days=[x[0] for x in navs]
            for p in plans:
                end=bisect_right(days,date.fromisoformat(p["as_of"]))-1
                units=D(0); valid=end>=0 and (date.fromisoformat(p["as_of"])-days[end]).days<=7 and p["verified"]
                for daystr,*_ in p["payments"]:
                    payment=date.fromisoformat(daystr); i=bisect_left(days,payment)
                    if i>end or (days[i]-payment).days>7:valid=False;break
                    units+=D(p["monthly"])/navs[i][1]
                value=units*navs[end][1] if valid else None
                rows.append([p["name"],money(p["cost"]),money(p["value"]),money(value) if valid else "History incomplete",money(p["value"]-value) if valid else "—",
                             annual_return(p["payments"],date.fromisoformat(p["as_of"]),float(p["value"])/p["monthly"]) if p["verified"] else "—",
                             annual_return(p["payments"],date.fromisoformat(p["as_of"]),float(value)/p["monthly"]) if valid else "—"])
    elif tool=="signals":
        headers=["Replay day","Signal reason","5-session return","Index ETF return","Outcome"]
        for d in range(70,360,5):
            r=research.outlook([price(symbol,i) for i in range(d+1)],f"Day {d}")
            if r["regime"]=="Upward" and (r["estimate"] or 0)>0 and (r["wins"] or 0)>50:
                ret=100*(price(symbol,d+5)/price(symbol,d)-1)
                bench=100*(price("NIFTYBEES",d+5)/price("NIFTYBEES",d)-1)
                rows.append([d,f"Upward momentum · {r['n']} matching periods",f"{ret:+.2f}%",f"{bench:+.2f}%","Gain" if ret>0 else "Loss" if ret<0 else "Flat"])
        note="Replay sessions 70–364. Reconstructed simulated signals using only observations available on each decision day. Five-session outcomes include losing calls."
    elif tool=="journal":
        headers=["Replay day","Stock","Decision","Original reason","Five sessions later"]
        for entry in journal:
            d=entry["day"]; s=entry["symbol"]
            outcome=f"{100*(price(s,d+5)/price(s,d)-1):+.2f}% stock move" if day>=d+5 else "Pending"
            rows.append([d,s,entry["choice"],entry["reason"],outcome])
    elif tool=="challenge":
        headers=["Replay day","Stock close","Daily move"]
        for d in range(max(1,day-4),day+1):
            rows.append([d,money(price(symbol,d)/100),f"{100*(price(symbol,d)/price(symbol,d-1)-1):+.2f}%"])
        note="Simulated challenge with ₹1 lakh. Commit a choice to reveal the next five replay sessions."
        selected=request.args.get("decision",type=int)
        entry=next((e for e in journal if e["id"]==selected and e["symbol"]==symbol),None)
        if entry:
            d=entry["day"]; px=price(symbol,d)
            gain=(STARTING_CASH//px)*(price(symbol,d+5)-px) if entry["choice"]=="Buy" else 0
            idx=price("NIFTYBEES",d)
            bg=(STARTING_CASH//idx)*(price("NIFTYBEES",d+5)-idx)
            stories=[f"Day {d} decision · {entry['choice']} · Five-session gain {money(gain/100)} · Index ETF gain {money(bg/100)}"]
        history=research.cached("challenge-oct2025:"+symbol,86400,lambda:historical_round(symbol)).get("data")
        if history:
            headers=["Historical session","Stock close","Daily move"]
            rows=[[history[i][0],money(history[i][1]),f"{100*(history[i][1]/history[i-1][1]-1):+.2f}%"] for i in range(1,6)]
            note="October 2025 historical closes. Commit a ₹1 lakh paper decision to reveal session five against the Nifty 50 price index. Fees and dividends excluded."
            if entry:
                _,opening,index_open=history[5]
                ending,close,index_close=history[10]
                gain=int(100000/opening)*(close-opening) if entry["choice"]=="Buy" else 0
                stories=[f"{ending} · {entry['choice']} · Gain {money(gain)} · Nifty 50 equivalent {money(100000*(index_close/index_open-1))}"]
    return render_template("decision_lab.html",tools=TOOLS,sectors=sorted({ASSETS[s][1] for s in STOCKS}),stocks=STOCKS,tool=tool,symbol=symbol,other=other,budget=budget,limit=limit,shock=shock,rate=rate,months=months,headers=headers,rows=rows,note=note,stories=stories,csrf=portfolio.token())


# Register CSV routes after the blueprint is defined.
import scenarios
