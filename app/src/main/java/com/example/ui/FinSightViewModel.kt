package com.example.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.Formatters
import com.example.data.MarketProviderRepository
import com.example.domain.ArticleItem
import com.example.domain.BalanceSheetSummary
import com.example.domain.CommunityPostItem
import com.example.domain.CommunityReplyItem
import com.example.domain.CsvImportPreview
import com.example.domain.DecisionJournalEntry
import com.example.domain.DemoSeedData
import com.example.domain.FinTab
import com.example.domain.FundDisclosureRecord
import com.example.domain.HeadlineAndLabEngine
import com.example.domain.HeadlineImpactResult
import com.example.domain.HoldingRecord
import com.example.domain.IpoRecord
import com.example.domain.MarketQuote
import com.example.domain.MutualFundScheme
import com.example.domain.PaperAccountSnapshot
import com.example.domain.PriceAlertRecord
import com.example.domain.ProviderStatusItem
import com.example.domain.SignalAtlasRow
import com.example.domain.StockDetailData
import com.example.domain.StockDirectoryEntry
import com.example.domain.WalletAndTaxEngine
import com.example.firebase.FinSightFirestoreRepository
import com.example.firebase.GeminiExplanationService
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class FinSightUiState(
    val isDemoMode: Boolean = true,
    val uid: String? = null,
    val userName: String = DemoSeedData.DEMO_ACCOUNT_LABEL,
    val userEmail: String = "demo@gmail.com",
    val activeTab: FinTab = FinTab.MARKETS,
    val darkTheme: Boolean = false,
    val language: String = "en",
    val tickerPaused: Boolean = false,
    val bannerMessage: String? = null,

    // Markets
    val tickerQuotes: List<MarketQuote> = emptyList(),
    val isLoadingMarkets: Boolean = false,
    val providerStatuses: List<ProviderStatusItem> = emptyList(),
    val stockSearchQuery: String = "",
    val selectedStockDetail: StockDetailData? = null,
    val selectedStockRange: String = "3mo",
    val isLoadingStockDetail: Boolean = false,
    val signalAtlasRows: List<SignalAtlasRow> = emptyList(),
    val signalHighVolumeOnly: Boolean = false,
    val selectedArticleTopic: String = "All",
    val articleSearchQuery: String = "",
    val articles: List<ArticleItem> = DemoSeedData.archivedArticles,

    // Portfolio & Mutual Funds
    val useFiveYearDemoPortfolio: Boolean = true,
    val userHoldings: List<HoldingRecord> = emptyList(),
    val userDisclosures: List<FundDisclosureRecord> = emptyList(),
    val mfSearchQuery: String = "",
    val mfResults: List<MutualFundScheme> = DemoSeedData.archivedMutualFunds,
    val isSearchingMf: Boolean = false,
    val comparedFundCodes: List<String> = listOf("118955", "118989", "120716"),
    val xrayFundACode: String = "118955",
    val xrayFundBCode: String = "118968",
    val csvPreview: CsvImportPreview? = null,

    // Decision Lab — Headline Tester
    val headlineUseJudgeDemo: Boolean = true,
    val headlineTitle: String = DemoSeedData.judgeDemoArticle.title,
    val headlineSource: String = DemoSeedData.judgeDemoArticle.publisher,
    val headlinePublishedIst: String = DemoSeedData.judgeDemoArticle.publishedIst,
    val headlineTarget: String = "RELIANCE",
    val headlineMovePct: Double = -5.0,
    val headlineResult: HeadlineImpactResult = HeadlineAndLabEngine.evaluateHeadlineImpact(
        headlineTitle = DemoSeedData.judgeDemoArticle.title,
        source = DemoSeedData.judgeDemoArticle.publisher,
        publishedIst = DemoSeedData.judgeDemoArticle.publishedIst,
        targetSectorOrSymbol = "RELIANCE",
        assumedMovePct = -5.0,
        holdings = DemoSeedData.judgeDemoHoldings,
        disclosures = DemoSeedData.judgeDemoDisclosures,
        isJudgeDemo = true
    ),
    val aiExplanation: String? = null,
    val aiExplanationFromGemini: Boolean = false,
    val isExplainingWithAi: Boolean = false,

    // Decision Journal
    val decisionJournal: List<DecisionJournalEntry> = listOf(
        DecisionJournalEntry(
            id = "demo_dec_1",
            day = 12,
            symbol = "RELIANCE",
            choice = "Hold & Stress-Test",
            reason = "Verified combined direct share + HDFC Flexi Cap indirect exposure before reacting to crude headline.",
            createdIst = "06 Dec, 09:40 IST"
        )
    ),

    // Paper Trading & Wallet
    val paperAccount: PaperAccountSnapshot = PaperAccountSnapshot(),
    val balanceSheet: BalanceSheetSummary = WalletAndTaxEngine.computeBalanceSheet(PaperAccountSnapshot()),

    // IPOs
    val ipoList: List<IpoRecord> = DemoSeedData.snapshotIpos,
    val savedIpoIds: Set<String> = setOf("ipo_vishal_mega"),

    // Community
    val selectedCommunityRoom: String = "sip",
    val communitySortTop: Boolean = false,
    val communityPosts: List<CommunityPostItem> = DemoSeedData.demoCommunityPosts,
    val selectedPostId: String? = null,
    val selectedPostReplies: List<CommunityReplyItem> = emptyList(),
    val localDemoVotes: Set<String> = emptySet(),
    val localDemoReplies: Map<String, List<CommunityReplyItem>> = DemoSeedData.demoCommunityReplies
) {
    val activePortfolioHoldings: List<HoldingRecord>
        get() = if (useFiveYearDemoPortfolio || userHoldings.isEmpty()) {
            DemoSeedData.demoPortfolioHoldings
        } else {
            userHoldings
        }

    val activeDisclosures: List<FundDisclosureRecord>
        get() = if (useFiveYearDemoPortfolio) {
            DemoSeedData.defaultFundDisclosures + userDisclosures
        } else {
            userDisclosures + DemoSeedData.defaultFundDisclosures
        }
}

class FinSightViewModel(
    private val isDemoMode: Boolean,
    private val uid: String?,
    private val displayName: String,
    private val email: String?,
    private val marketRepo: MarketProviderRepository,
    private val firestoreRepo: FinSightFirestoreRepository?,
    private val geminiService: GeminiExplanationService
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        FinSightUiState(
            isDemoMode = isDemoMode,
            uid = uid,
            userName = if (isDemoMode) DemoSeedData.DEMO_ACCOUNT_LABEL else displayName.ifBlank { "FinSight Investor" },
            userEmail = if (isDemoMode) "demo@gmail.com" else (email ?: ""),
            providerStatuses = marketRepo.getProviderStatuses(),
            signalAtlasRows = HeadlineAndLabEngine.evaluateSignalAtlas(emptyMap(), false)
        )
    )
    val uiState: StateFlow<FinSightUiState> = _uiState.asStateFlow()

    private var communityJob: Job? = null
    private var repliesJob: Job? = null

    init {
        refreshMarketData()
        if (!isDemoMode && uid != null && firestoreRepo != null) {
            attachFirestoreListeners(uid, firestoreRepo)
        }
    }

    private fun attachFirestoreListeners(userId: String, repo: FinSightFirestoreRepository) {
        viewModelScope.launch {
            repo.ensureUserProfileAndPaperAccount(userId, displayName, email)
            repo.loadPaperAccount(userId).onSuccess { snap ->
                _uiState.update {
                    it.copy(
                        paperAccount = snap,
                        balanceSheet = WalletAndTaxEngine.computeBalanceSheet(snap)
                    )
                }
            }
        }
        viewModelScope.launch {
            repo.observeHoldings(userId).collect { list ->
                _uiState.update { state ->
                    val useDemo = if (list.isNotEmpty()) false else state.useFiveYearDemoPortfolio
                    state.copy(userHoldings = list, useFiveYearDemoPortfolio = useDemo)
                }
                recomputeHeadline()
            }
        }
        viewModelScope.launch {
            repo.observeDisclosures(userId).collect { list ->
                _uiState.update { it.copy(userDisclosures = list) }
                recomputeHeadline()
            }
        }
        viewModelScope.launch {
            repo.observeDecisions(userId).collect { list ->
                _uiState.update { it.copy(decisionJournal = list) }
            }
        }
        viewModelScope.launch {
            repo.observeSavedIpoIds(userId).collect { ids ->
                _uiState.update { it.copy(savedIpoIds = ids) }
            }
        }
        observeCommunityRoom(_uiState.value.selectedCommunityRoom)
    }

    fun selectTab(tab: FinTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun toggleTheme() {
        _uiState.update { it.copy(darkTheme = !it.darkTheme) }
    }

    fun setLanguage(lang: String) {
        _uiState.update { it.copy(language = lang, aiExplanation = null) }
    }

    fun toggleTickerPause() {
        _uiState.update { it.copy(tickerPaused = !it.tickerPaused) }
    }

    fun clearBanner() {
        _uiState.update { it.copy(bannerMessage = null) }
    }

    private fun postBanner(msg: String) {
        _uiState.update { it.copy(bannerMessage = msg) }
    }

    fun refreshMarketData() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMarkets = true) }
            val quotes = marketRepo.fetchMarketTickerQuotes()
            val liveArticles = marketRepo.fetchTopicArticles("Nifty Sensex Indian equities", "Markets")
            _uiState.update { state ->
                val mergedArticles = (listOf(DemoSeedData.judgeDemoArticle) + liveArticles + DemoSeedData.archivedArticles)
                    .distinctBy { it.title }
                state.copy(
                    tickerQuotes = quotes,
                    articles = mergedArticles,
                    providerStatuses = marketRepo.getProviderStatuses(),
                    isLoadingMarkets = false
                )
            }
        }
    }

    fun updateStockSearch(query: String) {
        _uiState.update { it.copy(stockSearchQuery = query) }
    }

    fun openStockDetail(entry: StockDirectoryEntry, range: String = "3mo") {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingStockDetail = true, selectedStockRange = range) }
            val detail = marketRepo.fetchStockDetail(entry, range)
            _uiState.update {
                it.copy(
                    selectedStockDetail = detail,
                    providerStatuses = marketRepo.getProviderStatuses(),
                    isLoadingStockDetail = false
                )
            }
        }
    }

    fun closeStockDetail() {
        _uiState.update { it.copy(selectedStockDetail = null) }
    }

    fun toggleSignalHighVolume(enabled: Boolean) {
        _uiState.update { state ->
            state.copy(
                signalHighVolumeOnly = enabled,
                signalAtlasRows = HeadlineAndLabEngine.evaluateSignalAtlas(emptyMap(), enabled)
            )
        }
    }

    fun selectArticleTopic(topic: String) {
        _uiState.update { it.copy(selectedArticleTopic = topic) }
        if (topic != "All") {
            viewModelScope.launch {
                val fetched = marketRepo.fetchTopicArticles("$topic Indian stocks", topic)
                _uiState.update { state ->
                    state.copy(
                        articles = (listOf(DemoSeedData.judgeDemoArticle) + fetched + DemoSeedData.archivedArticles).distinctBy { it.title },
                        providerStatuses = marketRepo.getProviderStatuses()
                    )
                }
            }
        }
    }

    fun updateArticleSearch(q: String) {
        _uiState.update { it.copy(articleSearchQuery = q) }
    }

    /**
     * Opens the signature "Test this headline" tool pre-populated with a specific article.
     */
    fun testArticleHeadline(article: ArticleItem) {
        val isJudge = article.id == DemoSeedData.judgeDemoArticle.id
        _uiState.update {
            it.copy(
                activeTab = FinTab.DECISION_LAB,
                headlineUseJudgeDemo = isJudge,
                headlineTitle = article.title,
                headlineSource = article.publisher,
                headlinePublishedIst = article.publishedIst,
                headlineTarget = article.suggestedSector,
                headlineMovePct = article.suggestedMovePct,
                aiExplanation = null
            )
        }
        recomputeHeadline()
    }

    /**
     * One-click 60-Second Judge Demo launcher:
     * 20 RELIANCE @ ₹1,000 + 100 units Illustrative Fund @ ₹100 (50% RELIANCE) = ₹25,000 known exposure.
     * -5% => -₹1,250; -3% => -₹750.
     */
    fun launchJudgeHeadlineDemo(movePct: Double = -5.0) {
        _uiState.update {
            it.copy(
                activeTab = FinTab.DECISION_LAB,
                headlineUseJudgeDemo = true,
                headlineTitle = DemoSeedData.judgeDemoArticle.title,
                headlineSource = DemoSeedData.judgeDemoArticle.publisher,
                headlinePublishedIst = DemoSeedData.judgeDemoArticle.publishedIst,
                headlineTarget = "RELIANCE",
                headlineMovePct = movePct,
                aiExplanation = null
            )
        }
        recomputeHeadline()
    }

    fun updateHeadlineInputs(
        useJudgeDemo: Boolean = _uiState.value.headlineUseJudgeDemo,
        target: String = _uiState.value.headlineTarget,
        movePct: Double = _uiState.value.headlineMovePct
    ) {
        _uiState.update {
            it.copy(
                headlineUseJudgeDemo = useJudgeDemo,
                headlineTarget = target,
                headlineMovePct = movePct.coerceIn(-50.0, 50.0),
                aiExplanation = null
            )
        }
        recomputeHeadline()
    }

    private fun recomputeHeadline() {
        _uiState.update { state ->
            val holdings = if (state.headlineUseJudgeDemo) DemoSeedData.judgeDemoHoldings else state.activePortfolioHoldings
            val disclosures = if (state.headlineUseJudgeDemo) DemoSeedData.judgeDemoDisclosures else state.activeDisclosures
            val res = HeadlineAndLabEngine.evaluateHeadlineImpact(
                headlineTitle = state.headlineTitle,
                source = state.headlineSource,
                publishedIst = state.headlinePublishedIst,
                targetSectorOrSymbol = state.headlineTarget,
                assumedMovePct = state.headlineMovePct,
                holdings = holdings,
                disclosures = disclosures,
                isJudgeDemo = state.headlineUseJudgeDemo
            )
            state.copy(headlineResult = res)
        }
    }

    fun explainCurrentHeadlineWithGemini() {
        val state = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isExplainingWithAi = true) }
            val (text, fromGemini) = geminiService.explainHeadlineImpact(state.headlineResult, state.language)
            _uiState.update {
                it.copy(
                    aiExplanation = text,
                    aiExplanationFromGemini = fromGemini,
                    isExplainingWithAi = false
                )
            }
        }
    }

    // --- Portfolio, Mutual Funds & CSV Import ---

    fun setUseFiveYearDemoPortfolio(useDemo: Boolean) {
        _uiState.update { it.copy(useFiveYearDemoPortfolio = useDemo) }
        recomputeHeadline()
    }

    fun addOrUpdateHolding(holding: HoldingRecord) {
        val userId = uid
        if (!isDemoMode && userId != null && firestoreRepo != null) {
            viewModelScope.launch {
                firestoreRepo.saveHolding(userId, holding)
                    .onSuccess { postBanner("Saved ${holding.symbol} to your private cloud portfolio.") }
                    .onFailure { postBanner("Could not save holding: ${it.message}") }
            }
        } else {
            _uiState.update { state ->
                val updated = state.userHoldings.filterNot { it.id == holding.id } + holding
                state.copy(userHoldings = updated, useFiveYearDemoPortfolio = false)
            }
            recomputeHeadline()
            postBanner("Added ${holding.symbol} to isolated demo session.")
        }
    }

    fun deleteHolding(holdingId: String) {
        val userId = uid
        if (!isDemoMode && userId != null && firestoreRepo != null) {
            viewModelScope.launch {
                firestoreRepo.deleteHolding(userId, holdingId)
                    .onSuccess { postBanner("Holding removed.") }
                    .onFailure { postBanner("Remove failed: ${it.message}") }
            }
        } else {
            _uiState.update { state ->
                state.copy(userHoldings = state.userHoldings.filterNot { it.id == holdingId })
            }
            recomputeHeadline()
        }
    }

    fun searchMutualFunds(query: String) {
        _uiState.update { it.copy(mfSearchQuery = query, isSearchingMf = true) }
        viewModelScope.launch {
            val res = marketRepo.searchMutualFunds(query)
            _uiState.update {
                it.copy(
                    mfResults = res,
                    providerStatuses = marketRepo.getProviderStatuses(),
                    isSearchingMf = false
                )
            }
        }
    }

    fun toggleCompareFund(code: String) {
        _uiState.update { state ->
            val current = state.comparedFundCodes
            val next = when {
                code in current -> current - code
                current.size < 3 -> current + code
                else -> current.drop(1) + code
            }
            state.copy(comparedFundCodes = next)
        }
    }

    fun selectXRayFunds(codeA: String, codeB: String) {
        _uiState.update { it.copy(xrayFundACode = codeA, xrayFundBCode = codeB) }
    }

    fun previewCsvImport(kind: String, rawCsv: String) {
        val preview = HeadlineAndLabEngine.parseCsv(kind, rawCsv)
        _uiState.update { it.copy(csvPreview = preview) }
    }

    fun confirmCsvImport() {
        val preview = _uiState.value.csvPreview ?: return
        val userId = uid
        if (preview.kind == "holdings") {
            if (!isDemoMode && userId != null && firestoreRepo != null) {
                viewModelScope.launch {
                    preview.validHoldings.forEach { firestoreRepo.saveHolding(userId, it) }
                    postBanner("Imported ${preview.validHoldings.size} holdings to Firestore.")
                }
            } else {
                _uiState.update { state ->
                    state.copy(
                        userHoldings = state.userHoldings + preview.validHoldings,
                        useFiveYearDemoPortfolio = false
                    )
                }
                postBanner("Imported ${preview.validHoldings.size} holdings into demo session.")
            }
        } else {
            if (!isDemoMode && userId != null && firestoreRepo != null) {
                viewModelScope.launch {
                    preview.validDisclosures.forEach { firestoreRepo.saveDisclosure(userId, it) }
                    postBanner("Imported ${preview.validDisclosures.size} dated fund disclosures to Firestore.")
                }
            } else {
                _uiState.update { state ->
                    state.copy(userDisclosures = state.userDisclosures + preview.validDisclosures)
                }
                postBanner("Imported ${preview.validDisclosures.size} dated fund disclosures into demo session.")
            }
        }
        _uiState.update { it.copy(csvPreview = null) }
        recomputeHeadline()
    }

    fun clearCsvPreview() {
        _uiState.update { it.copy(csvPreview = null) }
    }

    // --- Decision Journal ---

    fun addDecisionJournal(symbol: String, choice: String, reason: String) {
        if (reason.isBlank()) return
        val day = _uiState.value.paperAccount.day
        val userId = uid
        if (!isDemoMode && userId != null && firestoreRepo != null) {
            viewModelScope.launch {
                firestoreRepo.addDecision(userId, day, symbol, choice, reason)
                    .onSuccess { postBanner("Saved note to your private Decision Journal.") }
                    .onFailure { postBanner("Failed to save note: ${it.message}") }
            }
        } else {
            val entry = DecisionJournalEntry(
                id = "demo_dec_${UUID.randomUUID().toString().take(8)}",
                day = day,
                symbol = symbol.uppercase(),
                choice = choice,
                reason = reason.trim(),
                createdIst = Formatters.formatIstShortTime(System.currentTimeMillis())
            )
            _uiState.update { it.copy(decisionJournal = listOf(entry) + it.decisionJournal) }
            postBanner("Added decision journal entry (isolated demo).")
        }
    }

    // --- Paper Trading & Wallet ---

    fun executePaperTrade(symbol: String, side: String, qty: Long) {
        val current = _uiState.value.paperAccount
        val token = "ord_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val result = WalletAndTaxEngine.executePaperTrade(current, token, symbol, side, qty)
        result.onFailure { err ->
            postBanner(err.message ?: "Paper trade rejected.")
        }.onSuccess { (updated, receipt) ->
            val userId = uid
            if (!isDemoMode && userId != null && firestoreRepo != null) {
                viewModelScope.launch {
                    firestoreRepo.commitPaperTrade(userId, updated, receipt)
                        .onSuccess {
                            _uiState.update {
                                it.copy(
                                    paperAccount = updated,
                                    balanceSheet = WalletAndTaxEngine.computeBalanceSheet(updated)
                                )
                            }
                            postBanner("${receipt.side} ${receipt.qty} ${receipt.symbol} @ ${Formatters.formatPaise(receipt.pricePaise)} recorded.")
                        }
                        .onFailure { postBanner("Cloud ledger error: ${it.message}") }
                }
            } else {
                _uiState.update {
                    it.copy(
                        paperAccount = updated,
                        balanceSheet = WalletAndTaxEngine.computeBalanceSheet(updated)
                    )
                }
                postBanner("${receipt.side} ${receipt.qty} ${receipt.symbol} @ ${Formatters.formatPaise(receipt.pricePaise)} (isolated demo).")
            }
        }
    }

    fun advancePaperReplayDay(steps: Int = 1) {
        val updated = WalletAndTaxEngine.advanceReplayDay(_uiState.value.paperAccount, steps)
        _uiState.update {
            it.copy(
                paperAccount = updated,
                balanceSheet = WalletAndTaxEngine.computeBalanceSheet(updated)
            )
        }
        val userId = uid
        if (!isDemoMode && userId != null && firestoreRepo != null) {
            viewModelScope.launch { firestoreRepo.updateReplayDay(userId, updated.day) }
        }
    }

    fun addPriceAlert(symbol: String, direction: String, targetRupees: Double) {
        val paise = (targetRupees * 100.0).toLong().coerceAtLeast(100L)
        val alert = PriceAlertRecord(
            id = "al_${UUID.randomUUID().toString().replace("-", "").take(10)}",
            symbol = symbol.uppercase(),
            direction = direction,
            targetPaise = paise,
            triggeredDay = 0
        )
        _uiState.update { state ->
            state.copy(paperAccount = state.paperAccount.copy(alerts = listOf(alert) + state.paperAccount.alerts))
        }
        val userId = uid
        if (!isDemoMode && userId != null && firestoreRepo != null) {
            viewModelScope.launch { firestoreRepo.savePriceAlert(userId, alert) }
        }
        postBanner("Price alert set for ${alert.symbol} ${alert.direction} ${Formatters.formatPaise(paise)}.")
    }

    fun applyPaperWalletFlow(amountRupees: Long, kind: String, referenceOverride: String? = null) {
        val current = _uiState.value.paperAccount
        val amountPaise = amountRupees * 100L
        val ref = referenceOverride ?: "flow_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val result = if (kind == "razorpay_test") {
            val testSecret = "finsight_razorpay_test_mode_secret"
            val orderId = "order_test_${ref.takeLast(8)}"
            val paymentId = "pay_test_${ref.takeLast(8)}"
            val sig = WalletAndTaxEngine.computeHmacSha256Hex("$orderId|$paymentId", testSecret)
            val owner = uid ?: "demo_user"
            WalletAndTaxEngine.verifyAndCreditRazorpayTest(
                state = current,
                callback = WalletAndTaxEngine.RazorpayTestCallback(
                    orderId = orderId,
                    paymentId = paymentId,
                    signatureHex = sig,
                    status = "captured",
                    currency = "INR",
                    amountPaise = amountPaise,
                    expectedAmountPaise = amountPaise,
                    ownerUid = owner,
                    expectedOwnerUid = owner
                ),
                testSecret = testSecret
            )
        } else {
            WalletAndTaxEngine.applyWalletFlow(current, ref, amountPaise, kind)
        }

        result.onFailure { err ->
            postBanner(err.message ?: "Wallet action rejected.")
        }.onSuccess { (updated, flow) ->
            val userId = uid
            if (!isDemoMode && userId != null && firestoreRepo != null) {
                viewModelScope.launch {
                    firestoreRepo.commitWalletFlow(userId, updated, flow)
                        .onSuccess {
                            _uiState.update {
                                it.copy(
                                    paperAccount = updated,
                                    balanceSheet = WalletAndTaxEngine.computeBalanceSheet(updated)
                                )
                            }
                            postBanner("Wallet ${flow.kind} (${Formatters.formatPaise(flow.amountPaise, signed = true)}) verified & committed.")
                        }
                        .onFailure { postBanner("Cloud wallet commit failed: ${it.message}") }
                }
            } else {
                _uiState.update {
                    it.copy(
                        paperAccount = updated,
                        balanceSheet = WalletAndTaxEngine.computeBalanceSheet(updated)
                    )
                }
                postBanner("Paper wallet ${flow.kind} (${Formatters.formatPaise(flow.amountPaise, signed = true)}) reconciled.")
            }
        }
    }

    // --- IPO Watchlist ---

    fun toggleIpoSaved(ipo: IpoRecord) {
        val currentlySaved = ipo.id in _uiState.value.savedIpoIds
        val userId = uid
        if (!isDemoMode && userId != null && firestoreRepo != null) {
            viewModelScope.launch {
                firestoreRepo.toggleSavedIpo(userId, ipo, save = !currentlySaved)
            }
        } else {
            _uiState.update { state ->
                val next = if (currentlySaved) state.savedIpoIds - ipo.id else state.savedIpoIds + ipo.id
                state.copy(savedIpoIds = next)
            }
        }
    }

    // --- Community Rooms ---

    fun selectCommunityRoom(room: String) {
        _uiState.update { it.copy(selectedCommunityRoom = room, selectedPostId = null) }
        if (!isDemoMode && firestoreRepo != null) {
            observeCommunityRoom(room)
        }
    }

    private fun observeCommunityRoom(room: String) {
        val repo = firestoreRepo ?: return
        communityJob?.cancel()
        communityJob = viewModelScope.launch {
            repo.observeCommunityPosts(room).collect { posts ->
                _uiState.update { it.copy(communityPosts = posts) }
            }
        }
    }

    fun toggleCommunitySort(sortTop: Boolean) {
        _uiState.update { it.copy(communitySortTop = sortTop) }
    }

    fun openCommunityPost(postId: String?) {
        _uiState.update { it.copy(selectedPostId = postId) }
        repliesJob?.cancel()
        if (postId == null) return
        if (!isDemoMode && firestoreRepo != null) {
            repliesJob = viewModelScope.launch {
                firestoreRepo.observeCommunityReplies(postId).collect { list ->
                    _uiState.update { it.copy(selectedPostReplies = list) }
                }
            }
        } else {
            _uiState.update { state ->
                state.copy(selectedPostReplies = state.localDemoReplies[postId] ?: emptyList())
            }
        }
    }

    fun createCommunityPost(title: String, body: String) {
        if (title.trim().length < 3 || body.trim().length < 5) {
            postBanner("Please enter a title (3+ chars) and body (5+ chars).")
            return
        }
        val room = _uiState.value.selectedCommunityRoom
        val userId = uid
        if (!isDemoMode && userId != null && firestoreRepo != null) {
            viewModelScope.launch {
                firestoreRepo.createCommunityPost(room, userId, _uiState.value.userName, title, body)
                    .onSuccess { postBanner("Thread published to community room.") }
                    .onFailure { postBanner("Could not publish: ${it.message}") }
            }
        } else {
            val newPost = CommunityPostItem(
                id = "demo_post_${UUID.randomUUID().toString().take(8)}",
                room = room,
                authorId = "demo_user",
                authorName = _uiState.value.userName,
                title = title.trim(),
                body = body.trim(),
                voteCount = 1,
                replyCount = 0,
                reported = false,
                createdAtMillis = System.currentTimeMillis(),
                hasVoted = true
            )
            _uiState.update { it.copy(communityPosts = listOf(newPost) + it.communityPosts) }
            postBanner("Thread added in isolated demo session.")
        }
    }

    fun upvoteCommunityPost(postId: String) {
        val userId = uid
        if (!isDemoMode && userId != null && firestoreRepo != null) {
            viewModelScope.launch {
                firestoreRepo.upvoteCommunityPost(postId, userId)
            }
        } else {
            _uiState.update { state ->
                val already = postId in state.localDemoVotes
                val nextVotes = if (already) state.localDemoVotes - postId else state.localDemoVotes + postId
                val updated = state.communityPosts.map { p ->
                    if (p.id == postId) p.copy(
                        voteCount = (p.voteCount + if (already) -1 else 1).coerceAtLeast(0),
                        hasVoted = !already
                    ) else p
                }
                state.copy(communityPosts = updated, localDemoVotes = nextVotes)
            }
        }
    }

    fun addCommunityReply(postId: String, body: String) {
        if (body.trim().length < 2) return
        val userId = uid
        if (!isDemoMode && userId != null && firestoreRepo != null) {
            viewModelScope.launch {
                firestoreRepo.addCommunityReply(postId, userId, _uiState.value.userName, body)
                    .onSuccess { postBanner("Reply posted.") }
            }
        } else {
            val reply = CommunityReplyItem(
                id = "demo_rep_${UUID.randomUUID().toString().take(8)}",
                postId = postId,
                authorId = "demo_user",
                authorName = _uiState.value.userName,
                body = body.trim(),
                createdAtMillis = System.currentTimeMillis()
            )
            _uiState.update { state ->
                val existing = state.localDemoReplies[postId] ?: emptyList()
                val nextMap = state.localDemoReplies + (postId to (existing + reply))
                val updatedPosts = state.communityPosts.map { p ->
                    if (p.id == postId) p.copy(replyCount = p.replyCount + 1) else p
                }
                state.copy(
                    localDemoReplies = nextMap,
                    selectedPostReplies = existing + reply,
                    communityPosts = updatedPosts
                )
            }
        }
    }

    fun reportCommunityPost(postId: String, reason: String) {
        val userId = uid
        if (!isDemoMode && userId != null && firestoreRepo != null) {
            viewModelScope.launch {
                firestoreRepo.reportCommunityPost(postId, userId, reason.ifBlank { "Community guideline review" })
                    .onSuccess { postBanner("Post flagged for moderation review.") }
            }
        } else {
            _uiState.update { state ->
                state.copy(
                    communityPosts = state.communityPosts.map {
                        if (it.id == postId) it.copy(reported = true) else it
                    }
                )
            }
            postBanner("Post flagged for moderation review (demo).")
        }
    }

    class Factory(
        private val context: Context,
        private val isDemoMode: Boolean,
        private val uid: String?,
        private val displayName: String,
        private val email: String?
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val marketRepo = MarketProviderRepository()
            val firestoreRepo = if (!isDemoMode && uid != null) FinSightFirestoreRepository(context.applicationContext) else null
            val gemini = GeminiExplanationService()
            return FinSightViewModel(
                isDemoMode = isDemoMode,
                uid = uid,
                displayName = displayName,
                email = email,
                marketRepo = marketRepo,
                firestoreRepo = firestoreRepo,
                geminiService = gemini
            ) as T
        }
    }
}
