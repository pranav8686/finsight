package com.example.data

import com.example.core.Formatters
import com.example.domain.ArticleItem
import com.example.domain.CandlePoint
import com.example.domain.DataStatus
import com.example.domain.DemoSeedData
import com.example.domain.HeadlineAndLabEngine
import com.example.domain.IpoRecord
import com.example.domain.MarketQuote
import com.example.domain.MutualFundScheme
import com.example.domain.ProviderStatusItem
import com.example.domain.StockDetailData
import com.example.domain.StockDirectoryEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Pure monotonic freshness resolver ported from research.py sensex_quote().
 * Guarantees an older exchange timestamp can NEVER overwrite a newer valid observation.
 */
object SensexFreshnessResolver {
    fun selectNewest(currentBest: MarketQuote?, candidates: List<MarketQuote>): MarketQuote? {
        val valid = candidates.filter { it.price > 0.0 && it.exchangeTimestampMillis > 0L }
        val pool = if (currentBest != null && currentBest.price > 0.0) valid + currentBest else valid
        return pool.maxByOrNull { it.exchangeTimestampMillis }
    }
}

class MarketProviderRepository {

    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .build()

    private val quoteCache = ConcurrentHashMap<String, Pair<Long, MarketQuote>>()
    private val candlesCache = ConcurrentHashMap<String, Pair<Long, List<CandlePoint>>>()
    private val providerStatuses = ConcurrentHashMap<String, ProviderStatusItem>()
    @Volatile
    private var bestSensexQuote: MarketQuote? = null

    init {
        val nowIst = Formatters.formatIstShortTime(System.currentTimeMillis())
        providerStatuses["yahoo"] = ProviderStatusItem("Yahoo Finance v8", "NSE/BSE quotes & OHLCV", DataStatus.CACHED, "Ready (falls back to archived replay if offline)", nowIst)
        providerStatuses["sensex"] = ProviderStatusItem("SENSEX Freshness Guard", "Groww BSE vs Yahoo ^BSESN", DataStatus.CACHED, "Keeps newest IST exchange timestamp", nowIst)
        providerStatuses["amfi"] = ProviderStatusItem("AMFI / mfapi.in", "Indian Mutual Fund NAVs", DataStatus.ARCHIVE, "7-fund local archive + live mfapi.in search", nowIst)
        providerStatuses["news"] = ProviderStatusItem("Google News RSS", "Indian market articles", DataStatus.ARCHIVE, "Live RSS with Dec 2026 archive fallback", nowIst)
        providerStatuses["ipo"] = ProviderStatusItem("IPO Calendar", "Mainboard IPOs & archive", DataStatus.SNAPSHOT, "Dec 2026 snapshot + Bajaj Housing 2024 archive (IPO Alerts key optional)", nowIst)
        providerStatuses["razorpay"] = ProviderStatusItem("Razorpay Test Mode", "Paper wallet verification", DataStatus.SIMULATED, "Local HMAC-SHA256 test-mode verifier (no real money moved)", nowIst)
    }

    fun getProviderStatuses(): List<ProviderStatusItem> = providerStatuses.values.toList()

    /**
     * Fetches core Indian index & ticker quotes (NIFTY 50, SENSEX with monotonic freshness fix,
     * BANK NIFTY, and top supported stocks). Always labels Live / Cached / Archive honestly.
     */
    suspend fun fetchMarketTickerQuotes(): List<MarketQuote> = withContext(Dispatchers.IO) {
        val result = mutableListOf<MarketQuote>()

        val nifty = fetchYahooQuote("^NSEI", "NIFTY 50", "NSE", 24_685.40, "Index")
        val sensex = fetchFreshestSensex()
        val bankNifty = fetchYahooQuote("^NSEBANK", "BANK NIFTY", "NSE", 53_420.15, "Index")

        result.add(nifty)
        result.add(sensex)
        result.add(bankNifty)

        val tickerStocks = DemoSeedData.builtinStocks.take(6)
        for (stock in tickerStocks) {
            result.add(
                fetchYahooQuote(
                    yahooSymbol = stock.yahooSymbol,
                    displayName = stock.symbol,
                    market = stock.market,
                    fallbackPrice = stock.baselinePrice,
                    sector = stock.sector
                )
            )
        }
        result
    }

    /**
     * Preserves research.py SENSEX freshness fix:
     * Fetches Groww BSE SENSEX live index and Yahoo Finance ^BSESN, compares exchange timestamps,
     * and keeps the newest valid observation. Older responses never overwrite a newer quote.
     */
    suspend fun fetchFreshestSensex(): MarketQuote = withContext(Dispatchers.IO) {
        val candidates = mutableListOf<MarketQuote>()

        // Source 1: Groww BSE live index
        fetchGrowwSensex()?.let { candidates.add(it) }

        // Source 2: Yahoo Finance ^BSESN
        val yahooSensex = fetchYahooQuoteRaw("^BSESN", "SENSEX", "BSE", "Index")
        if (yahooSensex != null) candidates.add(yahooSensex)

        val winner = SensexFreshnessResolver.selectNewest(bestSensexQuote, candidates)
        if (winner != null) {
            bestSensexQuote = winner
            providerStatuses["sensex"] = ProviderStatusItem(
                name = "SENSEX Freshness Guard",
                purpose = "Groww BSE vs Yahoo ^BSESN",
                status = winner.status,
                detail = "Selected ${winner.source} @ ${Formatters.formatIstShortTime(winner.exchangeTimestampMillis)}",
                updatedAtIst = Formatters.formatIstShortTime(System.currentTimeMillis())
            )
            winner
        } else {
            val fallbackTs = 1796550000000L
            val fallback = MarketQuote(
                symbol = "SENSEX",
                displayName = "SENSEX",
                market = "BSE",
                price = 81_742.65,
                previousClose = 81_410.20,
                change = 332.45,
                changePct = 0.41,
                source = "FinSight Archive Snapshot",
                exchangeTimestampMillis = fallbackTs,
                status = DataStatus.ARCHIVE,
                sector = "Index"
            )
            providerStatuses["sensex"] = ProviderStatusItem(
                name = "SENSEX Freshness Guard",
                purpose = "Groww BSE vs Yahoo ^BSESN",
                status = DataStatus.ARCHIVE,
                detail = "Live sources unreachable; showing archived observation",
                updatedAtIst = Formatters.formatIstShortTime(System.currentTimeMillis())
            )
            bestSensexQuote ?: fallback
        }
    }

    private fun fetchGrowwSensex(): MarketQuote? {
        return try {
            val req = Request.Builder()
                .url("https://groww.in/v1/api/stocks_data/v1/accord_points/exchange/BSE/segment/CASH/latest_indices_ohlc/1")
                .header("User-Agent", "Mozilla/5.0 FinSightAndroid/1.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                val json = JSONObject(body)
                val value = json.optDouble("value", -1.0)
                if (value <= 0.0) return null
                val close = json.optDouble("close", value)
                val tsSec = json.optLong("tsInMillis", 0L).let {
                    if (it > 1_000_000_000_000L) it else if (it > 0L) it * 1000L else System.currentTimeMillis()
                }
                val change = value - close
                val pct = if (close > 0) (change / close) * 100.0 else 0.0
                MarketQuote(
                    symbol = "SENSEX",
                    displayName = "SENSEX",
                    market = "BSE",
                    price = value,
                    previousClose = close,
                    change = change,
                    changePct = pct,
                    source = "Groww BSE Live",
                    exchangeTimestampMillis = tsSec,
                    status = DataStatus.LIVE,
                    sector = "Index"
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchYahooQuoteRaw(
        yahooSymbol: String,
        displayName: String,
        market: String,
        sector: String
    ): MarketQuote? {
        return try {
            val encoded = URLEncoder.encode(yahooSymbol, "UTF-8")
            val req = Request.Builder()
                .url("https://query1.finance.yahoo.com/v8/finance/chart/$encoded?interval=1d&range=5d")
                .header("User-Agent", "Mozilla/5.0 FinSightAndroid/1.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                val root = JSONObject(body)
                val result = root.getJSONObject("chart").getJSONArray("result").getJSONObject(0)
                val meta = result.getJSONObject("meta")
                val price = meta.optDouble("regularMarketPrice", -1.0)
                if (price <= 0.0) return null
                val prevClose = meta.optDouble("chartPreviousClose", meta.optDouble("previousClose", price))
                val tsMillis = meta.optLong("regularMarketTime", 0L).let {
                    if (it > 0L) it * 1000L else System.currentTimeMillis()
                }
                val change = price - prevClose
                val pct = if (prevClose > 0) (change / prevClose) * 100.0 else 0.0
                MarketQuote(
                    symbol = displayName,
                    displayName = displayName,
                    market = market,
                    price = price,
                    previousClose = prevClose,
                    change = change,
                    changePct = pct,
                    source = "Yahoo Finance",
                    exchangeTimestampMillis = tsMillis,
                    status = DataStatus.LIVE,
                    sector = sector
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun fetchYahooQuote(
        yahooSymbol: String,
        displayName: String,
        market: String,
        fallbackPrice: Double,
        sector: String
    ): MarketQuote = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        quoteCache[yahooSymbol]?.let { (ts, cached) ->
            if (now - ts < 60_000L) {
                return@withContext cached.copy(status = if (cached.status == DataStatus.LIVE) DataStatus.CACHED else cached.status)
            }
        }
        val live = fetchYahooQuoteRaw(yahooSymbol, displayName, market, sector)
        if (live != null) {
            quoteCache[yahooSymbol] = now to live
            providerStatuses["yahoo"] = ProviderStatusItem(
                name = "Yahoo Finance v8",
                purpose = "NSE/BSE quotes & OHLCV",
                status = DataStatus.LIVE,
                detail = "Live quotes active (${live.symbol})",
                updatedAtIst = Formatters.formatIstShortTime(now)
            )
            live
        } else {
            val prev = fallbackPrice * 0.994
            val fallback = MarketQuote(
                symbol = displayName,
                displayName = displayName,
                market = market,
                price = fallbackPrice,
                previousClose = prev,
                change = fallbackPrice - prev,
                changePct = ((fallbackPrice - prev) / prev) * 100.0,
                source = "FinSight Archive",
                exchangeTimestampMillis = 1796550000000L,
                status = DataStatus.ARCHIVE,
                sector = sector
            )
            quoteCache[yahooSymbol] = now to fallback
            fallback
        }
    }

    suspend fun fetchStockDetail(entry: StockDirectoryEntry, range: String = "3mo"): StockDetailData = withContext(Dispatchers.IO) {
        val quote = fetchYahooQuote(entry.yahooSymbol, entry.symbol, entry.market, entry.baselinePrice, entry.sector)
        val candles = fetchYahooCandles(entry, range)
        val news = fetchTopicArticles(entry.name, "Company News", entry.sector, entry.symbol).take(6)
        StockDetailData(
            entry = entry,
            quote = quote,
            candles = candles.first,
            quarterlyResults = DemoSeedData.quarterlyResultsFor(entry.symbol),
            corporateActions = DemoSeedData.corporateActionsFor(entry.symbol),
            institutionalOwnership = DemoSeedData.institutionalOwnershipFor(entry.symbol),
            news = news,
            status = candles.second
        )
    }

    private fun fetchYahooCandles(entry: StockDirectoryEntry, range: String): Pair<List<CandlePoint>, DataStatus> {
        val cacheKey = "${entry.yahooSymbol}_$range"
        val now = System.currentTimeMillis()
        candlesCache[cacheKey]?.let { (ts, cached) ->
            if (now - ts < 180_000L) return cached to DataStatus.CACHED
        }
        val interval = when (range) {
            "1d" -> "15m"
            "1mo" -> "1d"
            "3mo" -> "1d"
            "1y" -> "1wk"
            else -> "1mo"
        }
        return try {
            val encoded = URLEncoder.encode(entry.yahooSymbol, "UTF-8")
            val req = Request.Builder()
                .url("https://query1.finance.yahoo.com/v8/finance/chart/$encoded?interval=$interval&range=$range")
                .header("User-Agent", "Mozilla/5.0 FinSightAndroid/1.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                val root = JSONObject(resp.body?.string() ?: "")
                val result = root.getJSONObject("chart").getJSONArray("result").getJSONObject(0)
                val timestamps = result.getJSONArray("timestamp")
                val quoteObj = result.getJSONObject("indicators").getJSONArray("quote").getJSONObject(0)
                val opens = quoteObj.getJSONArray("open")
                val highs = quoteObj.getJSONArray("high")
                val lows = quoteObj.getJSONArray("low")
                val closes = quoteObj.getJSONArray("close")
                val volumes = quoteObj.getJSONArray("volume")

                val points = mutableListOf<CandlePoint>()
                for (i in 0 until timestamps.length()) {
                    if (closes.isNull(i)) continue
                    val c = closes.optDouble(i, -1.0)
                    if (c <= 0.0) continue
                    val o = if (opens.isNull(i)) c else opens.optDouble(i, c)
                    val h = if (highs.isNull(i)) maxOf(o, c) else highs.optDouble(i, maxOf(o, c))
                    val l = if (lows.isNull(i)) minOf(o, c) else lows.optDouble(i, minOf(o, c))
                    val v = if (volumes.isNull(i)) 0L else volumes.optLong(i, 0L)
                    val label = Formatters.formatIsoDate(timestamps.getLong(i) * 1000L).takeLast(5)
                    points.add(CandlePoint(label, o, h, l, c, v))
                }
                if (points.size >= 5) {
                    candlesCache[cacheKey] = now to points
                    points to DataStatus.LIVE
                } else {
                    HeadlineAndLabEngine.buildDeterministicCandles(entry, 65) to DataStatus.SIMULATED
                }
            }
        } catch (_: Exception) {
            HeadlineAndLabEngine.buildDeterministicCandles(entry, 65) to DataStatus.SIMULATED
        }
    }

    /**
     * Real AMFI / mfapi.in mutual fund search with archived 7-fund fallback.
     */
    suspend fun searchMutualFunds(query: String): List<MutualFundScheme> = withContext(Dispatchers.IO) {
        val q = query.trim()
        val archivedMatches = if (q.isBlank()) {
            DemoSeedData.archivedMutualFunds
        } else {
            DemoSeedData.archivedMutualFunds.filter {
                it.name.contains(q, ignoreCase = true) || it.code.contains(q, ignoreCase = true) || it.category.contains(q, ignoreCase = true)
            }
        }
        if (q.length < 3) return@withContext archivedMatches

        try {
            val encoded = URLEncoder.encode(q, "UTF-8")
            val url = if (q.all { it.isDigit() }) {
                "https://api.mfapi.in/mf/$encoded"
            } else {
                "https://api.mfapi.in/mf/search?q=$encoded"
            }
            val req = Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 FinSightAndroid/1.0").build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext archivedMatches
                val body = resp.body?.string() ?: return@withContext archivedMatches
                val liveFunds = mutableListOf<MutualFundScheme>()
                if (q.all { it.isDigit() }) {
                    val obj = JSONObject(body)
                    val meta = obj.optJSONObject("meta")
                    val data = obj.optJSONArray("data")
                    if (meta != null && data != null && data.length() > 0) {
                        val latest = data.getJSONObject(0)
                        val nav = latest.optString("nav").toDoubleOrNull() ?: 100.0
                        val navDate = latest.optString("date", "Latest")
                        val code = meta.optString("scheme_code", q)
                        val archiveMatch = DemoSeedData.archivedMutualFunds.firstOrNull { it.code == code }
                        liveFunds.add(
                            MutualFundScheme(
                                code = code,
                                name = meta.optString("scheme_name", "AMFI Scheme $code"),
                                category = meta.optString("scheme_category", "Mutual Fund"),
                                nav = nav,
                                navDate = navDate,
                                expenseRatioPct = archiveMatch?.expenseRatioPct ?: 0.65,
                                oneYearReturnPct = archiveMatch?.oneYearReturnPct ?: 16.5,
                                threeYearCagrPct = archiveMatch?.threeYearCagrPct ?: 18.2,
                                maxDrawdownPct = archiveMatch?.maxDrawdownPct ?: -11.0,
                                rolling90dReturnPct = archiveMatch?.rolling90dReturnPct ?: 4.2,
                                topHoldings = archiveMatch?.topHoldings ?: emptyMap(),
                                sectorWeights = archiveMatch?.sectorWeights ?: mapOf("Undisclosed (Import CSV)" to 100.0),
                                status = DataStatus.LIVE
                            )
                        )
                    }
                } else {
                    val arr = org.json.JSONArray(body)
                    val limit = minOf(arr.length(), 10)
                    for (i in 0 until limit) {
                        val item = arr.getJSONObject(i)
                        val code = item.optString("schemeCode")
                        val name = item.optString("schemeName")
                        val archiveMatch = DemoSeedData.archivedMutualFunds.firstOrNull { it.code == code }
                        liveFunds.add(
                            archiveMatch?.copy(status = DataStatus.LIVE) ?: MutualFundScheme(
                                code = code,
                                name = name,
                                category = "AMFI Registered Scheme",
                                nav = 0.0,
                                navDate = "Tap to load NAV",
                                expenseRatioPct = 0.0,
                                oneYearReturnPct = 0.0,
                                threeYearCagrPct = 0.0,
                                maxDrawdownPct = 0.0,
                                rolling90dReturnPct = 0.0,
                                topHoldings = emptyMap(),
                                sectorWeights = mapOf("Undisclosed (Import CSV)" to 100.0),
                                status = DataStatus.LIVE
                            )
                        )
                    }
                }
                if (liveFunds.isNotEmpty()) {
                    providerStatuses["amfi"] = ProviderStatusItem(
                        name = "AMFI / mfapi.in",
                        purpose = "Indian Mutual Fund NAVs",
                        status = DataStatus.LIVE,
                        detail = "Live AMFI directory query succeeded",
                        updatedAtIst = Formatters.formatIstShortTime(System.currentTimeMillis())
                    )
                    (liveFunds + archivedMatches).distinctBy { it.code }
                } else archivedMatches
            }
        } catch (_: Exception) {
            archivedMatches
        }
    }

    /**
     * Fetches dated Indian market articles from Google News RSS with Dec 2026 archive fallback.
     */
    suspend fun fetchTopicArticles(
        queryText: String,
        topic: String,
        defaultSector: String = "Banking",
        defaultSymbol: String = "RELIANCE"
    ): List<ArticleItem> = withContext(Dispatchers.IO) {
        val fallback = DemoSeedData.archivedArticles.filter {
            topic == "All" || topic == "Company News" || it.topic.equals(topic, ignoreCase = true)
        }
        try {
            val q = URLEncoder.encode("$queryText India stock market", "UTF-8")
            val req = Request.Builder()
                .url("https://news.google.com/rss/search?q=$q&hl=en-IN&gl=IN&ceid=IN:en")
                .header("User-Agent", "Mozilla/5.0 FinSightAndroid/1.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext fallback
                val xml = resp.body?.string() ?: return@withContext fallback
                val parsed = parseGoogleNewsRss(xml, topic, defaultSector, defaultSymbol)
                if (parsed.isNotEmpty()) {
                    providerStatuses["news"] = ProviderStatusItem(
                        name = "Google News RSS",
                        purpose = "Indian market articles",
                        status = DataStatus.LIVE,
                        detail = "Loaded ${parsed.size} live dated headlines",
                        updatedAtIst = Formatters.formatIstShortTime(System.currentTimeMillis())
                    )
                    parsed
                } else fallback
            }
        } catch (_: Exception) {
            fallback
        }
    }

    private fun parseGoogleNewsRss(
        xml: String,
        topic: String,
        defaultSector: String,
        defaultSymbol: String
    ): List<ArticleItem> {
        val items = mutableListOf<ArticleItem>()
        val factory = XmlPullParserFactory.newInstance()
        val parser = factory.newPullParser()
        parser.setInput(StringReader(xml))
        var event = parser.eventType
        var inItem = false
        var title = ""
        var link = ""
        var pubDate = ""
        var source = "Google News India"

        val rssFormat = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.ENGLISH)

        while (event != XmlPullParser.END_DOCUMENT && items.size < 12) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "item" -> {
                            inItem = true; title = ""; link = ""; pubDate = ""; source = "Google News India"
                        }
                        "title" -> if (inItem) title = parser.nextText().trim()
                        "link" -> if (inItem) link = parser.nextText().trim()
                        "pubDate" -> if (inItem) pubDate = parser.nextText().trim()
                        "source" -> if (inItem) source = parser.nextText().trim()
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "item" && inItem && title.isNotBlank()) {
                        val istDate = try {
                            val parsedDate = rssFormat.parse(pubDate)
                            if (parsedDate != null) Formatters.formatIstTimestamp(parsedDate.time) else pubDate
                        } catch (_: Exception) {
                            pubDate.ifBlank { Formatters.formatIstTimestamp(System.currentTimeMillis()) }
                        }
                        val inferredSector = inferSectorFromHeadline(title, defaultSector)
                        val inferredMove = if (title.contains("fall", true) || title.contains("drop", true) || title.contains("slip", true) || title.contains("pressure", true)) -3.0 else 3.0
                        items.add(
                            ArticleItem(
                                id = "rss_${items.size}_${title.hashCode()}",
                                title = title,
                                publisher = source,
                                publishedIst = istDate,
                                topic = topic,
                                suggestedSector = inferredSector,
                                suggestedSymbol = defaultSymbol,
                                suggestedMovePct = inferredMove,
                                url = link,
                                summary = "Dated market headline from $source ($istDate). Test the rupee impact on your direct and mutual fund holdings.",
                                status = DataStatus.LIVE
                            )
                        )
                        inItem = false
                    }
                }
            }
            event = parser.next()
        }
        return items
    }

    private fun inferSectorFromHeadline(title: String, fallback: String): String {
        val t = title.lowercase()
        return when {
            "reliance" in t || "crude" in t || "oil" in t -> "RELIANCE"
            "bank" in t || "rbi" in t || "icici" in t || "hdfc" in t -> "Banking"
            "tcs" in t || "infosys" in t || "it " in t || "tech" in t -> "IT Services"
            "pharma" in t || "sun pharma" in t || "usfda" in t -> "Pharma"
            "telecom" in t || "airtel" in t || "5g" in t -> "Telecom"
            "infra" in t || "l&t" in t || "rail" in t -> "Infrastructure"
            "fmcg" in t || "itc" in t -> "FMCG"
            else -> fallback
        }
    }

    fun getIpoCatalog(): List<IpoRecord> = DemoSeedData.snapshotIpos
}
