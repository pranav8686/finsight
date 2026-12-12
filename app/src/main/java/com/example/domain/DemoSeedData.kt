package com.example.domain

import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * Deterministic datasets faithfully ported from studio.py, demo_equities.py,
 * sip_demo.py, scenarios.py, research.py, xray.py, and community.py.
 */
object DemoSeedData {

    const val DEMO_ACCOUNT_LABEL = "demo@gmail.com (Isolated Demo)"
    const val DEMO_EQUITY_TARGET_PCT = 40.0
    const val DEMO_MF_TARGET_PCT = 60.0

    /**
     * Exact 1-click Judge Demo example required by specification:
     * - 20 Reliance shares @ ₹1,000 = ₹20,000 direct exposure
     * - 100 units of Illustrative Fund @ ₹100 NAV = ₹10,000 fund value
     * - Explicitly illustrative 50% Reliance weight = ₹5,000 indirect exposure
     * - Known exposure = ₹25,000
     * - 5% fall = ₹1,250 estimated loss; 3% fall = ₹750 estimated loss
     */
    val judgeDemoHoldings: List<HoldingRecord> = listOf(
        HoldingRecord(
            id = "judge_reliance",
            market = "NSE",
            symbol = "RELIANCE",
            name = "Reliance Industries Ltd",
            sector = "Energy & Telecom",
            quantity = 20.0,
            averagePrice = 1000.0,
            markPrice = 1000.0,
            asOf = "2026-12-06",
            targetWeight = 66.7
        ),
        HoldingRecord(
            id = "judge_fund",
            market = "MF",
            symbol = "ILLUS_FUND",
            name = "Illustrative Balanced Equity Fund (Direct)",
            sector = "Mutual Fund",
            quantity = 100.0,
            averagePrice = 100.0,
            markPrice = 100.0,
            asOf = "2026-12-06",
            targetWeight = 33.3
        )
    )

    val judgeDemoDisclosures: List<FundDisclosureRecord> = listOf(
        FundDisclosureRecord(
            id = "judge_disc_rel",
            fundName = "Illustrative Balanced Equity Fund (Direct)",
            symbol = "RELIANCE",
            weightPct = 50.0,
            disclosureDate = "2026-11-30 (Illustrative)",
            isIllustrative = true
        )
    )

    val judgeDemoArticle = ArticleItem(
        id = "judge_article_rel",
        title = "Crude volatility & telecom tariff review put Reliance Industries in focus",
        publisher = "FinSight Judge Example (Dated Market Brief)",
        publishedIst = "06 Dec 2026, 09:30 AM IST",
        topic = "Markets",
        suggestedSector = "RELIANCE",
        suggestedSymbol = "RELIANCE",
        suggestedMovePct = -5.0,
        url = "https://www.nseindia.com",
        summary = "Illustrative judge verification case: 20 direct RELIANCE shares (₹20,000) plus 100 units of an illustrative fund (₹10,000) with an explicit 50% RELIANCE weight (₹5,000 indirect exposure).",
        status = DataStatus.SIMULATED
    )

    /**
     * Exact Studio Paper Trading Asset Universe (ported from studio.py).
     * Baseline prices stored in integer paise.
     */
    data class StudioAsset(
        val symbol: String,
        val name: String,
        val market: String,
        val sector: String,
        val baselinePaise: Long
    )

    val studioAssets: List<StudioAsset> = listOf(
        StudioAsset("RELIANCE", "Reliance Industries", "NSE", "Energy & Telecom", 131_000L),
        StudioAsset("TCS", "Tata Consultancy Services", "BSE", "IT Services", 412_500L),
        StudioAsset("HDFCBANK", "HDFC Bank", "NSE", "Banking", 174_200L),
        StudioAsset("ICICIBANK", "ICICI Bank", "NSE", "Banking", 129_600L),
        StudioAsset("INFY", "Infosys", "NSE", "IT Services", 188_400L),
        StudioAsset("SUNPHARMA", "Sun Pharmaceutical", "BSE", "Pharma", 181_500L),
        StudioAsset("LT", "Larsen & Toubro", "NSE", "Infrastructure", 369_000L),
        StudioAsset("ITC", "ITC Limited", "BSE", "FMCG", 47_800L),
        StudioAsset("BHARTIARTL", "Bharti Airtel", "NSE", "Telecom", 162_400L),
        StudioAsset("SBIN", "State Bank of India", "NSE", "Banking", 84_600L),
        StudioAsset("BAJFINANCE", "Bajaj Finance", "NSE", "NBFC", 708_000L),
        StudioAsset("TATAMOTORS", "Tata Motors", "NSE", "Auto", 88_200L),
        StudioAsset("NIFTYBEES", "Nippon India Nifty 50 BeES", "NSE", "Index ETF", 27_400L),
        StudioAsset("HDFCFLEXI", "HDFC Flexi Cap Direct Growth", "MF", "Flexi Cap MF", 198_400L),
        StudioAsset("HDFCMID", "HDFC Mid-Cap Opportunities Direct", "MF", "Mid Cap MF", 19_650L),
        StudioAsset("GOLDBEES", "Nippon India Gold BeES", "NSE", "Commodity ETF", 6_520L)
    )

    /**
     * Exact deterministic price formula from studio.py:
     * movement = 0.0015 * day + 0.033 * sin(day / 2.7 + index) + 0.019 * sin(day * 0.81)
     */
    fun studioPricePaise(symbol: String, day: Int): Long {
        val index = studioAssets.indexOfFirst { it.symbol.equals(symbol, ignoreCase = true) }
        val asset = studioAssets.getOrNull(index) ?: return 100_000L
        val movement = 0.0015 * day + 0.033 * sin(day / 2.7 + index) + 0.019 * sin(day * 0.81)
        return (asset.baselinePaise * (1.0 + movement)).roundToLong().coerceAtLeast(100L)
    }

    val builtinStocks: List<StockDirectoryEntry> = listOf(
        StockDirectoryEntry("RELIANCE", "NSE", "Reliance Industries Ltd", "Energy & Telecom", 1310.0, "RELIANCE.NS"),
        StockDirectoryEntry("TCS", "BSE", "Tata Consultancy Services Ltd", "IT Services", 4125.0, "TCS.BO"),
        StockDirectoryEntry("HDFCBANK", "NSE", "HDFC Bank Ltd", "Banking", 1742.0, "HDFCBANK.NS"),
        StockDirectoryEntry("ICICIBANK", "NSE", "ICICI Bank Ltd", "Banking", 1296.0, "ICICIBANK.NS"),
        StockDirectoryEntry("INFY", "NSE", "Infosys Ltd", "IT Services", 1884.0, "INFY.NS"),
        StockDirectoryEntry("SUNPHARMA", "BSE", "Sun Pharmaceutical Industries", "Pharma", 1815.0, "SUNPHARMA.BO"),
        StockDirectoryEntry("LT", "NSE", "Larsen & Toubro Ltd", "Infrastructure", 3690.0, "LT.NS"),
        StockDirectoryEntry("ITC", "BSE", "ITC Limited", "FMCG", 478.0, "ITC.BO"),
        StockDirectoryEntry("BHARTIARTL", "NSE", "Bharti Airtel Ltd", "Telecom", 1624.0, "BHARTIARTL.NS"),
        StockDirectoryEntry("SBIN", "NSE", "State Bank of India", "Banking", 846.0, "SBIN.NS"),
        StockDirectoryEntry("BAJFINANCE", "NSE", "Bajaj Finance Ltd", "NBFC", 7080.0, "BAJFINANCE.NS"),
        StockDirectoryEntry("TATAMOTORS", "NSE", "Tata Motors Ltd", "Auto", 882.0, "TATAMOTORS.NS"),
        StockDirectoryEntry("MARUTI", "NSE", "Maruti Suzuki India Ltd", "Auto", 11890.0, "MARUTI.NS"),
        StockDirectoryEntry("HINDUNILVR", "NSE", "Hindustan Unilever Ltd", "FMCG", 2465.0, "HINDUNILVR.NS"),
        StockDirectoryEntry("KOTAKBANK", "NSE", "Kotak Mahindra Bank Ltd", "Banking", 1795.0, "KOTAKBANK.NS"),
        StockDirectoryEntry("AXISBANK", "NSE", "Axis Bank Ltd", "Banking", 1168.0, "AXISBANK.NS"),
        StockDirectoryEntry("WIPRO", "NSE", "Wipro Ltd", "IT Services", 296.0, "WIPRO.NS"),
        StockDirectoryEntry("NTPC", "NSE", "NTPC Ltd", "Power", 374.0, "NTPC.NS")
    )

    /**
     * Exact 5-year demo equity seed from demo_equities.py:
     * 7 stocks × 6 annual purchase dates (Dec 2021 – Dec 2026) = 42 lots.
     */
    private val equityAnnualDates = listOf(
        "2021-12-10", "2022-12-10", "2023-12-10", "2024-12-10", "2025-12-10", "2026-12-01"
    )

    private data class DemoEquitySpec(
        val symbol: String,
        val market: String,
        val name: String,
        val sector: String,
        val qtyPerLot: Double,
        val lotPrices: List<Double>,
        val markPrice: Double,
        val targetWeight: Double
    )

    private val demoEquitySpecs = listOf(
        DemoEquitySpec("RELIANCE", "NSE", "Reliance Industries Ltd", "Energy & Telecom", 42.0, listOf(1180.0, 1265.0, 1230.0, 1295.0, 1340.0, 1310.0), 1310.0, 8.0),
        DemoEquitySpec("TCS", "BSE", "Tata Consultancy Services Ltd", "IT Services", 16.0, listOf(3580.0, 3290.0, 3660.0, 4180.0, 4050.0, 4125.0), 4125.0, 6.0),
        DemoEquitySpec("ICICIBANK", "NSE", "ICICI Bank Ltd", "Banking", 38.0, listOf(755.0, 910.0, 1015.0, 1310.0, 1260.0, 1296.0), 1296.0, 7.0),
        DemoEquitySpec("SUNPHARMA", "BSE", "Sun Pharmaceutical Industries", "Pharma", 21.0, listOf(790.0, 1005.0, 1245.0, 1785.0, 1740.0, 1815.0), 1815.0, 5.0),
        DemoEquitySpec("LT", "NSE", "Larsen & Toubro Ltd", "Infrastructure", 10.0, listOf(1860.0, 2110.0, 3380.0, 3760.0, 3590.0, 3690.0), 3690.0, 5.0),
        DemoEquitySpec("ITC", "BSE", "ITC Limited", "FMCG", 70.0, listOf(228.0, 338.0, 452.0, 474.0, 466.0, 478.0), 478.0, 4.5),
        DemoEquitySpec("BHARTIARTL", "NSE", "Bharti Airtel Ltd", "Telecom", 18.0, listOf(695.0, 825.0, 1020.0, 1595.0, 1580.0, 1624.0), 1624.0, 4.5)
    )

    val demoEquityLots: List<EquityLot> by lazy {
        demoEquitySpecs.flatMap { spec ->
            equityAnnualDates.mapIndexed { idx, date ->
                EquityLot(date, spec.symbol, spec.market, spec.qtyPerLot, spec.lotPrices[idx])
            }
        }
    }

    /**
     * Exact 5 HDFC Direct Growth SIPs from sip_demo.py:
     * 60 monthly installments (Jan 2022 – Dec 2026) = 300 installments.
     */
    data class DemoSipSpec(
        val amfiCode: String,
        val name: String,
        val monthlyRupees: Double,
        val startNav: Double,
        val endNav: Double,
        val targetWeight: Double,
        val category: String
    )

    val demoSipSpecs = listOf(
        DemoSipSpec("118955", "HDFC Flexi Cap Fund - Direct Plan - Growth", 5000.0, 105.0, 198.40, 18.0, "Flexi Cap"),
        DemoSipSpec("118989", "HDFC Mid-Cap Opportunities Fund - Direct - Growth", 4000.0, 98.0, 196.50, 15.0, "Mid Cap"),
        DemoSipSpec("130503", "HDFC Small Cap Fund - Direct Plan - Growth", 3000.0, 74.0, 146.20, 11.0, "Small Cap"),
        DemoSipSpec("118968", "HDFC Balanced Advantage Fund - Direct - Growth", 2500.0, 305.0, 524.80, 10.0, "Hybrid"),
        DemoSipSpec("119016", "HDFC Short Term Debt Fund - Direct - Growth", 1500.0, 26.2, 32.95, 6.0, "Debt")
    )

    val demoSipInstallments: List<SipInstallment> by lazy {
        val list = mutableListOf<SipInstallment>()
        for (year in 2022..2026) {
            for (month in 1..12) {
                val monthIdx = (year - 2022) * 12 + (month - 1) // 0..59
                val progress = monthIdx / 59.0
                val date = String.format("%04d-%02d-05", year, month)
                for ((sIdx, spec) in demoSipSpecs.withIndex()) {
                    val wave = 1.0 + 0.045 * sin(monthIdx * 0.45 + sIdx)
                    val nav = (spec.startNav + (spec.endNav - spec.startNav) * progress) * wave
                    val units = spec.monthlyRupees / nav
                    list.add(
                        SipInstallment(
                            date = date,
                            fundCode = spec.amfiCode,
                            fundName = spec.name,
                            amountRupees = spec.monthlyRupees,
                            nav = nav,
                            units = units
                        )
                    )
                }
            }
        }
        list
    }

    val demoPortfolioHoldings: List<HoldingRecord> by lazy {
        val equityHoldings = demoEquitySpecs.map { spec ->
            val totalQty = spec.qtyPerLot * spec.lotPrices.size
            val avgPrice = spec.lotPrices.average()
            HoldingRecord(
                id = "demo_eq_${spec.symbol.lowercase()}",
                market = spec.market,
                symbol = spec.symbol,
                name = spec.name,
                sector = spec.sector,
                quantity = totalQty,
                averagePrice = avgPrice,
                markPrice = spec.markPrice,
                asOf = "2026-12-06",
                targetWeight = spec.targetWeight
            )
        }
        val mfHoldings = demoSipSpecs.map { spec ->
            val installments = demoSipInstallments.filter { it.fundCode == spec.amfiCode }
            val totalUnits = installments.sumOf { it.units }
            val totalInvested = installments.sumOf { it.amountRupees }
            val avgNav = if (totalUnits > 0) totalInvested / totalUnits else spec.endNav
            HoldingRecord(
                id = "demo_mf_${spec.amfiCode}",
                market = "MF",
                symbol = spec.amfiCode,
                name = spec.name,
                sector = "Mutual Fund (${spec.category})",
                quantity = totalUnits,
                averagePrice = avgNav,
                markPrice = spec.endNav,
                asOf = "2026-12-06",
                targetWeight = spec.targetWeight
            )
        }
        equityHoldings + mfHoldings
    }

    /**
     * Disclosed mutual fund holdings ported from lab.py & xray.py
     * (including HDFC Flexi Cap 1.46% RELIANCE weight).
     */
    val defaultFundDisclosures: List<FundDisclosureRecord> = listOf(
        FundDisclosureRecord("disc_hdfc_flexi_rel", "HDFC Flexi Cap Fund - Direct Plan - Growth", "RELIANCE", 1.46, "2026-11-30"),
        FundDisclosureRecord("disc_hdfc_flexi_icici", "HDFC Flexi Cap Fund - Direct Plan - Growth", "ICICIBANK", 8.95, "2026-11-30"),
        FundDisclosureRecord("disc_hdfc_flexi_hdfc", "HDFC Flexi Cap Fund - Direct Plan - Growth", "HDFCBANK", 8.40, "2026-11-30"),
        FundDisclosureRecord("disc_hdfc_flexi_infy", "HDFC Flexi Cap Fund - Direct Plan - Growth", "INFY", 4.70, "2026-11-30"),
        FundDisclosureRecord("disc_hdfc_flexi_bharti", "HDFC Flexi Cap Fund - Direct Plan - Growth", "BHARTIARTL", 4.10, "2026-11-30"),
        FundDisclosureRecord("disc_hdfc_bal_rel", "HDFC Balanced Advantage Fund - Direct - Growth", "RELIANCE", 2.85, "2026-11-30"),
        FundDisclosureRecord("disc_hdfc_bal_sbin", "HDFC Balanced Advantage Fund - Direct - Growth", "SBIN", 5.40, "2026-11-30"),
        FundDisclosureRecord("disc_hdfc_bal_lt", "HDFC Balanced Advantage Fund - Direct - Growth", "LT", 3.60, "2026-11-30"),
        FundDisclosureRecord("disc_hdfc_mid_sun", "HDFC Mid-Cap Opportunities Fund - Direct - Growth", "SUNPHARMA", 1.90, "2026-11-30")
    )

    val archivedMutualFunds: List<MutualFundScheme> = listOf(
        MutualFundScheme(
            code = "118955",
            name = "HDFC Flexi Cap Fund - Direct Plan - Growth",
            category = "Flexi Cap",
            nav = 198.40,
            navDate = "04 Dec 2026",
            expenseRatioPct = 0.74,
            oneYearReturnPct = 21.4,
            threeYearCagrPct = 22.8,
            maxDrawdownPct = -11.4,
            rolling90dReturnPct = 5.8,
            topHoldings = mapOf("ICICIBANK" to 8.95, "HDFCBANK" to 8.40, "INFY" to 4.70, "BHARTIARTL" to 4.10, "SBIN" to 3.90, "RELIANCE" to 1.46),
            sectorWeights = mapOf("Banking" to 31.4, "IT Services" to 12.2, "Auto" to 9.8, "Pharma" to 8.5, "Energy & Telecom" to 7.9, "Other / Undisclosed" to 30.2),
            status = DataStatus.ARCHIVE
        ),
        MutualFundScheme(
            code = "118989",
            name = "HDFC Mid-Cap Opportunities Fund - Direct - Growth",
            category = "Mid Cap",
            nav = 196.50,
            navDate = "04 Dec 2026",
            expenseRatioPct = 0.76,
            oneYearReturnPct = 24.1,
            threeYearCagrPct = 25.3,
            maxDrawdownPct = -14.2,
            rolling90dReturnPct = 6.4,
            topHoldings = mapOf("MAXHEALTH" to 4.2, "INDHOTEL" to 3.9, "COFORGE" to 3.5, "FEDERALBNK" to 3.2, "SUNPHARMA" to 1.90, "ICICIBANK" to 2.1),
            sectorWeights = mapOf("Industrials" to 19.6, "Banking" to 16.4, "Healthcare" to 14.1, "IT Services" to 10.5, "Other / Undisclosed" to 39.4),
            status = DataStatus.ARCHIVE
        ),
        MutualFundScheme(
            code = "130503",
            name = "HDFC Small Cap Fund - Direct Plan - Growth",
            category = "Small Cap",
            nav = 146.20,
            navDate = "04 Dec 2026",
            expenseRatioPct = 0.71,
            oneYearReturnPct = 19.8,
            threeYearCagrPct = 24.6,
            maxDrawdownPct = -17.6,
            rolling90dReturnPct = 4.9,
            topHoldings = mapOf("FIRSTSOURCE" to 3.8, "SONATSOFTW" to 3.1, "ASTERDM" to 2.9, "BANKBARODA" to 2.6, "LT" to 1.4),
            sectorWeights = mapOf("Services" to 21.0, "Capital Goods" to 17.5, "Healthcare" to 13.2, "IT Services" to 11.4, "Other / Undisclosed" to 36.9),
            status = DataStatus.ARCHIVE
        ),
        MutualFundScheme(
            code = "118968",
            name = "HDFC Balanced Advantage Fund - Direct - Growth",
            category = "Hybrid",
            nav = 524.80,
            navDate = "04 Dec 2026",
            expenseRatioPct = 0.78,
            oneYearReturnPct = 18.2,
            threeYearCagrPct = 20.9,
            maxDrawdownPct = -8.7,
            rolling90dReturnPct = 4.3,
            topHoldings = mapOf("SBIN" to 5.40, "HDFCBANK" to 5.10, "ICICIBANK" to 4.80, "LT" to 3.60, "RELIANCE" to 2.85, "ITC" to 2.40),
            sectorWeights = mapOf("Banking" to 22.8, "Debt & Cash" to 31.0, "Energy & Telecom" to 9.6, "Infrastructure" to 8.4, "Other / Undisclosed" to 28.2),
            status = DataStatus.ARCHIVE
        ),
        MutualFundScheme(
            code = "119016",
            name = "HDFC Short Term Debt Fund - Direct - Growth",
            category = "Short Duration Debt",
            nav = 32.95,
            navDate = "04 Dec 2026",
            expenseRatioPct = 0.36,
            oneYearReturnPct = 7.8,
            threeYearCagrPct = 7.4,
            maxDrawdownPct = -1.2,
            rolling90dReturnPct = 1.9,
            topHoldings = mapOf("GOI_2029_GSEC" to 18.5, "NABARD_AAA" to 7.4, "SIDBI_AAA" to 6.8),
            sectorWeights = mapOf("Sovereign G-Sec" to 29.0, "AAA Corporate Bonds" to 64.0, "Cash & TREPS" to 7.0),
            status = DataStatus.ARCHIVE
        ),
        MutualFundScheme(
            code = "120716",
            name = "UTI Nifty 50 Index Fund - Direct Plan - Growth",
            category = "Index Fund (Benchmark)",
            nav = 171.60,
            navDate = "04 Dec 2026",
            expenseRatioPct = 0.18,
            oneYearReturnPct = 15.9,
            threeYearCagrPct = 14.8,
            maxDrawdownPct = -12.1,
            rolling90dReturnPct = 3.7,
            topHoldings = mapOf("HDFCBANK" to 11.4, "RELIANCE" to 8.9, "ICICIBANK" to 8.2, "INFY" to 6.1, "TCS" to 4.0, "ITC" to 4.1, "BHARTIARTL" to 3.9, "LT" to 3.8),
            sectorWeights = mapOf("Banking" to 33.8, "IT Services" to 13.7, "Energy & Telecom" to 13.4, "FMCG" to 8.4, "Auto" to 7.6, "Other" to 23.1),
            status = DataStatus.ARCHIVE
        ),
        MutualFundScheme(
            code = "122639",
            name = "Parag Parikh Flexi Cap Fund - Direct - Growth",
            category = "Flexi Cap",
            nav = 86.45,
            navDate = "04 Dec 2026",
            expenseRatioPct = 0.62,
            oneYearReturnPct = 22.6,
            threeYearCagrPct = 21.9,
            maxDrawdownPct = -9.8,
            rolling90dReturnPct = 5.2,
            topHoldings = mapOf("HDFCBANK" to 8.1, "BAJFINANCE" to 6.8, "ITC" to 5.4, "ICICIBANK" to 5.2, "INFY" to 3.9, "RELIANCE" to 1.2),
            sectorWeights = mapOf("Banking" to 28.0, "Global Tech" to 15.4, "FMCG" to 9.2, "IT Services" to 8.6, "Other / Undisclosed" to 38.8),
            status = DataStatus.ARCHIVE
        )
    )

    val archivedArticles: List<ArticleItem> = listOf(
        judgeDemoArticle,
        ArticleItem(
            id = "art_rbi_banks",
            title = "RBI liquidity stance keeps private banks & NIFTY Bank credit margins resilient",
            publisher = "Economic Times (Archive)",
            publishedIst = "04 Dec 2026, 04:15 PM IST",
            topic = "Markets",
            suggestedSector = "Banking",
            suggestedSymbol = "ICICIBANK",
            suggestedMovePct = 3.0,
            url = "https://economictimes.indiatimes.com/markets",
            summary = "Credit growth in retail and SME books stays above 14% YoY while deposit repricing moderates across ICICI Bank and HDFC Bank.",
            status = DataStatus.ARCHIVE
        ),
        ArticleItem(
            id = "art_it_us_spend",
            title = "US BFSI tech budgets show cautious Q4 deal ramp-up for Indian IT exporters",
            publisher = "Mint (Archive)",
            publishedIst = "04 Dec 2026, 02:10 PM IST",
            topic = "Earnings",
            suggestedSector = "IT Services",
            suggestedSymbol = "TCS",
            suggestedMovePct = -4.0,
            url = "https://www.livemint.com/market",
            summary = "Tier-1 IT players highlight steady cloud-modernization pipelines though discretionary consulting spend remains selective.",
            status = DataStatus.ARCHIVE
        ),
        ArticleItem(
            id = "art_pharma_usfda",
            title = "USFDA specialty drug approvals lift Sun Pharma & Indian healthcare index",
            publisher = "Business Standard (Archive)",
            publishedIst = "04 Dec 2026, 11:45 AM IST",
            topic = "Markets",
            suggestedSector = "Pharma",
            suggestedSymbol = "SUNPHARMA",
            suggestedMovePct = 4.0,
            url = "https://www.business-standard.com/markets",
            summary = "Higher specialty dermatology revenues improve EBITDA margins for Sun Pharmaceutical in North America.",
            status = DataStatus.ARCHIVE
        ),
        ArticleItem(
            id = "art_sip_inflows",
            title = "AMFI data: Monthly Indian equity SIP inflows cross ₹25,000 crore milestone",
            publisher = "Moneycontrol (Archive)",
            publishedIst = "04 Dec 2026, 10:20 AM IST",
            topic = "Mutual funds",
            suggestedSector = "Mutual Fund",
            suggestedSymbol = "118955",
            suggestedMovePct = 2.5,
            url = "https://www.amfiindia.com",
            summary = "Sustained domestic retail SIP allocations continue to cushion large-cap and flexi-cap schemes against FII outflows.",
            status = DataStatus.ARCHIVE
        ),
        ArticleItem(
            id = "art_rumor_telecom",
            title = "Rumor Radar: Market chatter on 5G enterprise tariff revision lifts Bharti Airtel",
            publisher = "FinSight Rumor Radar (Archive)",
            publishedIst = "04 Dec 2026, 09:50 AM IST",
            topic = "Rumor Radar",
            suggestedSector = "Telecom",
            suggestedSymbol = "BHARTIARTL",
            suggestedMovePct = -3.0,
            url = "https://www.nseindia.com",
            summary = "Unconfirmed industry commentary around enterprise ARPU timelines — stress-test your telecom exposure before reacting.",
            status = DataStatus.ARCHIVE
        ),
        ArticleItem(
            id = "art_infra_capex",
            title = "Centre fast-tracks rail & grid capex tenders; L&T order book hits record visibility",
            publisher = "Financial Express (Archive)",
            publishedIst = "03 Dec 2026, 06:30 PM IST",
            topic = "Economy",
            suggestedSector = "Infrastructure",
            suggestedSymbol = "LT",
            suggestedMovePct = 3.5,
            url = "https://www.financialexpress.com/market/",
            summary = "Domestic EPC execution accelerates across green energy corridors and metro packages.",
            status = DataStatus.ARCHIVE
        ),
        ArticleItem(
            id = "art_ipo_pipeline",
            title = "Mainboard IPO pipeline sees strong QIB anchor demand across fintech & renewables",
            publisher = "LiveMint IPO Desk (Archive)",
            publishedIst = "03 Dec 2026, 03:00 PM IST",
            topic = "IPOs",
            suggestedSector = "Banking",
            suggestedSymbol = "HDFCBANK",
            suggestedMovePct = 2.0,
            url = "https://www.sebi.gov.in",
            summary = "Retail allotment odds remain tight on oversubscribed issues; verify RHP valuations rather than relying on unofficial GMP.",
            status = DataStatus.ARCHIVE
        )
    )

    val snapshotIpos: List<IpoRecord> = listOf(
        IpoRecord(
            id = "ipo_vishal_mega",
            name = "Vishal Mega Mart Ltd",
            symbol = "VMM",
            category = "open",
            priceBand = "₹74 – ₹78",
            upperBandRupees = 78.0,
            lotSize = 190,
            openDate = "2026-12-05",
            closeDate = "2026-12-09",
            listingDate = "2026-12-14",
            issueSizeCr = "₹8,000 Cr",
            gmpEstimateRupees = 16.0,
            sourceUrl = "https://www.nseindia.com/market-data/all-upcoming-issues-ipo",
            status = DataStatus.SNAPSHOT
        ),
        IpoRecord(
            id = "ipo_mobikwik",
            name = "One MobiKwik Systems Ltd",
            symbol = "MOBIKWIK",
            category = "open",
            priceBand = "₹265 – ₹279",
            upperBandRupees = 279.0,
            lotSize = 53,
            openDate = "2026-12-05",
            closeDate = "2026-12-09",
            listingDate = "2026-12-14",
            issueSizeCr = "₹572 Cr",
            gmpEstimateRupees = 95.0,
            sourceUrl = "https://www.nseindia.com/market-data/all-upcoming-issues-ipo",
            status = DataStatus.SNAPSHOT
        ),
        IpoRecord(
            id = "ipo_inventurus",
            name = "Inventurus Knowledge Solutions",
            symbol = "IKS",
            category = "upcoming",
            priceBand = "₹1,265 – ₹1,329",
            upperBandRupees = 1329.0,
            lotSize = 11,
            openDate = "2026-12-12",
            closeDate = "2026-12-16",
            listingDate = "2026-12-19",
            issueSizeCr = "₹2,498 Cr",
            gmpEstimateRupees = 210.0,
            sourceUrl = "https://www.nseindia.com/market-data/all-upcoming-issues-ipo",
            status = DataStatus.SNAPSHOT
        ),
        IpoRecord(
            id = "ipo_sai_life",
            name = "Sai Life Sciences Ltd",
            symbol = "SAILIFE",
            category = "closed",
            priceBand = "₹522 – ₹549",
            upperBandRupees = 549.0,
            lotSize = 27,
            openDate = "2026-12-01",
            closeDate = "2026-12-03",
            listingDate = "2026-12-08",
            issueSizeCr = "₹3,043 Cr",
            gmpEstimateRupees = 42.0,
            sourceUrl = "https://www.nseindia.com/market-data/all-upcoming-issues-ipo",
            status = DataStatus.SNAPSHOT
        ),
        IpoRecord(
            id = "ipo_ntpc_green",
            name = "NTPC Green Energy Ltd",
            symbol = "NTPCGREEN",
            category = "listed",
            priceBand = "₹102 – ₹108",
            upperBandRupees = 108.0,
            lotSize = 138,
            openDate = "2026-11-19",
            closeDate = "2026-11-22",
            listingDate = "2026-11-27",
            issueSizeCr = "₹10,000 Cr",
            gmpEstimateRupees = 14.0,
            sourceUrl = "https://www.nseindia.com/market-data/all-upcoming-issues-ipo",
            status = DataStatus.SNAPSHOT
        ),
        IpoRecord(
            id = "ipo_bajaj_housing_archive",
            name = "Bajaj Housing Finance Ltd (2024 Archive)",
            symbol = "BAJAJHFL",
            category = "archive",
            priceBand = "₹66 – ₹70",
            upperBandRupees = 70.0,
            lotSize = 214,
            openDate = "2024-09-09",
            closeDate = "2024-09-11",
            listingDate = "2024-09-16",
            issueSizeCr = "₹6,560 Cr",
            gmpEstimateRupees = 80.0,
            sourceUrl = "https://www.bseindia.com",
            status = DataStatus.ARCHIVE
        )
    )

    val communityRooms: List<Pair<String, String>> = listOf(
        "traders" to "Traders’ Corner",
        "sip" to "SIP investors",
        "long_term" to "Long-term equity",
        "ipo" to "IPO discussions",
        "new_investors" to "New investors"
    )

    val demoCommunityPosts: List<CommunityPostItem> = listOf(
        CommunityPostItem(
            id = "seed_post_1",
            room = "sip",
            authorId = "seed_pranav",
            authorName = "Pranav K.",
            title = "Checking HDFC Flexi Cap + Balanced Advantage overlap on Reliance",
            body = "Ran Fund X-Ray and Decision Lab overlap on my 5-year SIP basket. Remember to include both direct shares and disclosed fund weights before adding more energy/telecom exposure.",
            voteCount = 14,
            replyCount = 2,
            reported = false,
            createdAtMillis = 1796520000000L
        ),
        CommunityPostItem(
            id = "seed_post_2",
            room = "traders",
            authorId = "seed_meera",
            authorName = "Meera Joshi",
            title = "Using the 1.5x Relative Volume filter on Signal Atlas",
            body = "Filtering out low-volume 5-session bounces saved me from chasing two false breakouts this month. Always check the sample size and win-rate column.",
            voteCount = 11,
            replyCount = 1,
            reported = false,
            createdAtMillis = 1796490000000L
        ),
        CommunityPostItem(
            id = "seed_post_3",
            room = "ipo",
            authorId = "seed_rohit",
            authorName = "Rohit Deshmukh",
            title = "Reminder: Compare RHP P/E instead of anchoring on unofficial GMP",
            body = "Unofficial grey-market premiums swing wildly before listing day. Use the Lot & Allotment simulator to verify cash blocked per lot first.",
            voteCount = 19,
            replyCount = 1,
            reported = false,
            createdAtMillis = 1796460000000L
        ),
        CommunityPostItem(
            id = "seed_post_4",
            room = "long_term",
            authorId = "seed_ananya",
            authorName = "Ananya Iyer",
            title = "Annual rebalancing back to 40% direct equity / 60% mutual funds",
            body = "Using the Next SIP Allocation tool keeps my equity drift in check without triggering unnecessary capital gains tax from selling winners.",
            voteCount = 9,
            replyCount = 0,
            reported = false,
            createdAtMillis = 1796420000000L
        ),
        CommunityPostItem(
            id = "seed_post_5",
            room = "new_investors",
            authorId = "seed_kunal",
            authorName = "Kunal Patil",
            title = "How to size your very first NSE stock purchase with a ₹500 loss cap",
            body = "Tried Decision Lab -> Set my loss limit: with ₹10,000 cash and a 10% downside scenario on a ₹1,000 stock, capping risk at ₹500 limits the order to 5 shares.",
            voteCount = 16,
            replyCount = 1,
            reported = false,
            createdAtMillis = 1796380000000L
        )
    )

    val demoCommunityReplies: Map<String, List<CommunityReplyItem>> = mapOf(
        "seed_post_1" to listOf(
            CommunityReplyItem("rep_1", "seed_post_1", "seed_ananya", "Ananya Iyer", "Great point — direct shares plus Flexi Cap indirect weight easily adds up to >12% single-stock concentration.", 1796523600000L),
            CommunityReplyItem("rep_2", "seed_post_1", "seed_kunal", "Kunal Patil", "Importing the monthly AMC factsheet CSV makes the unknown coverage drop quickly.", 1796527200000L)
        ),
        "seed_post_2" to listOf(
            CommunityReplyItem("rep_3", "seed_post_2", "seed_pranav", "Pranav K.", "Agreed — when no stock qualifies, the nearest-matches table shows exactly which filter failed.", 1796495000000L)
        ),
        "seed_post_3" to listOf(
            CommunityReplyItem("rep_4", "seed_post_3", "seed_meera", "Meera Joshi", "Bajaj Housing Finance 2024 archive is a great case study in QIB subscription vs retail allotment odds.", 1796468000000L)
        ),
        "seed_post_5" to listOf(
            CommunityReplyItem("rep_5", "seed_post_5", "seed_rohit", "Rohit Deshmukh", "Position sizing before buying is the cleanest habit for new investors.", 1796389000000L)
        )
    )

    fun quarterlyResultsFor(symbol: String): List<QuarterlyResult> = when (symbol.uppercase()) {
        "RELIANCE" -> listOf(
            QuarterlyResult("Q2 FY27", 248_920.0, 19_840.0, 17.8, 29.3),
            QuarterlyResult("Q1 FY27", 241_650.0, 18_920.0, 17.4, 27.9),
            QuarterlyResult("Q4 FY26", 236_410.0, 19_110.0, 17.6, 28.2),
            QuarterlyResult("Q3 FY26", 231_880.0, 18_450.0, 17.1, 27.2)
        )
        "TCS" -> listOf(
            QuarterlyResult("Q2 FY27", 65_140.0, 12_620.0, 24.8, 34.9),
            QuarterlyResult("Q1 FY27", 63_890.0, 12_180.0, 24.5, 33.7),
            QuarterlyResult("Q4 FY26", 62_710.0, 12_430.0, 25.1, 34.4),
            QuarterlyResult("Q3 FY26", 61_420.0, 11_910.0, 24.4, 32.9)
        )
        "ICICIBANK" -> listOf(
            QuarterlyResult("Q2 FY27", 46_820.0, 11_980.0, 41.2, 17.0),
            QuarterlyResult("Q1 FY27", 45_190.0, 11_420.0, 40.8, 16.2),
            QuarterlyResult("Q4 FY26", 44_310.0, 11_150.0, 40.5, 15.8),
            QuarterlyResult("Q3 FY26", 42_940.0, 10_680.0, 40.1, 15.2)
        )
        "SUNPHARMA" -> listOf(
            QuarterlyResult("Q2 FY27", 13_890.0, 3_140.0, 28.4, 13.1),
            QuarterlyResult("Q1 FY27", 13_240.0, 2_920.0, 27.9, 12.2),
            QuarterlyResult("Q4 FY26", 12_780.0, 2_760.0, 27.2, 11.5),
            QuarterlyResult("Q3 FY26", 12_410.0, 2_610.0, 26.8, 10.9)
        )
        else -> listOf(
            QuarterlyResult("Q2 FY27", 28_400.0, 4_260.0, 19.6, 18.4),
            QuarterlyResult("Q1 FY27", 27_150.0, 4_010.0, 19.2, 17.3),
            QuarterlyResult("Q4 FY26", 26_520.0, 3_890.0, 19.0, 16.8),
            QuarterlyResult("Q3 FY26", 25_840.0, 3_720.0, 18.7, 16.1)
        )
    }

    fun corporateActionsFor(symbol: String): List<CorporateActionItem> = when (symbol.uppercase()) {
        "RELIANCE" -> listOf(
            CorporateActionItem("2026-08-19", "RELIANCE", "Dividend", "Final Dividend ₹10.00 per share"),
            CorporateActionItem("2024-10-28", "RELIANCE", "Bonus", "1:1 Bonus Issue credited")
        )
        "TCS" -> listOf(
            CorporateActionItem("2026-10-18", "TCS", "Dividend", "Interim Dividend ₹10.00 per share"),
            CorporateActionItem("2026-05-16", "TCS", "Dividend", "Final Dividend ₹28.00 per share")
        )
        "ITC" -> listOf(
            CorporateActionItem("2026-06-04", "ITC", "Dividend", "Final Dividend ₹7.50 per share"),
            CorporateActionItem("2026-02-12", "ITC", "Dividend", "Interim Dividend ₹6.25 per share")
        )
        "ICICIBANK" -> listOf(
            CorporateActionItem("2026-08-12", "ICICIBANK", "Dividend", "Annual Dividend ₹10.00 per share")
        )
        else -> listOf(
            CorporateActionItem("2026-07-22", symbol.uppercase(), "Dividend", "Annual Cash Dividend ₹8.00 per share")
        )
    }

    fun institutionalOwnershipFor(symbol: String): List<Pair<String, Double>> = when (symbol.uppercase()) {
        "RELIANCE" -> listOf("Promoters" to 50.3, "FIIs" to 21.8, "DIIs / Mutual Funds" to 17.4, "Retail & Others" to 10.5)
        "TCS" -> listOf("Promoters (Tata Sons)" to 71.8, "FIIs" to 12.7, "DIIs / Mutual Funds" to 10.8, "Retail & Others" to 4.7)
        "ICICIBANK" -> listOf("FIIs" to 44.6, "DIIs / Mutual Funds" to 45.2, "Retail & Others" to 10.2)
        else -> listOf("Promoters" to 42.5, "FIIs" to 22.1, "DIIs / Mutual Funds" to 21.4, "Retail & Others" to 14.0)
    }
}
