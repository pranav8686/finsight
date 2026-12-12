"""Research data for education and paper-trading workflows."""
import json
import math
import os
import re
from concurrent.futures import ThreadPoolExecutor
from datetime import date, datetime, timezone
from time import monotonic
from urllib.parse import quote, urlencode, urlsplit
from urllib.request import Request, urlopen

from flask import Blueprint, current_app, jsonify, render_template, request

from studio import ASSETS, FUNDS

bp = Blueprint("research", __name__)
CACHE = {}
MARKETS = {
    "NIFTY 50": "^NSEI",
    "SENSEX": "^BSESN",
    "BANK NIFTY": "^NSEBANK",
    "Brent crude": "BZ=F",
    "USD/INR": "INR=X",
}
TOPICS = {
    "Energy and shipping": (
        r"\b(crude|brent|hormuz|oil prices?|shipping|sanctions|oil supply|red sea)\b",
        "Energy · Transport · Industrials",
        "Check crude prices, refining margins and fuel costs. Producers, refiners and fuel buyers can react differently.",
        "energy",
    ),
    "Geopolitics": (
        r"\b(war|military|missile|ceasefire|geopolitical|conflict)\b",
        "Equities · Energy · Currency",
        "Check the geographic exposure, Brent and USD/INR. A headline alone cannot establish what drove a market move.",
        "risk_off",
    ),
    "Rates and liquidity": (
        r"\b(repo rate|rbi|interest rates?|rate cuts?|bond yields?|inflation)\b",
        "Banks · Debt funds · Rate-sensitive shares",
        "Check funding costs, loan repricing and bond duration before drawing conclusions.",
        "risk_off",
    ),
    "Technology demand": (
        r"\b(technology|tech stocks?|it sector|software|semiconductor|artificial intelligence)\b",
        "Technology · Exporters",
        "Check client spending, currency exposure and company guidance.",
        "tech",
    ),
}
NEWS_QUERY = 'India AND (Nifty OR Sensex OR RBI OR earnings OR "crude oil" OR "GIFT Nifty" OR "stock market")'


def remote(url, headers=None):
    req = Request(url, headers={"User-Agent": "FinSight Research/1.0", **(headers or {})})
    with urlopen(req, timeout=5) as response:
        payload = response.read(8_000_001)
        if len(payload) > 8_000_000:
            raise ValueError("Provider response exceeded size limit")
        return payload


def number(value):
    try:
        result = float(value)
    except (TypeError, ValueError, OverflowError):
        return None
    return result if math.isfinite(result) else None


def timestamp():
    return datetime.now(timezone.utc).isoformat(timespec="seconds")


def cached(key, ttl, loader):
    now = monotonic()
    saved = CACHE.get(key)
    if saved and now < saved[0]:
        return saved[1]
    try:
        result = {"status": "available", "data": loader(), "fetched": timestamp()}
    except Exception:
        current_app.logger.warning("Research provider unavailable: %s", key)
        previous = saved[1] if saved else {}
        if previous.get("data") is not None:
            result = {**previous, "status": "cached"}
        else:
            result = {"status": "unavailable"}
    CACHE[key] = (now + (ttl if result["status"] == "available" else 60), result)
    return result


def quote_data(ticker):
    url = "https://query1.finance.yahoo.com/v8/finance/chart/" + quote(ticker, safe="")
    meta = json.loads(remote(url + "?interval=5m&range=1d"))["chart"]["result"][0]["meta"]
    last = number(meta.get("regularMarketPrice"))
    previous = number(meta.get("chartPreviousClose"))
    trade_time = meta.get("regularMarketTime")
    if last is None or trade_time is None:
        raise ValueError("Incomplete quote")
    return {"value": last, "currency": meta.get("currency"),
            "change": 100 * (last / previous - 1) if previous else None,
            "as_of": datetime.fromtimestamp(trade_time, timezone.utc).isoformat(),
            "change_label": "vs chart prior close"}


def sensex_quote():
    def groww():
        url = "https://groww.in/v1/api/stocks_data/v1/tr_live_indices/exchange/BSE/segment/CASH/SENSEX/latest"
        row = json.loads(remote(url, {"User-Agent":"Mozilla/5.0","Referer":"https://groww.in/"}))
        value = number(row.get("value"))
        stamp = number(row.get("tsInMillis"))
        if row.get("symbol") != "SENSEX" or not value or value <= 0 or not stamp:
            raise ValueError("Incomplete SENSEX quote")
        # The provider currently sends epoch seconds despite the field name.
        if stamp >= 1e12:
            stamp /= 1000
        if stamp <= 0 or stamp > datetime.now(timezone.utc).timestamp() + 60:
            raise ValueError("Invalid SENSEX market timestamp")
        return {"value":value, "currency":"INR", "change":number(row.get("dayChangePerc")),
                "as_of":datetime.fromtimestamp(stamp,timezone.utc).isoformat(),
                "source":"Groww", "change_label":"vs previous close"}

    def load():
        candidates = []
        prior = CACHE.get("sensex-latest")
        if prior and prior[1].get("data"):
            candidates.append(prior[1]["data"])
        with ThreadPoolExecutor(max_workers=2) as pool:
            feeds = [(pool.submit(groww),"Groww"), (pool.submit(quote_data,"^BSESN"),"Yahoo Finance")]
            received = False
            for future, source in feeds:
                try:
                    row = future.result()
                    candidates.append({**row,"source":source})
                    received = True
                except (OSError, ValueError, KeyError, IndexError, TypeError, OverflowError):
                    continue
        if not received:
            raise ValueError("SENSEX feeds unavailable")
        return max(candidates,key=lambda r:datetime.fromisoformat(r["as_of"]))

    return cached("sensex-latest",15,load)


def gift_data(endpoint):
    token = os.environ.get("FINSIGHT_GIFT_TOKEN")
    payload = json.loads(remote(endpoint, {"Authorization": f"Bearer {token}"} if token else None))
    as_of = datetime.fromisoformat(payload["as_of"])
    value = number(payload.get("value"))
    if value is None or value <= 0 or as_of.utcoffset() is None:
        raise ValueError("Invalid GIFT Nifty quote")
    return {"value": value, "change": number(payload.get("change_pct")), "as_of": as_of.isoformat(),
            "contract": str(payload["contract"]), "change_label": "vs prior settlement"}


def earnings(ticker):
    import yfinance as yf

    statement = yf.Ticker(ticker).get_income_stmt(freq="quarterly")
    rows = []
    for period in sorted(statement.columns, reverse=True):
        row = {"period": period.date().isoformat()}
        for name, field in (("TotalRevenue", "revenue"), ("NetIncome", "income"),
                            ("OperatingIncome", "operating"), ("DilutedEPS", "eps")):
            row[field] = number(statement.loc[name, period]) if name in statement.index else None
        if any(row[field] is not None for field in ("revenue", "income", "operating", "eps")):
            rows.append(row)
    if not rows:
        raise ValueError("No quarterly statements")
    return rows[:5]


def link(url):
    try:
        parts = urlsplit(url or "")
        return url if parts.scheme in ("https", "http") and parts.hostname and not parts.username else None
    except ValueError:
        return None


def describe(title):
    for topic, (pattern, sectors, explanation, scenario) in TOPICS.items():
        if re.search(pattern, title, re.IGNORECASE):
            return {"topic": topic, "sectors": sectors, "explanation": explanation, "scenario": scenario}
    return None


def headlines(key):
    query = urlencode({"q": NEWS_QUERY, "language": "en", "sortBy": "publishedAt", "pageSize": 25})
    payload = json.loads(remote("https://newsapi.org/v2/everything?" + query, {"X-Api-Key": key}))
    if payload.get("status") != "ok":
        raise ValueError("News feed error")
    seen = set()
    articles = []
    for item in payload["articles"]:
        title = (item.get("title") or "").strip()
        url = link(item.get("url"))
        if not title or title == "[Removed]" or not url or title.casefold() in seen:
            continue
        seen.add(title.casefold())
        articles.append({"title": title, "url": url, "source": item["source"].get("name"),
                         "published": item.get("publishedAt"), "impact": describe(title)})
    return articles[:12]


def amfi_nav():
    for host in ("portal.amfiindia.com", "www.amfiindia.com"):
        try:
            raw = remote("https://" + host + "/spages/NAVAll.txt")
            return parse_amfi(raw.decode("utf-8-sig", errors="replace"))
        except (OSError, ValueError):
            continue
    raise ValueError("AMFI feed unavailable")


def archived_funds():
    from sip_demo import PLANS
    rows = [(name, code, float(nav), "04-Dec-2026", "HDFC Mutual Fund")
            for name, code, _, nav, _ in PLANS]
    rows.extend([
        ("HDFC Nifty 50 Index Fund", "119063", 251.5818, "04-Dec-2026", "HDFC Mutual Fund"),
        ("UTI Nifty 50 Index Fund", "120716", 167.6055, "30-Jun-2026", "UTI Mutual Fund"),
    ])
    return [dict(name=name+" - Direct Growth", code=code, nav=nav, date=day, house=house)
            for name,code,nav,day,house in rows]


def parse_amfi(raw):
    funds = {}
    category = group = ""
    for line in raw.splitlines():
        parts = [field.strip() for field in line.split(";")]
        if len(parts) == 1 and line.strip():
            if "Schemes" in line:
                category = line.strip()
            elif not line.startswith("Scheme Code"):
                group = line.strip()
        if len(parts) == 6 and parts[0].isdigit():
            nav = number(parts[4])
            if nav is not None and nav > 0:
                funds[parts[0]] = {"code": parts[0], "name": parts[3], "nav": nav, "date": parts[5],
                                   "category": category, "house": group}
    if not funds:
        raise ValueError("AMFI returned no NAV records")
    return list(funds.values())


@bp.get("/research")
def index():
    return render_template("research.html", offline_funds=archived_funds(), assets={ticker: data for ticker, data in ASSETS.items()
                                                    if ticker not in ("NIFTYBEES","TATAMOTORS") and ticker not in FUNDS})


@bp.get("/api/research/<section>")
def data(section):
    if section in ("market", "ticker"):
        jobs = list(MARKETS.items())
        if section == "ticker":
            jobs = jobs[:3] + [(symbol, symbol + ".NS") for symbol in ASSETS if symbol not in FUNDS and symbol != "TATAMOTORS"]
        with ThreadPoolExecutor(max_workers=len(jobs)) as pool:
            futures = [(label, pool.submit(quote_data_with_context, current_app._get_current_object(), ticker))
                       for label, ticker in jobs]
            results = [{"name": label, **future.result()} for label, future in futures]
        if section == "ticker":
            return jsonify(results)
        endpoint = os.environ.get("FINSIGHT_GIFT_URL", "")
        row = cached("gift", 60, lambda: gift_data(endpoint)) if endpoint.startswith("https://") else {"status": "setup"}
        return jsonify([{"name": "GIFT Nifty", **row}, *results])
    if section == "news":
        key = os.environ.get("FINSIGHT_NEWS_API_KEY")
        return jsonify(cached("news", 1200, lambda: headlines(key)) if key else {"status": "setup"})
    if section == "earnings":
        ticker = request.args.get("symbol", "").upper()
        if not re.fullmatch(r"[A-Z0-9][A-Z0-9&-]{0,24}", ticker):
            return jsonify(status="invalid"), 400
        return jsonify(cached("earnings:" + ticker, 1800, lambda: earnings(ticker + ".NS")))
    if section == "funds":
        terms = request.args.get("q", "index fund")[:120].lower().split()
        codes = request.args.get("codes", "").split(",")
        result = cached("amfi", 1800, amfi_nav)
        if "data" not in result:
            result = {"data": archived_funds(), "status": "archive"}
        matches = [fund for fund in result["data"] if
                   (fund["code"] in codes if codes != [""] else
                    all(term in (fund["name"]+" "+fund["code"]).lower() for term in terms))]
        return jsonify(**{**result, "data": matches[:24], "total": len(matches)})
    return jsonify(status="unknown"), 404


def quote_data_with_context(app, ticker):
    with app.app_context():
        if ticker == "^BSESN":
            return sensex_quote()
        return cached("quote:" + ticker, 60, lambda: quote_data(ticker))

# IPO listings are fetched per status and page to respect provider limits.
@bp.get("/ipos")
def ipo_desk():
    status = request.args.get("status", "open")
    if status not in ("open", "upcoming", "closed", "listed", "archive", "saved"):
        status = "open"
    page = max(1, min(100, request.args.get("page", 1, type=int)))
    key = os.environ.get("FINSIGHT_IPO_API_KEY")
    result = {"status": "available", "data": {"items": [], "pages": 1}}
    if status == "archive":
        result["data"]["items"] = [normalize_ipo({
            "name": "Bajaj Housing Finance", "symbol": "BAJAJHFL", "startDate": "2024-09-09",
            "endDate": "2024-09-11", "listingDate": "2024-09-16", "priceRange": "66-70", "minQty": 214,
            "type": "Mainboard", "id": "BAJAJHFL-2024",
            "nseInfoUrl": "https://groww.in/ipo/bajaj-housing-finance-ipo"})]
    elif status != "saved":
        def get_list():
            params = urlencode({"status": status, "page": page})
            headers = {"x-api-key": key} if key else None
            payload = json.loads(remote("https://api.ipoalerts.in/ipos?" + params, headers))
            return {"items": [normalize_ipo(row) for row in payload["ipos"] if row.get("name")],
                    "pages": int(payload.get("meta", {}).get("totalPages") or 1)}
        result = cached(f"ipos:{status}:{page}", 300, get_list)
    if page == 1 and status in ("open", "upcoming", "closed") and result["status"] == "unavailable":
        # Published issue windows as observed on 6 December. Never present these as live subscriptions.
        snapshot = {
            "open": [("Encube Ethicals", "03", "07", "625-657", 22),
                     ("Travelstack Tech", "04", "08", "166-175", 85),
                     ("TMC Transformers India", "04", "08", "611-642", 23)],
            "upcoming": [("Gujarat Victory Forgings", "07", "09", "142-152", 98)],
            "closed": [("Monomark Engineering India", "02", "04", "60-65", 225)],
        }
        records = [normalize_ipo({"id": name + "-2026", "name": name, "type": "Mainboard",
                   "startDate": "2026-12-" + start, "endDate": "2026-12-" + end,
                   "priceRange": band, "minQty": lot,
                   "nseInfoUrl": "https://www.ipomarket.in/ipo-calendar/december-2026"})
                   for name, start, end, band, lot in snapshot[status]]
        result = {"status": "snapshot", "data": {"items": records, "pages": 1}}
    return render_template("ipos.html", result=result, status=status, page=page, preview=not key)


def normalize_ipo(row):
    band = str(row.get("priceRange") or "").strip()
    prices = re.fullmatch(r"(?:₹\s*)?([\d,]+(?:\.\d+)?)(?:\s*[-–]\s*(?:₹\s*)?([\d,]+(?:\.\d+)?))?", band)
    cap = number((prices[2] or prices[1]).replace(",", "")) if prices else None
    quantity = number(row.get("minQty"))
    return {"id": str(row.get("id") or row.get("symbol") or row["name"]), "name": row["name"],
            "symbol": row.get("symbol"), "type": row.get("type"), "band": band, "cap": cap,
            "lot": int(quantity) if quantity and quantity.is_integer() and quantity > 0 else None,
            "open": row.get("startDate"), "close": row.get("endDate"), "listing": row.get("listingDate"),
            "url": link(row.get("nseInfoUrl")) or link(row.get("bseInfoUrl"))}
@bp.get("/api/research/candles/<symbol>/<scale>")
def stock_candles(symbol, scale):
    ranges = {"5m": "5d", "1h": "1mo", "1d": "3mo", "1wk": "1y"}
    if symbol not in ASSETS or symbol in FUNDS or scale not in ranges:
        return jsonify(status="invalid"), 400

    def load():
        url = "https://query1.finance.yahoo.com/v8/finance/chart/" + quote(symbol + ".NS")
        result = json.loads(remote(url + "?" + urlencode({"interval":scale, "range":ranges[scale]})))["chart"]["result"][0]
        values = result["indicators"]["quote"][0]
        bars = []
        for moment, opening, high, low, close in zip(result.get("timestamp", []), *(values[key] for key in ("open", "high", "low", "close"))):
            if all(number(v) is not None for v in (opening, high, low, close)):
                bars.append([moment, opening, high, low, close])
        if not bars:
            raise ValueError("No candles")
        return bars[-60:]
    return jsonify(cached("candles:" + symbol + scale, 90, load))


@bp.get("/api/research/stories/<symbol>")
def stock_stories(symbol):
    if symbol not in ASSETS:
        return jsonify(status="invalid"), 400
    terms = ASSETS[symbol][0] + (" mutual fund" if symbol in FUNDS else " India shares")
    return jsonify(cached("stories:" + symbol, 600, lambda: company_stories(terms)))


def company_stories(terms, limit=5):
    import xml.etree.ElementTree as ET
    url = "https://news.google.com/rss/search?" + urlencode({"q":terms + " when:7d","hl":"en-IN","gl":"IN","ceid":"IN:en"})
    articles = []
    for story in ET.fromstring(remote(url)).findall("./channel/item"):
        address = link(story.findtext("link"))
        if address and story.findtext("title"):
            articles.append({"title":story.findtext("title"), "url":address, "date":story.findtext("pubDate"), "publisher":story.findtext("source")})
    return articles[:limit]
SHARE_RANGES = {"1D":"5m", "1M":"1d", "3M":"1d", "1Y":"1wk", "5Y":"1mo"}


@bp.get("/shares/<exchange>/<symbol>")
def share(exchange, symbol):
    if exchange not in ("NSE","BSE") or not re.fullmatch(r"[A-Za-z0-9&_.+%-]{1,40}",symbol):
        return "Unknown exchange or symbol", 404
    symbol = symbol.upper()
    name = request.args.get("name","").strip()[:120] or ASSETS.get(symbol,(symbol,))[0]
    ticker = symbol + (".NS" if exchange=="NSE" else ".BO")
    period = request.args.get("range","3M").upper()
    if period not in SHARE_RANGES:
        period = "3M"
    section = request.args.get("section")
    if section in ("holders", "dividends"):
        loader = institutional_ownership if section == "holders" else dividend_history
        result = cached(section + ":" + ticker, 3600, lambda: loader(ticker))
        return render_template("_ownership.html", section=section, result=result)
    if section == "earnings":
        return jsonify(cached("earnings:"+ticker, 1800, lambda: earnings(ticker)))
    if section == "news":
        return jsonify(cached("share-news:"+exchange+":"+name,600,lambda: company_stories(name+" India shares")))
    def load():
        params = urlencode({"range":period.lower(),"interval":SHARE_RANGES[period]})
        url = "https://query1.finance.yahoo.com/v8/finance/chart/"+quote(ticker,safe="")
        source=json.loads(remote(url+"?"+params))["chart"]["result"][0]
        meta=source["meta"]
        if str(meta.get("symbol","")).upper()!=ticker:
            raise ValueError("Instrument mismatch")
        fields=source["indicators"]["quote"][0]
        bars=[]
        volumes=fields.get("volume") or []
        for i,(stamp,o,h,l,c) in enumerate(zip(source["timestamp"],*(fields[k] for k in ("open","high","low","close")))):
            if all(number(v) is not None for v in (o,h,l,c)):
                bars.append([stamp,o,h,l,c,number(volumes[i]) if i<len(volumes) else None])
        if not bars:
            raise ValueError("No bars")
        return {"bars":bars,"name":meta.get("longName") or meta.get("shortName"),
                "price":number(meta.get("regularMarketPrice")), "time":meta.get("regularMarketTime"),
                "high":number(meta.get("fiftyTwoWeekHigh")), "low":number(meta.get("fiftyTwoWeekLow"))}
    result=cached("share:"+ticker+period,120,load)
    return render_template("share.html",result=result,exchange=exchange,symbol=symbol,name=name,
                           ranges=SHARE_RANGES,period=period,trade=exchange=="NSE" and symbol in ASSETS)
ARTICLE_TOPICS = {"Rumor Radar": '("NSE" OR "BSE") ("market rumour" OR "exchange clarification" OR "market speculation")', "Markets": "India (Nifty OR Sensex OR stock market)", "IPOs": "India IPO",
                  "Mutual funds": "India mutual funds", "Earnings": "India quarterly earnings",
                  "Economy": "India (RBI OR inflation OR monetary policy)"}


@bp.get("/articles")
def articles():
    from email.utils import parsedate_to_datetime
    topic = request.args.get("topic", "Markets")
    if topic not in ARTICLE_TOPICS:
        topic = "Markets"
    def latest():
        records = []
        seen = set()
        for story in company_stories(ARTICLE_TOPICS[topic], 40):
            try:
                published = parsedate_to_datetime(story["date"]).astimezone(timezone.utc)
            except (TypeError, ValueError, OverflowError):
                continue
            title = story["title"].strip()
            if title.casefold() in seen:
                continue
            seen.add(title.casefold())
            records.append({**story,"published":published.isoformat(timespec="minutes")})
        return sorted(records, key=lambda row:row["published"], reverse=True)[:20]
    feed = cached("articles:"+topic, 120, latest)
    if feed["status"] == "unavailable" and topic == "Markets":
        feed = {"status":"archive","data":[{
            "title":"Banking shares lead a rebound in Indian benchmarks on 4 December",
            "publisher":"Upstox","published":"2026-12-04T16:06+05:30",
            "url":"https://upstox.com/news/market-news/stocks/market-wrap-dec-4-sensex-rises-430-pts-nifty-50-near-25-700-as-bank-stocks-rally-hcl-tech-axis-bank-lead-gains/article-204507/"}]}
    template = "_article_items.html" if request.args.get("fragment")=="1" else "articles.html"
    return render_template(template, feed=feed, topics=ARTICLE_TOPICS, topic=topic)

def institutional_ownership(ticker):
    import yfinance as yf
    frame = yf.Ticker(ticker).institutional_holders
    rows = []
    if frame is not None:
        for row in frame.to_dict("records"):
            share = number(row.get("pctHeld"))
            if row.get("Holder") and share is not None and 0 <= share <= 1:
                rows.append({"name": row["Holder"], "pct": 100*share,
                             "date": str(row.get("Date Reported") or "")[:10]})
    if not rows:
        raise ValueError("No reported institutions")
    return sorted(rows, key=lambda row: -row["pct"])[:10]


def dividend_history(ticker):
    url = "https://query1.finance.yahoo.com/v8/finance/chart/" + quote(ticker, safe="")
    payload = json.loads(remote(url + "?range=5y&interval=1mo&events=div"))["chart"]["result"][0]
    if str(payload["meta"].get("symbol", "")).upper() != ticker:
        raise ValueError("Unexpected instrument")
    events = payload.get("events", {}).get("dividends", {}).values()
    return [{"amount":event["amount"], "date":datetime.fromtimestamp(event["date"],timezone.utc).date().isoformat()}
            for event in sorted(events, key=lambda event:event["date"], reverse=True)[:12]
            if number(event.get("amount")) is not None]
@bp.get("/signals")
def signals():
    from studio import price
    mode = "replay" if request.args.get("mode") == "replay" else "market"
    symbols = [s for s in ASSETS if s not in FUNDS and s not in ("TATAMOTORS", "NIFTYBEES")]
    def one(symbol):
        if mode == "replay":
            result = outlook([price(symbol, day) for day in range(365)], "Replay session 364")
            # Replay turnover is illustrative and deterministic per symbol and day.
            import random
            rng = random.Random(symbol + ":volume:364")
            volumes = [rng.randint(300000, 1800000) for _ in range(21)]
            result.update(volume=volumes[-1], rvol=20*volumes[-1]/sum(volumes[:-1]))
            return result
        def load():
            url = "https://query1.finance.yahoo.com/v8/finance/chart/" + quote(symbol + ".NS")
            chart = json.loads(remote(url + "?range=2y&interval=1d"))["chart"]["result"][0]
            if chart["meta"].get("symbol") != symbol + ".NS":
                raise ValueError("Instrument mismatch")
            series = chart["indicators"]["adjclose"][0]["adjclose"]
            points = [(stamp, number(v)) for stamp,v in zip(chart["timestamp"],series)]
            # Exclude today's potentially incomplete bar using the exchange time zone.
            from datetime import timedelta
            ist = timezone(timedelta(hours=5, minutes=30))
            today = datetime.now(ist).date()
            points = [(datetime.fromtimestamp(t,ist).date(),v) for t,v in points
                      if v is not None and v>0 and datetime.fromtimestamp(t,ist).date()<today]
            result = outlook([v for _,v in points],points[-1][0].isoformat())
            volumes = chart["indicators"].get("quote", [{}])[0].get("volume") or []
            by_date = {datetime.fromtimestamp(t,ist).date(): number(v)
                       for t,v in zip(chart["timestamp"], volumes)}
            window = [by_date.get(d) for d,_ in points[-21:]]
            if len(window) == 21 and all(v is not None and v >= 0 for v in window) and sum(window[:-1]) > 0:
                result.update(volume=int(window[-1]), rvol=20*window[-1]/sum(window[:-1]))
            return result
        with app.app_context():
            return cached("atlas-volume:"+symbol,1800,load).get("data")
    app=current_app._get_current_object()
    with ThreadPoolExecutor(max_workers=8) as pool:
        rows = [(s,r) for s,r in zip(symbols,pool.map(one,symbols)) if r]
    rows.sort(key=lambda item:(item[1]["estimate"] is not None,item[1]["estimate"] or 0),reverse=True)
    active_volume = request.args.get("volume") == "active"
    picks, waiting = [], []
    for symbol, row in rows:
        checks = [
            (row["regime"] == "Upward", "Needs a positive five-session move and a close above its 20-session average"),
            (row["estimate"] is not None and row["estimate"] > 0, "Needs a positive median follow-through across at least five comparable periods"),
            (row["wins"] is not None and row["wins"] > 50, "Needs gains in more than half of comparable periods"),
        ]
        if active_volume:
            checks.append((row.get("rvol", 0) >= 1.5, "Needs reported volume at least 1.5 times its recent average"))
        missing = [reason for passed, reason in checks if not passed]
        if missing:
            waiting.append((symbol, row, missing))
        else:
            picks.append((symbol, row))
    waiting.sort(key=lambda item: len(item[2]))
    return render_template("signals.html", picks=picks[:3], qualified=len(picks), waiting=waiting[:3],
                           available=len(rows), universe=len(symbols), mode=mode, names=ASSETS, active_volume=active_volume)



def outlook(values, as_of):
    import statistics
    if len(values)<46:
        raise ValueError("Insufficient price history")
    def state(i):
        mean = sum(values[i-19:i+1])/20
        return (values[i]>mean, values[i]>values[i-5])
    last=len(values)-1
    regime=state(last)
    # Earlier observations use only prices available at the observation date.
    observations = [100*(values[i+5]/values[i]-1) for i in range(last-5,18,-5) if state(i)==regime]
    valid=len(observations)>=5
    return {"regime":"Upward" if all(regime) else "Downward" if not any(regime) else "Mixed",
            "move":100*(values[-1]/values[-6]-1), "n":len(observations),"as_of":as_of,
            "estimate":statistics.median(observations) if valid else None,
            "wins":100*sum(v>0 for v in observations)/len(observations) if valid else None}
