"""Saved portfolios, user-defined allocation targets and exchange directory."""
import gzip
import json
import re
import secrets
import sqlite3
import sip_demo
import demo_equities
from contextlib import closing
from datetime import date
from decimal import Decimal, InvalidOperation

from flask import Blueprint, abort, current_app, redirect, render_template, request, session, url_for
from werkzeug.security import check_password_hash, generate_password_hash

from research import amfi_nav, cached, remote
from studio import ASSETS, FUNDS, connect, price

bp = Blueprint("portfolio", __name__)
D = Decimal


def token():
    return session.setdefault("portfolio_csrf", secrets.token_urlsafe(32))


def verify():
    if not secrets.compare_digest(request.form.get("csrf", ""), token()):
        abort(403)


def portfolio_db():
    db = connect()
    db.executescript("""
        CREATE TABLE IF NOT EXISTS members (
            id TEXT PRIMARY KEY, email TEXT NOT NULL UNIQUE, password_hash TEXT NOT NULL
        );
        CREATE TABLE IF NOT EXISTS investments (
            owner TEXT NOT NULL, market TEXT NOT NULL, symbol TEXT NOT NULL, quantity TEXT NOT NULL,
            average TEXT NOT NULL, mark TEXT NOT NULL, as_of TEXT NOT NULL, target TEXT NOT NULL,
            PRIMARY KEY(owner, market, symbol)
        );
    """)
    sip_demo.seed(db)
    return db


@bp.route("/account/<mode>", methods=["GET", "POST"])
def account(mode):
    if mode not in ("signin", "signup", "signout"):
        abort(404)
    if mode == "signout" and request.method != "POST":
        abort(405)
    error = None
    if request.method == "POST":
        verify()
        if mode == "signout":
            session.clear()
            return redirect(url_for("studio.overview"))
        email = request.form.get("email", "").strip().lower()
        password = request.form.get("password", "")
        with closing(portfolio_db()) as db, db:
            if mode == "signup":
                if session.get("member"):
                    return redirect(url_for("portfolio.report"))
                if not re.fullmatch(r"[^@\s]+@[^@\s]+\.[^@\s]+", email) or len(email)>254 or not 10 <= len(password) <= 256:
                    error = "Enter a valid email and a password of 10â€“256 characters."
                else:
                    owner = secrets.token_hex(24)
                    try:
                        db.execute("INSERT INTO members VALUES (?,?,?)", (owner,email,generate_password_hash(password)))
                    except sqlite3.IntegrityError:
                        error = "That email is already registered. Sign in to continue."
                    if not error and session.get("studio_id"):
                        for table, col in (("accounts","id"),("holdings","account"),("trades","account"),("alerts","account"),("wallet_orders","account"),("wallet_flows","account")):
                            db.execute(f"UPDATE {table} SET {col}=? WHERE {col}=?", (owner,session["studio_id"]))
            else:
                row = db.execute("SELECT * FROM members WHERE email=?", (email,)).fetchone()
                if not row or len(password)>256 or not check_password_hash(row["password_hash"], password):
                    error = "Email or password is incorrect."
                else:
                    owner = row["id"]
        if not error:
            session.clear()
            session.update(member=owner, studio_id=secrets.token_hex(24) if owner==sip_demo.OWNER else owner)
            return redirect(url_for("portfolio.report"))
    return render_template("member.html", mode=mode, csrf=token(), error=error, demo_password=sip_demo.PASSWORD)


def amount(name, maximum, positive=False):
    try:
        value = D(request.form.get(name, ""))
        if not value.is_finite() or not 0 <= value <= maximum or (positive and value == 0) or value.as_tuple().exponent < -6:
            raise ValueError
        return value
    except (ValueError, InvalidOperation) as exc:
        raise ValueError("Use valid nonnegative amounts with up to six decimal places.") from exc


@bp.route("/my-holdings", methods=["GET","POST"])
def report():
    owner = session.get("member")
    if not owner:
        return redirect(url_for("portfolio.account",mode="signin"))
    error = None
    with closing(portfolio_db()) as db, db:
        if request.method == "POST":
            verify()
            if owner == sip_demo.OWNER:
                abort(403)
            market = request.form.get("market")
            symbol = request.form.get("symbol","").strip().upper()
            try:
                if market not in ("NSE","BSE","MF") or not symbol or len(symbol)>100:
                    raise ValueError("Choose a market and enter the symbol or AMFI code.")
                if request.form.get("action") == "remove":
                    db.execute("DELETE FROM investments WHERE owner=? AND market=? AND symbol=?", (owner,market,symbol))
                else:
                    qty, avg, mark, target = (amount("qty",10**10),amount("average",10**8),amount("mark",10**8,True),amount("target",100))
                    day = date.fromisoformat(request.form.get("as_of",""))
                    if day > date.today():
                        raise ValueError("The valuation date cannot be in the future.")
                    if market != "MF" and qty != qty.to_integral_value():
                        raise ValueError("Stock quantities must be whole shares.")
                    db.execute("BEGIN IMMEDIATE")
                    others = db.execute("SELECT target FROM investments WHERE owner=? AND (market<>? OR symbol<>?)",(owner,market,symbol))
                    if sum(D(row[0]) for row in others) + target > 100:
                        raise ValueError("Combined target weights cannot exceed 100%.")
                    db.execute("INSERT OR REPLACE INTO investments VALUES (?,?,?,?,?,?,?,?)",
                               (owner,market,symbol,str(qty),str(avg),str(mark),day.isoformat(),str(target)))
                return redirect(url_for("portfolio.report"))
            except ValueError as exc:
                error = str(exc)
        rows = [dict(row) for row in db.execute("SELECT * FROM investments WHERE owner=? ORDER BY market,symbol",(owner,))]
        paper = [dict(row) for row in db.execute("SELECT h.symbol,h.qty,h.cost,a.day FROM holdings h JOIN accounts a ON a.id=h.account WHERE h.account=? AND h.qty>0",(owner,))]
    demo_history = sip_demo.history() if owner == sip_demo.OWNER else None
    stocks = demo_equities.holdings() if demo_history else []
    if demo_history:
        rows = [dict(market="MF",symbol=p["name"],quantity=p["units"],average=p["cost"]/p["units"],
                     mark=p["nav"],as_of=p["as_of"],target=D(p["target"])*D(".60")) for p in demo_history[0]] + stocks
    for row in rows:
        qty = D(row["quantity"])
        row.update(value=qty*D(row["mark"]), cost=row.get("cost",qty*D(row["average"])))
    total = sum(row["value"] for row in rows)
    for row in rows:
        gap = total * D(row["target"])/100 - row["value"]
        row.update(gap=gap, weight=100*row["value"]/total if total else 0,
                   action="Hold" if abs(gap)<D(".01") else "Consider buying" if gap>0 else "Consider trimming")
    for row in paper:
        row["value"] = row["qty"]*price(row["symbol"],row["day"])
    return render_template("member.html", mode="report", demo_history=demo_history, stocks=stocks, csrf=token(), error=error, rows=rows, paper=paper,
                           total=total, cost=sum(row["cost"] for row in rows), today=date.today(),
                           preset=request.args.get("symbol","")[:100], market=request.args.get("market","NSE"))


@bp.get("/instruments")
def instruments():
    market=request.args.get("market","NSE")
    if market not in ("NSE","BSE","MF"):
        abort(400)
    q=request.args.get("q","").strip()[:100].casefold()
    def directory():
        if market == "MF":
            return [(f["code"], f["name"]) for f in amfi_nav()]
        raw=remote(f"https://assets.upstox.com/market-quote/instruments/exchange/{market}.json.gz")
        records=json.loads(gzip.decompress(raw))
        return [(r["trading_symbol"], r.get("name") or r["trading_symbol"]) for r in records
                if r.get("segment")==market+"_EQ" and r.get("trading_symbol")]
    data=cached("directory:"+market, 86400, directory)
    entries=data.get("data",[])
    if not entries and market=="NSE":
        entries=[(s,v[0]) for s,v in ASSETS.items() if s not in FUNDS and s!="TATAMOTORS"]
    hits=[(s,n) for s,n in entries if all(t in (s+" "+n).casefold() for t in q.split())]
    page=max(1,request.args.get("page",1,type=int))
    return render_template("member.html",mode="directory",market=market,q=q,items=hits[(page-1)*50:page*50],
                           count=len(hits),page=page,status=data["status"],csrf=token())

@bp.get("/test-buy")
def test_buy():
    from studio import account_id, ensure_account, price
    universe = {s: v for s,v in ASSETS.items() if s not in FUNDS and s not in ("TATAMOTORS","NIFTYBEES")}
    symbol = request.args.get("symbol","RELIANCE")
    if symbol not in universe:
        abort(404)
    member = session.get("member")
    owner = account_id()
    with closing(portfolio_db()) as db, db:
        ensure_account(db,owner)
        cash,day = db.execute("SELECT cash,day FROM accounts WHERE id=?", (owner,)).fetchone()
        paper = db.execute("SELECT symbol,qty FROM holdings WHERE account=? AND qty>0",(owner,)).fetchall()
        rows = [dict(r) for r in db.execute("SELECT * FROM investments WHERE owner=?",(member,))]
    if member == sip_demo.OWNER:
        rows = demo_equities.holdings()
        plans,_ = sip_demo.history()
        rows += [dict(market="MF",symbol=p["name"],quantity=p["units"],mark=p["nav"]) for p in plans]
    for position in paper:
        ticker = position["symbol"]
        rows.append(dict(symbol=ticker,market="MF" if ticker in FUNDS else "Paper",
                         quantity=position["qty"],mark=D(price(ticker,day))/100))
    total, direct, sector, indirect = cash, 0, 0, 0
    funds = []
    for row in rows:
        ticker = row["symbol"]
        value = round(D(row["quantity"])*D(row["mark"])*100)
        total += value
        if row["market"] == "MF":
            known = symbol=="RELIANCE" and ticker in ("118955","HDFC Flexi Cap Fund")
            exposure = round(value*D(".0146")) if known else None
            funds.append((ticker,exposure))
            indirect += exposure or 0
        else:
            if ticker == symbol:
                direct += value
            if ticker in ASSETS and ASSETS[ticker][1] == universe[symbol][1]:
                sector += value
    return render_template("test_buy.html",symbol=symbol,universe=universe,day=day,funds=funds,
                           model=dict(cash=cash,total=total,direct=direct,sector=sector,
                                      indirect=indirect,price=price(symbol,day)))
