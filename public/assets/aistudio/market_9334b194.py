"""
Market data helpers
===================
* live quotes + price history for NSE stocks  (Yahoo Finance via yfinance - free, may be
  delayed a few minutes; NOT a licensed real-time feed)
* NSE stock list  (NSE's official CSV, with a built-in fallback list if NSE blocks the request)
* mutual fund list + NAV history  (AMFI daily NAV file, mfapi.in for history)

Mutual fund NAVs are published once per day by the fund houses - there is no intraday MF price.
"""
import csv
import io
import math
import time
from bisect import bisect_right
from datetime import datetime, timedelta

import requests
import yfinance as yf

UA = {"User-Agent": ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                     "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")}

# --------------------------------------------------------------------------- tiny TTL cache
_CACHE = {}


def cached(key, ttl, fn):
    """Return fn() result cached for `ttl` seconds. None/empty results are never cached."""
    now = time.time()
    hit = _CACHE.get(key)
    if hit and now - hit[0] < ttl:
        return hit[1]
    val = fn()
    if val:
        _CACHE[key] = (now, val)
    return val


# --------------------------------------------------------------------------- symbols
# Tickers that changed on the exchange (Tata Motors demerged in Oct 2025).
YF_ALIASES = {"TATAMOTORS": "TMPV"}


def yf_symbol(symbol):
    s = symbol.upper().strip()
    return YF_ALIASES.get(s, s) + ".NS"


INDICES = {"NIFTY 50": "^NSEI", "SENSEX": "^BSESN", "NIFTY BANK": "^NSEBANK"}

# NIFTY 50 constituents. NSE rebalances twice a year (Jan / Jul) - cross-check on nseindia.com.
NIFTY50_SYMBOLS = [
    "RELIANCE", "HDFCBANK", "ICICIBANK", "INFY", "TCS", "BHARTIARTL", "ITC",
    "LT", "SBIN", "AXISBANK", "KOTAKBANK", "BAJFINANCE", "HINDUNILVR",
    "SUNPHARMA", "TITAN", "MARUTI", "M&M", "NTPC", "POWERGRID", "ONGC",
    "TMPV", "TATASTEEL", "JSWSTEEL", "HCLTECH", "WIPRO", "TECHM",
    "ASIANPAINT", "NESTLEIND", "ULTRACEMCO", "GRASIM", "ADANIENT",
    "ADANIPORTS", "COALINDIA", "BPCL", "EICHERMOT", "HEROMOTOCO",
    "BAJAJ-AUTO", "BAJAJFINSV", "DIVISLAB", "DRREDDY", "CIPLA",
    "APOLLOHOSP", "HDFCLIFE", "SBILIFE", "INDUSINDBK", "BRITANNIA",
    "TATACONSUM", "TRENT", "HINDALCO", "SHRIRAMFIN", "JIOFIN",
]


def _r2(v):
    return None if v is None else round(float(v), 2)


def _close_series(raw, ticker):
    """Close prices for one ticker out of a yf.download() frame (handles 1-ticker shape)."""
    try:
        s = raw[ticker]["Close"]
    except Exception:
        try:
            s = raw["Close"]
        except Exception:
            return None
    if hasattr(s, "columns"):
        s = s.iloc[:, 0]
    return s.dropna()


# --------------------------------------------------------------------------- live quotes
def live_quote(symbol):
    """Dict with price / previous close / change / day + 52-week range, or None if unavailable."""
    sym = symbol.upper().strip()

    def _go():
        t = yf.Ticker(yf_symbol(sym))
        fi = None
        try:
            fi = t.fast_info
        except Exception:
            pass

        def g(*keys):
            for k in keys:
                try:
                    v = fi[k]
                    if v is not None and not (isinstance(v, float) and math.isnan(v)):
                        return float(v)
                except Exception:
                    continue
            return None

        price = g("last_price", "lastPrice")
        prev = g("previous_close", "previousClose")
        if price is None or prev is None:       # fall back to daily history
            try:
                closes = t.history(period="5d")["Close"].dropna()
                if len(closes) >= 1 and price is None:
                    price = float(closes.iloc[-1])
                if len(closes) >= 2 and prev is None:
                    prev = float(closes.iloc[-2])
            except Exception:
                pass
        if price is None:
            return None
        q = {
            "symbol": sym, "price": _r2(price), "prev_close": _r2(prev),
            "open": _r2(g("open")), "day_high": _r2(g("day_high", "dayHigh")),
            "day_low": _r2(g("day_low", "dayLow")),
            "year_high": _r2(g("year_high", "yearHigh")), "year_low": _r2(g("year_low", "yearLow")),
            "volume": int(g("last_volume", "lastVolume") or 0) or None,
            "market_cap": int(g("market_cap", "marketCap") or 0) or None,
            "change": None, "change_pct": None,
            "fetched_at": datetime.now().strftime("%H:%M:%S"),
        }
        if prev:
            q["change"] = _r2(price - prev)
            q["change_pct"] = round((price - prev) / prev * 100, 2)
        return q

    try:
        return cached(("quote", sym), 20, _go)
    except Exception:
        return None


def fetch_live_price(symbol):
    q = live_quote(symbol)
    return q["price"] if q else None


RANGES = {            # label -> (yfinance period, interval)
    "1d": ("1d", "5m"), "1w": ("5d", "30m"), "1m": ("1mo", "1d"),
    "6m": ("6mo", "1d"), "1y": ("1y", "1d"), "5y": ("5y", "1wk"),
}


def history(symbol, rng="1y"):
    period, interval = RANGES.get(rng, RANGES["1y"])
    sym = symbol.upper().strip()

    def _go():
        df = yf.Ticker(yf_symbol(sym)).history(period=period, interval=interval)
        if df is None or df.empty:
            return None
        fmt = "%d %b %H:%M" if interval in ("5m", "30m") else "%d %b %Y"
        labels, values = [], []
        for ts, v in zip(df.index, df["Close"]):
            if v is None or (isinstance(v, float) and math.isnan(v)):
                continue
            labels.append(ts.strftime(fmt))
            values.append(round(float(v), 2))
        return {"labels": labels, "values": values} if values else None

    try:
        return cached(("hist", sym, rng), 120, _go) or {"labels": [], "values": []}
    except Exception:
        return {"labels": [], "values": []}


def batch_quotes(symbols):
    """{SYMBOL: {price, prev_close, change_pct}} for many NSE symbols in one Yahoo call."""
    syms = sorted({s.upper() for s in symbols})
    if not syms:
        return {}

    def _go():
        tickers = [yf_symbol(s) for s in syms]
        raw = yf.download(tickers=tickers, period="5d", group_by="ticker",
                          threads=True, progress=False, auto_adjust=False)
        out = {}
        for s, tk in zip(syms, tickers):
            closes = _close_series(raw, tk)
            if closes is None or len(closes) == 0:
                continue
            last = float(closes.iloc[-1])
            prev = float(closes.iloc[-2]) if len(closes) >= 2 else None
            out[s] = {"price": round(last, 2), "prev_close": _r2(prev),
                      "change_pct": round((last - prev) / prev * 100, 2) if prev else None}
        return out

    try:
        return cached(("batch", tuple(syms)), 20, _go) or {}
    except Exception:
        return {}


def pulse():
    """Indices + every NIFTY 50 stock with price and day change (for the ticker / top movers)."""
    def _go():
        tickers = list(INDICES.values()) + [yf_symbol(s) for s in NIFTY50_SYMBOLS]
        raw = yf.download(tickers=tickers, period="5d", group_by="ticker",
                          threads=True, progress=False, auto_adjust=False)
        items = []

        def add(label, ticker, is_index):
            closes = _close_series(raw, ticker)
            if closes is None or len(closes) == 0:
                return
            last = float(closes.iloc[-1])
            prev = float(closes.iloc[-2]) if len(closes) >= 2 else last
            items.append({"label": label, "price": round(last, 2),
                          "change_pct": round((last - prev) / prev * 100, 2) if prev else 0.0,
                          "is_index": is_index})

        for name, tk in INDICES.items():
            if tk == "^BSESN":
                from research import sensex_quote
                quote = sensex_quote().get("data")
                if quote:
                    items.append({"label":name, "price":quote["value"], "change_pct":quote["change"],
                                  "is_index":True, "as_of":quote["as_of"], "source":quote["source"]})
                    continue
            add(name, tk, True)
        for s in NIFTY50_SYMBOLS:
            add(s, yf_symbol(s), False)
        return {"items": items, "updated_at": datetime.now().strftime("%H:%M:%S")} if items else None

    try:
        return cached("pulse", 25, _go) or {"items": [], "error": "Live data unavailable right now"}
    except Exception as exc:
        return {"items": [], "error": str(exc)}


# --------------------------------------------------------------------------- stock list
# Used when NSE blocks the download (it often rejects non-browser traffic).
BUILTIN_STOCKS = [
    ("RELIANCE", "Reliance Industries"), ("TCS", "Tata Consultancy Services"), ("HDFCBANK", "HDFC Bank"),
    ("ICICIBANK", "ICICI Bank"), ("INFY", "Infosys"), ("BHARTIARTL", "Bharti Airtel"), ("ITC", "ITC"),
    ("LT", "Larsen & Toubro"), ("SBIN", "State Bank of India"), ("AXISBANK", "Axis Bank"),
    ("KOTAKBANK", "Kotak Mahindra Bank"), ("BAJFINANCE", "Bajaj Finance"), ("HINDUNILVR", "Hindustan Unilever"),
    ("SUNPHARMA", "Sun Pharmaceutical Industries"), ("TITAN", "Titan Company"), ("MARUTI", "Maruti Suzuki India"),
    ("M&M", "Mahindra & Mahindra"), ("NTPC", "NTPC"), ("POWERGRID", "Power Grid Corporation of India"),
    ("ONGC", "Oil & Natural Gas Corporation"), ("TMPV", "Tata Motors Passenger Vehicles"),
    ("TMCV", "Tata Motors (Commercial Vehicles)"), ("TATASTEEL", "Tata Steel"), ("JSWSTEEL", "JSW Steel"),
    ("HCLTECH", "HCL Technologies"), ("WIPRO", "Wipro"), ("TECHM", "Tech Mahindra"),
    ("ASIANPAINT", "Asian Paints"), ("NESTLEIND", "Nestle India"), ("ULTRACEMCO", "UltraTech Cement"),
    ("GRASIM", "Grasim Industries"), ("ADANIENT", "Adani Enterprises"), ("ADANIPORTS", "Adani Ports & SEZ"),
    ("COALINDIA", "Coal India"), ("BPCL", "Bharat Petroleum Corporation"), ("EICHERMOT", "Eicher Motors"),
    ("HEROMOTOCO", "Hero MotoCorp"), ("BAJAJ-AUTO", "Bajaj Auto"), ("BAJAJFINSV", "Bajaj Finserv"),
    ("DIVISLAB", "Divi's Laboratories"), ("DRREDDY", "Dr. Reddy's Laboratories"), ("CIPLA", "Cipla"),
    ("APOLLOHOSP", "Apollo Hospitals Enterprise"), ("HDFCLIFE", "HDFC Life Insurance Company"),
    ("SBILIFE", "SBI Life Insurance Company"), ("INDUSINDBK", "IndusInd Bank"), ("BRITANNIA", "Britannia Industries"),
    ("TATACONSUM", "Tata Consumer Products"), ("TRENT", "Trent"), ("HINDALCO", "Hindalco Industries"),
    ("SHRIRAMFIN", "Shriram Finance"), ("JIOFIN", "Jio Financial Services"),
    ("ADANIPOWER", "Adani Power"), ("ADANIGREEN", "Adani Green Energy"), ("VEDL", "Vedanta"), ("DLF", "DLF"),
    ("PIDILITIND", "Pidilite Industries"), ("SIEMENS", "Siemens"), ("HAVELLS", "Havells India"),
    ("DABUR", "Dabur India"), ("GODREJCP", "Godrej Consumer Products"), ("MARICO", "Marico"),
    ("COLPAL", "Colgate-Palmolive (India)"), ("BERGEPAINT", "Berger Paints India"), ("AMBUJACEM", "Ambuja Cements"),
    ("SHREECEM", "Shree Cement"), ("ACC", "ACC"), ("BANKBARODA", "Bank of Baroda"), ("PNB", "Punjab National Bank"),
    ("CANBK", "Canara Bank"), ("UNIONBANK", "Union Bank of India"), ("IDFCFIRSTB", "IDFC First Bank"),
    ("FEDERALBNK", "Federal Bank"), ("BANDHANBNK", "Bandhan Bank"), ("AUBANK", "AU Small Finance Bank"),
    ("YESBANK", "Yes Bank"), ("PAYTM", "One 97 Communications (Paytm)"), ("NYKAA", "FSN E-Commerce Ventures (Nykaa)"),
    ("POLICYBZR", "PB Fintech (Policybazaar)"), ("DMART", "Avenue Supermarts (DMart)"),
    ("IRCTC", "Indian Railway Catering & Tourism Corporation"), ("IRFC", "Indian Railway Finance Corporation"),
    ("RVNL", "Rail Vikas Nigam"), ("HAL", "Hindustan Aeronautics"), ("BEL", "Bharat Electronics"),
    ("BHEL", "Bharat Heavy Electricals"), ("SAIL", "Steel Authority of India"), ("NMDC", "NMDC"),
    ("GAIL", "GAIL (India)"), ("IOC", "Indian Oil Corporation"), ("HINDPETRO", "Hindustan Petroleum Corporation"),
    ("PETRONET", "Petronet LNG"), ("TATAPOWER", "Tata Power Company"), ("TORNTPHARM", "Torrent Pharmaceuticals"),
    ("LUPIN", "Lupin"), ("AUROPHARMA", "Aurobindo Pharma"), ("BIOCON", "Biocon"), ("ZYDUSLIFE", "Zydus Lifesciences"),
    ("MUTHOOTFIN", "Muthoot Finance"), ("CHOLAFIN", "Cholamandalam Investment and Finance Company"),
    ("LICHSGFIN", "LIC Housing Finance"), ("PFC", "Power Finance Corporation"), ("RECLTD", "REC"),
    ("SBICARD", "SBI Cards and Payment Services"), ("ICICIPRULI", "ICICI Prudential Life Insurance Company"),
    ("ICICIGI", "ICICI Lombard General Insurance Company"), ("HDFCAMC", "HDFC Asset Management Company"),
    ("LTIM", "LTIMindtree"), ("PERSISTENT", "Persistent Systems"), ("COFORGE", "Coforge"), ("MPHASIS", "Mphasis"),
    ("NAUKRI", "Info Edge (India)"), ("INDIGO", "InterGlobe Aviation (IndiGo)"), ("TVSMOTOR", "TVS Motor Company"),
    ("ASHOKLEY", "Ashok Leyland"), ("MOTHERSON", "Samvardhana Motherson International"), ("BOSCHLTD", "Bosch"),
    ("MRF", "MRF"), ("BALKRISIND", "Balkrishna Industries"), ("PAGEIND", "Page Industries"), ("VOLTAS", "Voltas"),
    ("JUBLFOOD", "Jubilant FoodWorks"), ("UBL", "United Breweries"), ("ABB", "ABB India"),
    ("CUMMINSIND", "Cummins India"), ("POLYCAB", "Polycab India"), ("DIXON", "Dixon Technologies"),
    ("IDEA", "Vodafone Idea"), ("TATACOMM", "Tata Communications"), ("TATAELXSI", "Tata Elxsi"), ("SRF", "SRF"),
    ("UPL", "UPL"), ("PIIND", "PI Industries"), ("DEEPAKNTR", "Deepak Nitrite"), ("ASTRAL", "Astral"),
    ("JSWENERGY", "JSW Energy"), ("NHPC", "NHPC"), ("SJVN", "SJVN"), ("OIL", "Oil India"),
    ("CONCOR", "Container Corporation of India"),
]

LIST_TTL = 6 * 3600
RETRY_COOLDOWN = 60
_lists = {"nse": {"data": None, "t": 0.0, "src": "none"},
          "amfi": {"data": None, "t": 0.0, "src": "none"}}


def _fetch_nse():
    sess = requests.Session()
    sess.headers.update({**UA, "Accept": "text/csv,application/csv,*/*"})
    sess.get("https://www.nseindia.com", timeout=10)          # picks up cookies NSE expects
    resp = sess.get("https://archives.nseindia.com/content/equity/EQUITY_L.csv", timeout=15)
    resp.raise_for_status()
    reader = csv.DictReader(io.StringIO(resp.text))
    rows = []
    for row in reader:
        row = {(k or "").strip(): (v or "").strip() for k, v in row.items()}
        if row.get("SYMBOL"):
            rows.append({"symbol": row["SYMBOL"], "name": row.get("NAME OF COMPANY", row["SYMBOL"])})
    if len(rows) < 100:
        raise ValueError(f"NSE list looks incomplete ({len(rows)} rows)")
    return rows


def get_nse_equity_list():
    st = _lists["nse"]
    now = time.time()
    ttl = LIST_TTL if st["src"] == "live" else RETRY_COOLDOWN
    if st["data"] is None or now - st["t"] > ttl:
        try:
            st.update(data=_fetch_nse(), t=now, src="live")
            print(f"[nse] Loaded {len(st['data'])} NSE-listed stocks from NSE.")
        except Exception as exc:
            print(f"[nse] Download failed ({type(exc).__name__}: {exc}).")
            if st["src"] != "live":
                st.update(data=[{"symbol": s, "name": n} for s, n in BUILTIN_STOCKS], src="builtin")
                print(f"[nse] Using the built-in list of {len(BUILTIN_STOCKS)} popular stocks instead.")
            st["t"] = now
    return st["data"]


def nse_source():
    return _lists["nse"]["src"]


def nse_name(symbol):
    sym = symbol.upper()
    for s in get_nse_equity_list():
        if s["symbol"] == sym:
            return s["name"]
    return None


def _tokens_match(text, tokens):
    t = text.upper()
    return all(tok in t for tok in tokens)


def search_stocks(q, limit=50):
    stocks = get_nse_equity_list()
    tokens = q.upper().split()
    if not tokens:
        return stocks[:limit]
    # symbol-prefix matches first, then everything else that matches
    first = [s for s in stocks if s["symbol"].upper().startswith(tokens[0]) and _tokens_match(s["symbol"] + " " + s["name"], tokens)]
    rest = [s for s in stocks if s not in first and _tokens_match(s["symbol"] + " " + s["name"], tokens)]
    return (first + rest)[:limit]


# --------------------------------------------------------------------------- mutual funds
def _fetch_amfi():
    resp = requests.get("https://www.amfiindia.com/spages/NAVAll.txt", headers=UA, timeout=(5, 25))
    resp.raise_for_status()
    funds = []
    for line in resp.text.splitlines():
        parts = line.split(";")
        if len(parts) == 6 and parts[0].strip().isdigit():
            funds.append({"scheme_code": parts[0].strip(), "scheme_name": parts[3].strip(),
                          "nav": parts[4].strip(), "date": parts[5].strip()})
    if len(funds) < 1000:
        raise ValueError(f"AMFI file looks incomplete ({len(funds)} schemes)")
    return funds


def _fetch_mfapi_list():
    resp = requests.get("https://api.mfapi.in/mf", headers=UA, timeout=(5, 30))
    resp.raise_for_status()
    rows = [{"scheme_code": str(x["schemeCode"]), "scheme_name": x["schemeName"], "nav": None, "date": None}
            for x in resp.json() if x.get("schemeCode") and x.get("schemeName")]
    if len(rows) < 1000:
        raise ValueError(f"mfapi list looks incomplete ({len(rows)} schemes)")
    return rows


def get_amfi_nav_list():
    st = _lists["amfi"]
    now = time.time()
    ttl = LIST_TTL if st["src"] in ("amfi", "mfapi") else RETRY_COOLDOWN
    if st["data"] is None or now - st["t"] > ttl:
        for src, fetch in (("amfi", _fetch_amfi), ("mfapi", _fetch_mfapi_list)):
            try:
                st.update(data=fetch(), t=now, src=src)
                print(f"[mf] Loaded {len(st['data'])} mutual fund schemes from {src}.")
                break
            except Exception as exc:
                print(f"[mf] {src} download failed ({type(exc).__name__}: {exc}).")
        else:
            if st["data"] is None:
                st["data"] = []
            st["t"] = now
    return st["data"]


def amfi_source():
    return _lists["amfi"]["src"]


def search_funds(q, limit=50):
    funds = get_amfi_nav_list()
    tokens = q.upper().split()
    if not tokens:
        return funds[:limit]
    return [f for f in funds if _tokens_match(f["scheme_name"], tokens)][:limit]


def fund_from_list(code):
    for f in get_amfi_nav_list():
        if f["scheme_code"] == str(code):
            return f
    return None


FUND_RETURN_PERIODS = [("1M", 30), ("6M", 182), ("1Y", 365), ("3Y", 1095), ("5Y", 1825)]
FUND_CHART_RANGES = [("1M", 30), ("6M", 182), ("1Y", 365), ("3Y", 1095), ("5Y", 1825), ("ALL", None)]


def _parse_mfapi(code, payload):
    pts = []
    for d in payload.get("data") or []:
        try:
            pts.append((datetime.strptime(d["date"], "%d-%m-%Y").date(), float(d["nav"])))
        except (KeyError, ValueError, TypeError):
            continue
    pts.sort()
    if not pts:
        return None
    meta = payload.get("meta") or {}
    last_date, last_nav = pts[-1]
    dates = [p[0] for p in pts]

    returns = {}
    for label, days in FUND_RETURN_PERIODS:
        target = last_date - timedelta(days=days)
        idx = bisect_right(dates, target) - 1
        if idx < 0 or pts[idx][1] <= 0:
            returns[label] = None
            continue
        then_date, then_nav = pts[idx]
        span = (last_date - then_date).days or 1
        if days <= 365:
            returns[label] = {"value": round((last_nav / then_nav - 1) * 100, 2), "kind": "absolute"}
        else:
            returns[label] = {"value": round(((last_nav / then_nav) ** (365.0 / span) - 1) * 100, 2),
                              "kind": "annualised"}

    history = {}
    for label, days in FUND_CHART_RANGES:
        sel = pts if days is None else [p for p in pts if p[0] >= last_date - timedelta(days=days)]
        step = max(1, math.ceil(len(sel) / 300))
        sel = sel[::step] + ([sel[-1]] if sel and (len(sel) - 1) % step else [])
        history[label] = {"labels": [p[0].strftime("%d %b %Y") for p in sel],
                          "values": [round(p[1], 4) for p in sel]}
    return {"code": str(code), "name": meta.get("scheme_name"), "fund_house": meta.get("fund_house"),
            "category": meta.get("scheme_category"), "type": meta.get("scheme_type"),
            "nav": last_nav, "date": last_date.strftime("%d %b %Y"),
            "returns": returns, "history": history}


def mf_detail(code):
    """NAV, returns and chart history for one scheme (None if mfapi.in is unreachable)."""
    def _go():
        resp = requests.get(f"https://api.mfapi.in/mf/{code}", headers=UA, timeout=(5, 25))
        resp.raise_for_status()
        return _parse_mfapi(code, resp.json())

    try:
        return cached(("mf", str(code)), 3600, _go)
    except Exception as exc:
        print(f"[mf] detail for {code} failed ({type(exc).__name__}: {exc})")
        return None
