"""Replay wallet, test checkout and FY 2025-26 salary estimates."""
import hashlib
import hmac
import json
import os
import re
import secrets
from base64 import b64encode
from contextlib import closing
from urllib.request import Request, urlopen

from flask import Blueprint, abort, flash, jsonify, redirect, render_template, request, session, url_for
from studio import STARTING_CASH, account_id, connect, ensure_account, parse_target, price

bp = Blueprint("finance", __name__)


def tax_rows(salary, deductions):
    results = []
    for name, standard, bands, limit in (
        ("Old regime", 50000, [(250000, 5), (500000, 15), (1000000, 10)], 500000),
        ("New regime", 75000, [(400000*i, 5) for i in range(1, 7)], 1200000),
    ):
        # Each threshold adds the incremental rate above it.
        taxable = max(0, salary - standard - (deductions if name == "Old regime" else 0))
        slab = sum(max(0, taxable-threshold)*rate for threshold, rate in bands) / 100
        net = 0 if taxable <= limit else slab
        if name == "New regime" and taxable > limit:
            net = min(net, taxable-limit)
        total = int((net*1.04 + 5)//10)*10
        results.append((name, taxable, slab, slab-net, net*.04, total))
    return results


def keys():
    key = os.getenv("RAZORPAY_KEY_ID", "")
    secret = os.getenv("RAZORPAY_KEY_SECRET", "")
    return (key, secret) if key.startswith("rzp_test_") and secret else None


def gateway(path, payload=None):
    credentials = keys()
    if not credentials:
        abort(503, "Configure Razorpay test keys to use checkout.")
    auth = b64encode(":".join(credentials).encode()).decode()
    req = Request("https://api.razorpay.com/v1/" + path,
                  data=json.dumps(payload).encode() if payload else None,
                  headers={"Authorization": "Basic " + auth, "Content-Type": "application/json"})
    try:
        with urlopen(req, timeout=8) as response:
            return json.load(response)
    except (OSError, ValueError):
        abort(502, "Razorpay test service unavailable. Try again.")


@bp.before_request
def protect():
    if request.method == "POST":
        csrf = session.get("studio_csrf")
        if not csrf or not secrets.compare_digest(csrf, request.form.get("csrf", "")):
            abort(403)


@bp.get("/wallet")
def wallet():
    owner = account_id()
    with closing(connect()) as db, db:
        ensure_account(db, owner)
        account = db.execute("SELECT * FROM accounts WHERE id=?", (owner,)).fetchone()
        positions = db.execute("SELECT * FROM holdings WHERE account=?", (owner,)).fetchall()
        realized = db.execute("SELECT COALESCE(SUM(realized),0) FROM trades WHERE account=?", (owner,)).fetchone()[0]
        net = db.execute("SELECT COALESCE(SUM(amount),0) FROM wallet_flows WHERE account=?", (owner,)).fetchone()[0]
        flows = db.execute("SELECT * FROM wallet_flows WHERE account=? ORDER BY rowid DESC LIMIT 25", (owner,)).fetchall()
    value = sum(p["qty"]*price(p["symbol"], account["day"]) for p in positions)
    unrealized = value - sum(p["cost"] for p in positions)
    equity = account["cash"] + value
    contributed = STARTING_CASH + net
    try:
        salary = int(request.args.get("salary", 1200000))
        deductions = int(request.args.get("deductions", 0))
        reserve = int(request.args.get("reserve", 0))
        if not (0 <= deductions <= salary <= 5000000 and 0 <= reserve <= 100):
            raise ValueError
    except ValueError:
        abort(400, "Use whole rupees up to 50 lakh, deductions within salary and a reserve from 0 to 100%.")
    return render_template("wallet.html", cash=account["cash"], equity=equity, value=value, realized=realized,
                           unrealized=unrealized, contributed=contributed, flows=flows, reserve=reserve,
                           after=realized-round(max(realized,0)*reserve/100),
                           difference=equity-contributed-realized-unrealized, salary=salary, deductions=deductions,
                           taxes=tax_rows(salary,deductions), checkout=bool(keys()), token=secrets.token_hex(24),
                           csrf=session.setdefault("studio_csrf",secrets.token_hex(24)))


def transfer(owner, reference, amount, kind):
    with closing(connect()) as db, db:
        db.execute("BEGIN IMMEDIATE")
        ensure_account(db, owner)
        if db.execute("SELECT 1 FROM wallet_flows WHERE account=? AND reference=?", (owner,reference)).fetchone():
            return
        updated = db.execute("UPDATE accounts SET cash=cash+? WHERE id=? AND cash+?>=0", (amount,owner,amount))
        if not updated.rowcount:
            raise ValueError("Withdrawal exceeds available paper cash.")
        db.execute("""INSERT INTO wallet_flows(account,reference,amount,kind,balance)
                      SELECT id,?,?,?,cash FROM accounts WHERE id=?""", (reference,amount,kind,owner))


@bp.post("/wallet/transfer")
def paper_transfer():
    kind = request.form.get("kind")
    token = request.form.get("token","")
    if kind not in ("Paper deposit", "Paper withdrawal") or not re.fullmatch("[0-9a-f]{48}",token):
        abort(400)
    try:
        amount = parse_target(request.form.get("amount",""))
        transfer(account_id(),token,amount if kind=="Paper deposit" else -amount,kind)
        flash("Paper transfer recorded.")
    except ValueError as error:
        flash(str(error))
    return redirect(url_for("finance.wallet"),303)


@bp.post("/wallet/order")
def order():
    try:
        amount = parse_target(request.form.get("amount",""))
    except ValueError:
        abort(400)
    if amount < 100:
        abort(400)
    result = gateway("orders", {"amount":amount,"currency":"INR"})
    with closing(connect()) as db, db:
        db.execute("INSERT INTO wallet_orders VALUES (?,?,?)",(result["id"],account_id(),amount))
    return jsonify(order_id=result["id"],amount=amount,key=keys()[0])


@bp.post("/wallet/verify")
def verify():
    credentials = keys()
    if not credentials:
        abort(503)
    owner = account_id()
    order_id = request.form.get("razorpay_order_id","")
    payment = request.form.get("razorpay_payment_id","")
    if not re.fullmatch(r"pay_[A-Za-z0-9]+",payment):
        abort(400)
    with closing(connect()) as db:
        saved = db.execute("SELECT * FROM wallet_orders WHERE id=? AND account=?", (order_id,owner)).fetchone()
    if not saved:
        abort(404)
    signature = hmac.new(credentials[1].encode(), f"{order_id}|{payment}".encode(), hashlib.sha256).hexdigest()
    if not secrets.compare_digest(signature,request.form.get("razorpay_signature","")):
        abort(403)
    result = gateway("payments/"+payment)
    if (result.get("order_id"),result.get("amount"),result.get("currency"),result.get("status")) != (
            order_id,saved["amount"],"INR","captured"):
        abort(409, "Payment capture pending.")
    transfer(owner,order_id,saved["amount"],"Razorpay test deposit")
    return jsonify(ok=True)

