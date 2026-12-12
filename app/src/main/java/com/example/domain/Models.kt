package com.example.domain

enum class DataStatus(val label: String) {
    LIVE("Live"),
    CACHED("Cached"),
    ARCHIVE("Archive"),
    SNAPSHOT("Snapshot"),
    SIMULATED("Simulated"),
    UNCONFIGURED("Unconfigured")
}

enum class FinTab(val label: String) {
    MARKETS("Markets"),
    PORTFOLIO("Portfolio"),
    DECISION_LAB("Decision Lab"),
    IPOS("IPOs"),
    COMMUNITY("Community")
}

data class ProviderStatusItem(
    val name: String,
    val purpose: String,
    val status: DataStatus,
    val detail: String,
    val updatedAtIst: String
)

data class MarketQuote(
    val symbol: String,
    val displayName: String,
    val market: String,
    val price: Double,
    val previousClose: Double,
    val change: Double,
    val changePct: Double,
    val source: String,
    val exchangeTimestampMillis: Long,
    val status: DataStatus,
    val sector: String = "Index"
)

data class CandlePoint(
    val dateLabel: String,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Long
)

data class QuarterlyResult(
    val quarter: String,
    val revenueCr: Double,
    val patCr: Double,
    val operatingMarginPct: Double,
    val eps: Double
)

data class CorporateActionItem(
    val date: String,
    val symbol: String,
    val kind: String,
    val detail: String
)

data class StockDirectoryEntry(
    val symbol: String,
    val market: String,
    val name: String,
    val sector: String,
    val baselinePrice: Double,
    val yahooSymbol: String
)

data class StockDetailData(
    val entry: StockDirectoryEntry,
    val quote: MarketQuote,
    val candles: List<CandlePoint>,
    val quarterlyResults: List<QuarterlyResult>,
    val corporateActions: List<CorporateActionItem>,
    val institutionalOwnership: List<Pair<String, Double>>,
    val news: List<ArticleItem>,
    val status: DataStatus
)

data class ArticleItem(
    val id: String,
    val title: String,
    val publisher: String,
    val publishedIst: String,
    val topic: String,
    val suggestedSector: String,
    val suggestedSymbol: String,
    val suggestedMovePct: Double,
    val url: String,
    val summary: String,
    val status: DataStatus
)

data class HoldingRecord(
    val id: String,
    val market: String, // NSE, BSE, MF
    val symbol: String,
    val name: String,
    val sector: String,
    val quantity: Double,
    val averagePrice: Double,
    val markPrice: Double,
    val asOf: String,
    val targetWeight: Double = 0.0
) {
    val investedValue: Double get() = quantity * averagePrice
    val currentValue: Double get() = quantity * markPrice
    val unrealizedPnl: Double get() = currentValue - investedValue
    val returnPct: Double get() = if (investedValue > 0) (unrealizedPnl / investedValue) * 100.0 else 0.0
}

data class FundDisclosureRecord(
    val id: String,
    val fundName: String,
    val symbol: String,
    val weightPct: Double,
    val disclosureDate: String,
    val isIllustrative: Boolean = false
)

data class SipInstallment(
    val date: String,
    val fundCode: String,
    val fundName: String,
    val amountRupees: Double,
    val nav: Double,
    val units: Double
)

data class EquityLot(
    val date: String,
    val symbol: String,
    val market: String,
    val quantity: Double,
    val price: Double
)

data class HeadlineContribution(
    val label: String,
    val kind: String, // "Direct Share" or "Disclosed MF Exposure"
    val exposureRupees: Double,
    val impactRupees: Double,
    val note: String
)

data class HeadlineImpactResult(
    val headlineTitle: String,
    val source: String,
    val publishedIst: String,
    val targetSectorOrSymbol: String,
    val assumedMovePct: Double,
    val directExposureRupees: Double,
    val indirectExposureRupees: Double,
    val totalKnownExposureRupees: Double,
    val unknownFundValueRupees: Double,
    val unknownFundNames: List<String>,
    val estimatedImpactRupees: Double,
    val contributions: List<HeadlineContribution>,
    val englishSummary: String,
    val marathiSummary: String,
    val isJudgeDemo: Boolean = false
)

data class RiskSizingResult(
    val symbol: String,
    val unitPriceRupees: Double,
    val cashRupees: Double,
    val budgetRupees: Double,
    val assumedDropPct: Double,
    val maxLossLimitRupees: Double,
    val maxSpendRupees: Double,
    val maxShares: Int,
    val estimatedCostRupees: Double,
    val estimatedLossAtDropRupees: Double,
    val bindingConstraint: String
)

data class SignalAtlasRow(
    val symbol: String,
    val name: String,
    val market: String,
    val sector: String,
    val closePrice: Double,
    val fiveDayReturnPct: Double,
    val aboveSma20: Boolean,
    val medianFollowThroughPct: Double,
    val winRatePct: Double,
    val sampleSize: Int,
    val relativeVolume: Double,
    val qualifies: Boolean,
    val reason: String
)

data class MutualFundScheme(
    val code: String,
    val name: String,
    val category: String,
    val nav: Double,
    val navDate: String,
    val expenseRatioPct: Double,
    val oneYearReturnPct: Double,
    val threeYearCagrPct: Double,
    val maxDrawdownPct: Double,
    val rolling90dReturnPct: Double,
    val topHoldings: Map<String, Double>, // symbol -> weight %
    val sectorWeights: Map<String, Double>,
    val status: DataStatus
)

data class FundXRayComparison(
    val fundA: MutualFundScheme,
    val fundB: MutualFundScheme,
    val overlappingStocks: List<Triple<String, Double, Double>>, // symbol, weightA, weightB
    val overlapPct: Double,
    val unknownWeightNoteA: String,
    val unknownWeightNoteB: String
)

data class ReplayPoint(
    val date: String,
    val originalEquity: Double,
    val revisedEquity: Double
)

data class PortfolioReplayResult(
    val startingEquity: Double,
    val originalFinalEquity: Double,
    val revisedFinalEquity: Double,
    val differenceRupees: Double,
    val curve: List<ReplayPoint>,
    val attribution: List<Pair<String, Double>>,
    val csvExport: String
)

data class PaperAccountSnapshot(
    val cashPaise: Long = 10_000_000L,
    val contributedPaise: Long = 10_000_000L,
    val realizedPaise: Long = 0L,
    val day: Int = 12,
    val lastLedgerRef: String = "init",
    val holdings: Map<String, PaperPosition> = emptyMap(),
    val trades: List<PaperTradeReceipt> = emptyList(),
    val walletFlows: List<WalletFlowRecord> = emptyList(),
    val alerts: List<PriceAlertRecord> = emptyList()
)

data class PaperPosition(
    val symbol: String,
    val qty: Long,
    val costPaise: Long
)

data class PaperTradeReceipt(
    val token: String,
    val day: Int,
    val symbol: String,
    val side: String, // BUY or SELL
    val qty: Long,
    val pricePaise: Long,
    val cashAfterPaise: Long,
    val realizedPaise: Long,
    val timestampIst: String
)

data class WalletFlowRecord(
    val reference: String,
    val amountPaise: Long,
    val kind: String, // deposit, withdraw, razorpay_test
    val balanceAfterPaise: Long,
    val paymentId: String = "",
    val orderId: String = "",
    val timestampIst: String
)

data class BalanceSheetSummary(
    val cashPaise: Long,
    val holdingsValuePaise: Long,
    val totalEquityPaise: Long,
    val contributedPaise: Long,
    val realizedPaise: Long,
    val unrealizedPaise: Long,
    val reconciliationDiffPaise: Long
)

data class PriceAlertRecord(
    val id: String,
    val symbol: String,
    val direction: String, // above or below
    val targetPaise: Long,
    val triggeredDay: Int = 0
)

data class DecisionJournalEntry(
    val id: String,
    val day: Int,
    val symbol: String,
    val choice: String,
    val reason: String,
    val createdIst: String
)

data class TaxCalculationResult(
    val financialYear: String,
    val assessmentYear: String,
    val grossSalaryRupees: Long,
    val oldStandardDeduction: Long,
    val oldDeductionsAllowed: Long,
    val oldTaxableIncome: Long,
    val oldTotalTax: Long,
    val newStandardDeduction: Long,
    val newTaxableIncome: Long,
    val newTotalTax: Long,
    val recommendedRegime: String,
    val savingsRupees: Long,
    val tradingProfitReserveRupees: Long,
    val tradingReserveRatePct: Double,
    val disclaimer: String
)

data class IpoRecord(
    val id: String,
    val name: String,
    val symbol: String,
    val category: String, // open, upcoming, closed, listed, archive
    val priceBand: String,
    val upperBandRupees: Double,
    val lotSize: Int,
    val openDate: String,
    val closeDate: String,
    val listingDate: String,
    val issueSizeCr: String,
    val gmpEstimateRupees: Double,
    val sourceUrl: String,
    val status: DataStatus
)

data class CommunityPostItem(
    val id: String,
    val room: String, // traders, sip, long_term, ipo, new_investors
    val authorId: String,
    val authorName: String,
    val title: String,
    val body: String,
    val voteCount: Int,
    val replyCount: Int,
    val reported: Boolean,
    val createdAtMillis: Long,
    val hasVoted: Boolean = false
)

data class CommunityReplyItem(
    val id: String,
    val postId: String,
    val authorId: String,
    val authorName: String,
    val body: String,
    val createdAtMillis: Long
)

data class CsvImportPreview(
    val kind: String, // "holdings" or "disclosures"
    val validHoldings: List<HoldingRecord> = emptyList(),
    val validDisclosures: List<FundDisclosureRecord> = emptyList(),
    val rowErrors: List<String> = emptyList()
)
