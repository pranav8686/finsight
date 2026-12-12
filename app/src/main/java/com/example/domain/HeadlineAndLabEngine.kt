package com.example.domain

import com.example.core.Formatters
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin

object HeadlineAndLabEngine {

    /**
     * Signature FinSight feature: "Test this headline"
     * Computes direct equity exposure, disclosed mutual-fund indirect exposure,
     * unknown/undisclosed mutual-fund coverage, per-holding contributions,
     * and exact English + Marathi explanations preserving every rupee figure.
     */
    fun evaluateHeadlineImpact(
        headlineTitle: String,
        source: String,
        publishedIst: String,
        targetSectorOrSymbol: String,
        assumedMovePct: Double,
        holdings: List<HoldingRecord>,
        disclosures: List<FundDisclosureRecord>,
        isJudgeDemo: Boolean = false
    ): HeadlineImpactResult {
        val target = targetSectorOrSymbol.trim()
        val contributions = mutableListOf<HeadlineContribution>()
        var directExposure = 0.0
        var indirectExposure = 0.0
        var unknownFundValue = 0.0
        val unknownFunds = mutableListOf<String>()

        // Index sector map from holdings + builtin stocks
        val symbolToSector = mutableMapOf<String, String>()
        DemoSeedData.builtinStocks.forEach { symbolToSector[it.symbol.uppercase()] = it.sector }
        holdings.forEach {
            if (it.market != "MF") {
                symbolToSector[it.symbol.uppercase()] = it.sector
            }
        }

        // 1. Direct share holdings matching symbol or sector
        for (h in holdings.filter { it.market != "MF" }) {
            val matchesSymbol = h.symbol.equals(target, ignoreCase = true)
            val matchesSector = h.sector.equals(target, ignoreCase = true) ||
                h.sector.contains(target, ignoreCase = true) ||
                target.equals("All Equities", ignoreCase = true)
            if (matchesSymbol || matchesSector) {
                val exposure = h.currentValue
                val impact = exposure * (assumedMovePct / 100.0)
                directExposure += exposure
                contributions.add(
                    HeadlineContribution(
                        label = "${h.symbol} (${h.market})",
                        kind = "Direct Share",
                        exposureRupees = exposure,
                        impactRupees = impact,
                        note = "${formatQty(h.quantity)} shares @ ${Formatters.formatRupees(h.markPrice)}"
                    )
                )
            }
        }

        // 2. Mutual fund holdings: check dated disclosures for matching symbol/sector
        for (mf in holdings.filter { it.market == "MF" }) {
            val mfDisclosures = disclosures.filter {
                it.fundName.equals(mf.name, ignoreCase = true) ||
                    it.fundName.contains(mf.symbol, ignoreCase = true) ||
                    mf.name.contains(it.fundName, ignoreCase = true)
            }
            if (mfDisclosures.isEmpty()) {
                unknownFundValue += mf.currentValue
                unknownFunds.add(mf.name)
                continue
            }

            // Sum matching disclosed weights for this fund
            val matching = mfDisclosures.filter { d ->
                val discSector = symbolToSector[d.symbol.uppercase()] ?: ""
                d.symbol.equals(target, ignoreCase = true) ||
                    discSector.equals(target, ignoreCase = true) ||
                    discSector.contains(target, ignoreCase = true) ||
                    target.equals("Mutual Fund", ignoreCase = true) ||
                    target.equals("All Equities", ignoreCase = true)
            }
            if (matching.isNotEmpty()) {
                val totalWeightPct = matching.sumOf { it.weightPct }.coerceAtMost(100.0)
                val exposure = mf.currentValue * (totalWeightPct / 100.0)
                val impact = exposure * (assumedMovePct / 100.0)
                indirectExposure += exposure
                val labelNote = matching.joinToString(", ") {
                    "${it.symbol} ${String.format("%.2f", it.weightPct).trimEnd('0').trimEnd('.')}%" +
                        if (it.isIllustrative) " (illustrative)" else " (as of ${it.disclosureDate})"
                }
                contributions.add(
                    HeadlineContribution(
                        label = mf.name,
                        kind = "Disclosed MF Exposure",
                        exposureRupees = exposure,
                        impactRupees = impact,
                        note = "Fund value ${Formatters.formatRupees(mf.currentValue)} × $labelNote"
                    )
                )
            } else {
                // Fund has some disclosures, but none for this specific target; disclose partial coverage
                val disclosedTotalPct = mfDisclosures.sumOf { it.weightPct }.coerceAtMost(100.0)
                if (disclosedTotalPct < 95.0) {
                    val uncovered = mf.currentValue * ((100.0 - disclosedTotalPct) / 100.0)
                    unknownFundValue += uncovered
                    unknownFunds.add("${mf.name} (${String.format("%.0f", 100.0 - disclosedTotalPct)}% undisclosed)")
                }
            }
        }

        val totalKnown = directExposure + indirectExposure
        val totalImpact = totalKnown * (assumedMovePct / 100.0)
        val directionWordEn = if (assumedMovePct < 0) "fall" else "rise"
        val outcomeWordEn = if (totalImpact < 0) "estimated loss" else "estimated gain"
        val directionWordMr = if (assumedMovePct < 0) "घसरण" else "वाढ"
        val outcomeWordMr = if (totalImpact < 0) "अंदाजित तोटा" else "अंदाजित नफा"
        val absMoveStr = String.format("%.2f", abs(assumedMovePct)).trimEnd('0').trimEnd('.')

        val englishSummary = buildString {
            append("Under an assumed $absMoveStr% $directionWordEn in $target, your known exposure is ${Formatters.formatRupees(totalKnown)} ")
            append("(Direct shares: ${Formatters.formatRupees(directExposure)} + Disclosed mutual funds: ${Formatters.formatRupees(indirectExposure)}). ")
            append("This produces an $outcomeWordEn of ${Formatters.formatRupees(abs(totalImpact))}.")
            if (unknownFundValue > 0.0) {
                append(" Note: ${Formatters.formatRupees(unknownFundValue)} of mutual fund holdings lack complete disclosure coverage and are excluded rather than guessed.")
            }
        }

        val marathiSummary = buildString {
            append("$target मध्ये $absMoveStr% $directionWordMr गृहीत धरल्यास, तुमचे ज्ञात एक्सपोजर ${Formatters.formatRupees(totalKnown)} आहे ")
            append("(थेट शेअर्स: ${Formatters.formatRupees(directExposure)} + जाहीर म्युच्युअल फंड हिस्सा: ${Formatters.formatRupees(indirectExposure)}). ")
            append("यावरून $outcomeWordMr ${Formatters.formatRupees(abs(totalImpact))} इतका येतो.")
            if (unknownFundValue > 0.0) {
                append(" टीप: ${Formatters.formatRupees(unknownFundValue)} किमतीच्या म्युच्युअल फंड होल्डिंग्जचे पूर्ण प्रकटीकरण उपलब्ध नसल्याने ते अंदाजाबाहेर ठेवले आहेत.")
            }
        }

        return HeadlineImpactResult(
            headlineTitle = headlineTitle,
            source = source,
            publishedIst = publishedIst,
            targetSectorOrSymbol = target,
            assumedMovePct = assumedMovePct,
            directExposureRupees = directExposure,
            indirectExposureRupees = indirectExposure,
            totalKnownExposureRupees = totalKnown,
            unknownFundValueRupees = unknownFundValue,
            unknownFundNames = unknownFunds,
            estimatedImpactRupees = totalImpact,
            contributions = contributions.sortedByDescending { abs(it.exposureRupees) },
            englishSummary = englishSummary,
            marathiSummary = marathiSummary,
            isJudgeDemo = isJudgeDemo
        )
    }

    /**
     * Tool 4: "Set my loss limit" (exact formula from lab.py):
     * spend = min(cash, budget)
     * if shock > 0: spend = min(spend, limit * 100 / shock)
     * maxShares = floor(spend / price)
     * Example check: price=1000, cash=10000, budget=10000, drop=10%, limit=500 -> maxShares = 5.
     */
    fun calculateRiskSizing(
        symbol: String,
        unitPriceRupees: Double,
        cashRupees: Double,
        budgetRupees: Double,
        assumedDropPct: Double,
        maxLossLimitRupees: Double
    ): RiskSizingResult {
        val safePrice = unitPriceRupees.coerceAtLeast(0.01)
        val safeCash = cashRupees.coerceAtLeast(0.0)
        val safeBudget = budgetRupees.coerceAtLeast(0.0)
        val safeLimit = maxLossLimitRupees.coerceAtLeast(0.0)
        val safeDrop = assumedDropPct.coerceIn(0.0, 100.0)

        var maxSpend = min(safeCash, safeBudget)
        var binding = if (safeCash <= safeBudget) "Available cash" else "Order budget"

        if (safeDrop > 0.0) {
            val riskCappedSpend = (safeLimit * 100.0) / safeDrop
            if (riskCappedSpend < maxSpend) {
                maxSpend = riskCappedSpend
                binding = "Loss limit (${Formatters.formatRupees(safeLimit)} at ${String.format("%.1f", safeDrop)}% drop)"
            }
        }

        val maxShares = floor(maxSpend / safePrice).toInt().coerceAtLeast(0)
        val cost = maxShares * safePrice
        val estLoss = cost * (safeDrop / 100.0)

        return RiskSizingResult(
            symbol = symbol,
            unitPriceRupees = safePrice,
            cashRupees = safeCash,
            budgetRupees = safeBudget,
            assumedDropPct = safeDrop,
            maxLossLimitRupees = safeLimit,
            maxSpendRupees = maxSpend,
            maxShares = maxShares,
            estimatedCostRupees = cost,
            estimatedLossAtDropRupees = estLoss,
            bindingConstraint = binding
        )
    }

    /**
     * Tool 2 & 3: Test this buy / Compare two buys (portfolio.py & lab.py)
     */
    data class BuyImpactComparison(
        val symbol: String,
        val spendRupees: Double,
        val sharesAdded: Double,
        val currentWeightPct: Double,
        val newWeightPct: Double,
        val sectorWeightBeforePct: Double,
        val sectorWeightAfterPct: Double,
        val riskNote: String
    )

    fun evaluateBuyImpact(
        holdings: List<HoldingRecord>,
        symbol: String,
        sector: String,
        unitPrice: Double,
        spendRupees: Double
    ): BuyImpactComparison {
        val totalBefore = holdings.sumOf { it.currentValue }.coerceAtLeast(1.0)
        val totalAfter = totalBefore + spendRupees
        val existingSymVal = holdings.filter { it.symbol.equals(symbol, ignoreCase = true) }.sumOf { it.currentValue }
        val existingSecVal = holdings.filter { it.sector.equals(sector, ignoreCase = true) }.sumOf { it.currentValue }

        val wBefore = (existingSymVal / totalBefore) * 100.0
        val wAfter = ((existingSymVal + spendRupees) / totalAfter) * 100.0
        val sBefore = (existingSecVal / totalBefore) * 100.0
        val sAfter = ((existingSecVal + spendRupees) / totalAfter) * 100.0
        val shares = if (unitPrice > 0) spendRupees / unitPrice else 0.0
        val note = when {
            wAfter > 20.0 -> "High single-stock concentration (>20%)"
            sAfter > 35.0 -> "Elevated sector concentration (>35%)"
            else -> "Within balanced concentration guardrails"
        }
        return BuyImpactComparison(symbol, spendRupees, shares, wBefore, wAfter, sBefore, sAfter, note)
    }

    /**
     * Tool 5: Next SIP allocation (rebalancing towards target weights without selling)
     */
    data class SipAllocationRow(
        val symbol: String,
        val name: String,
        val currentWeightPct: Double,
        val targetWeightPct: Double,
        val gapPct: Double,
        val recommendedRupees: Double,
        val action: String
    )

    fun calculateNextSipAllocation(
        holdings: List<HoldingRecord>,
        newInvestmentRupees: Double
    ): List<SipAllocationRow> {
        val totalCurrent = holdings.sumOf { it.currentValue }.coerceAtLeast(1.0)
        val targetSum = holdings.sumOf { it.targetWeight }
        val normalizedTargets = holdings.associateWith { h ->
            if (targetSum > 0) (h.targetWeight / targetSum) * 100.0 else 100.0 / holdings.size.coerceAtLeast(1)
        }
        val shortfalls = holdings.map { h ->
            val currentPct = (h.currentValue / totalCurrent) * 100.0
            val targetPct = normalizedTargets[h] ?: 0.0
            Triple(h, currentPct, targetPct - currentPct)
        }
        val positiveGapSum = shortfalls.filter { it.third > 0 }.sumOf { it.third }
        return shortfalls.map { (h, curPct, gap) ->
            val targetPct = normalizedTargets[h] ?: 0.0
            val alloc = if (positiveGapSum > 0 && gap > 0) {
                newInvestmentRupees * (gap / positiveGapSum)
            } else 0.0
            val action = when {
                gap > 1.5 -> "Buy / Top-up"
                gap < -2.0 -> "Trim / Hold"
                else -> "Hold"
            }
            SipAllocationRow(h.symbol, h.name, curPct, targetPct, gap, alloc, action)
        }.sortedByDescending { it.recommendedRupees }
    }

    /**
     * Tool 6: SIP Pause Simulator
     */
    data class SipPauseResult(
        val monthlySipRupees: Double,
        val horizonYears: Int,
        val pauseMonths: Int,
        val expectedAnnualReturnPct: Double,
        val continuousCorpusRupees: Double,
        val pausedCorpusRupees: Double,
        val missedContributionRupees: Double,
        val compoundedGapRupees: Double
    )

    fun simulateSipPause(
        monthlySipRupees: Double,
        horizonYears: Int,
        pauseMonths: Int,
        expectedAnnualReturnPct: Double = 12.0
    ): SipPauseResult {
        val totalMonths = (horizonYears * 12).coerceIn(12, 360)
        val paused = pauseMonths.coerceIn(0, totalMonths)
        val r = (expectedAnnualReturnPct / 100.0) / 12.0
        var continuous = 0.0
        var withPause = 0.0
        for (m in 1..totalMonths) {
            continuous = (continuous + monthlySipRupees) * (1.0 + r)
            val contrib = if (m <= paused) 0.0 else monthlySipRupees
            withPause = (withPause + contrib) * (1.0 + r)
        }
        return SipPauseResult(
            monthlySipRupees = monthlySipRupees,
            horizonYears = horizonYears,
            pauseMonths = paused,
            expectedAnnualReturnPct = expectedAnnualReturnPct,
            continuousCorpusRupees = continuous,
            pausedCorpusRupees = withPause,
            missedContributionRupees = paused * monthlySipRupees,
            compoundedGapRupees = continuous - withPause
        )
    }

    /**
     * Tool 7: XIRR bisection solver (ported from lab.py) & Benchmark vs UTI Nifty 50 (120716)
     */
    fun calculateXirr(cashFlows: List<Pair<Double, Double>>): Double? {
        // Each pair is (yearsFromStart, cashFlowAmount: negative=outflow, positive=inflow)
        if (cashFlows.size < 2) return null
        val hasNeg = cashFlows.any { it.second < 0 }
        val hasPos = cashFlows.any { it.second > 0 }
        if (!hasNeg || !hasPos) return null

        fun npv(rate: Double): Double = cashFlows.sumOf { (t, cf) ->
            cf / (1.0 + rate).pow(t)
        }

        var low = -0.95
        var high = 5.0
        var npvLow = npv(low)
        val npvHigh = npv(high)
        if (npvLow * npvHigh > 0) return null

        repeat(80) {
            val mid = (low + high) / 2.0
            val npvMid = npv(mid)
            if (abs(npvMid) < 1e-6) return mid * 100.0
            if (npvLow * npvMid < 0) {
                high = mid
            } else {
                low = mid
                npvLow = npvMid
            }
        }
        return ((low + high) / 2.0) * 100.0
    }

    data class BenchmarkResult(
        val portfolioInvested: Double,
        val portfolioValue: Double,
        val portfolioXirrPct: Double,
        val benchmarkName: String,
        val benchmarkValue: Double,
        val benchmarkXirrPct: Double,
        val excessRupees: Double
    )

    fun evaluateSipBenchmark(installments: List<SipInstallment>): BenchmarkResult {
        if (installments.isEmpty()) {
            return BenchmarkResult(0.0, 0.0, 0.0, "UTI Nifty 50 Index Direct (120716)", 0.0, 0.0, 0.0)
        }
        val invested = installments.sumOf { it.amountRupees }
        val endNavMap = DemoSeedData.demoSipSpecs.associate { it.amfiCode to it.endNav }
        val currentValue = installments.sumOf { inst ->
            inst.units * (endNavMap[inst.fundCode] ?: inst.nav)
        }

        // Simulate same rupee cash flows into UTI Nifty 50 Index Fund (120716): NAV 104 -> 171.60 over 60 months
        val byMonth = installments.groupBy { it.date }.toSortedMap()
        val dates = byMonth.keys.toList()
        var benchUnits = 0.0
        val portFlows = mutableListOf<Pair<Double, Double>>()
        val benchFlows = mutableListOf<Pair<Double, Double>>()

        dates.forEachIndexed { idx, d ->
            val monthAmt = byMonth[d]?.sumOf { it.amountRupees } ?: 0.0
            val progress = idx.toDouble() / max(1, dates.size - 1).toDouble()
            val benchNav = (104.0 + (171.60 - 104.0) * progress) * (1.0 + 0.035 * sin(idx * 0.42))
            benchUnits += monthAmt / benchNav
            val tYears = idx / 12.0
            portFlows.add(tYears to -monthAmt)
            benchFlows.add(tYears to -monthAmt)
        }
        val endYears = dates.size / 12.0
        val benchValue = benchUnits * 171.60
        portFlows.add(endYears to currentValue)
        benchFlows.add(endYears to benchValue)

        val portXirr = calculateXirr(portFlows) ?: 0.0
        val benchXirr = calculateXirr(benchFlows) ?: 0.0

        return BenchmarkResult(
            portfolioInvested = invested,
            portfolioValue = currentValue,
            portfolioXirrPct = portXirr,
            benchmarkName = "UTI Nifty 50 Index Direct (120716)",
            benchmarkValue = benchValue,
            benchmarkXirrPct = benchXirr,
            excessRupees = currentValue - benchValue
        )
    }

    /**
     * Tool 8: Goal Withdrawal Planner (sells largest holdings first)
     */
    data class WithdrawalStep(
        val symbol: String,
        val name: String,
        val sellRupees: Double,
        val unitsToSell: Double,
        val remainingRupees: Double
    )

    fun planGoalWithdrawal(holdings: List<HoldingRecord>, targetRupees: Double): List<WithdrawalStep> {
        var remainingNeed = targetRupees.coerceAtLeast(0.0)
        val steps = mutableListOf<WithdrawalStep>()
        for (h in holdings.sortedByDescending { it.currentValue }) {
            if (remainingNeed <= 0.0) break
            val take = min(h.currentValue, remainingNeed)
            val units = if (h.markPrice > 0) take / h.markPrice else 0.0
            steps.add(
                WithdrawalStep(
                    symbol = h.symbol,
                    name = h.name,
                    sellRupees = take,
                    unitsToSell = units,
                    remainingRupees = (h.currentValue - take).coerceAtLeast(0.0)
                )
            )
            remainingNeed -= take
        }
        return steps
    }

    /**
     * Tool 12 & Signal Atlas ("Which stock qualifies and why?" from research.py)
     * Rules:
     * 1. Positive 5-session move
     * 2. Close above 20-session SMA
     * 3. Positive median 5-session follow-through across >= 5 historical periods
     * 4. Win rate > 50%
     * 5. Optional High Volume filter: Relative Volume >= 1.5x 20-session average
     */
    fun evaluateSignalAtlas(
        priceHistories: Map<String, List<CandlePoint>>,
        requireHighVolume: Boolean
    ): List<SignalAtlasRow> {
        return DemoSeedData.builtinStocks.mapNotNull { entry ->
            val candles = priceHistories[entry.symbol] ?: buildDeterministicCandles(entry, 65)
            if (candles.size < 30) return@mapNotNull null

            val closes = candles.map { it.close }
            val vols = candles.map { it.volume.toDouble() }
            val last = closes.last()
            val prev5 = closes[closes.size - 6]
            val fiveDayRet = ((last - prev5) / prev5) * 100.0

            val sma20 = closes.takeLast(20).average()
            val aboveSma = last > sma20

            val avgVol20 = vols.dropLast(1).takeLast(20).average().coerceAtLeast(1.0)
            val rvol = vols.last() / avgVol20

            // Compute historical 5-session follow-through whenever close > trailing 20 SMA
            val followThroughs = mutableListOf<Double>()
            for (i in 20 until closes.size - 5) {
                val trailingSma = closes.subList(i - 20, i).average()
                if (closes[i] > trailingSma && closes[i] > closes[i - 5]) {
                    val fwd = ((closes[i + 5] - closes[i]) / closes[i]) * 100.0
                    followThroughs.add(fwd)
                }
            }
            val sampleSize = followThroughs.size
            val sortedFwd = followThroughs.sorted()
            val medianFwd = if (sortedFwd.isEmpty()) 0.0 else sortedFwd[sortedFwd.size / 2]
            val winRate = if (sampleSize == 0) 0.0 else (followThroughs.count { it > 0.0 } * 100.0) / sampleSize

            val fails = mutableListOf<String>()
            if (fiveDayRet <= 0.0) fails.add("5-session return ${Formatters.formatPct(fiveDayRet)}")
            if (!aboveSma) fails.add("Below 20-SMA (${Formatters.formatRupees(sma20)})")
            if (sampleSize < 5) fails.add("Sample size $sampleSize < 5")
            if (medianFwd <= 0.0) fails.add("Median 5d follow-through ${Formatters.formatPct(medianFwd)}")
            if (winRate <= 50.0) fails.add("Win rate ${String.format("%.0f", winRate)}% ≤ 50%")
            if (requireHighVolume && rvol < 1.5) fails.add("Rel. volume ${String.format("%.2f", rvol)}x < 1.5x")

            val qualifies = fails.isEmpty()
            val reason = if (qualifies) {
                "Qualifies: +5d momentum, above 20-SMA, ${String.format("%.0f", winRate)}% win rate (n=$sampleSize), ${String.format("%.2f", rvol)}x vol."
            } else {
                "Missed: ${fails.joinToString(" • ")}"
            }

            SignalAtlasRow(
                symbol = entry.symbol,
                name = entry.name,
                market = entry.market,
                sector = entry.sector,
                closePrice = last,
                fiveDayReturnPct = fiveDayRet,
                aboveSma20 = aboveSma,
                medianFollowThroughPct = medianFwd,
                winRatePct = winRate,
                sampleSize = sampleSize,
                relativeVolume = rvol,
                qualifies = qualifies,
                reason = reason
            )
        }.sortedWith(compareByDescending<SignalAtlasRow> { it.qualifies }.thenByDescending { it.fiveDayReturnPct })
    }

    /**
     * Deterministic replay candle generator for offline/demo mode and Signal Atlas demo switch.
     */
    fun buildDeterministicCandles(entry: StockDirectoryEntry, sessions: Int = 65): List<CandlePoint> {
        val idx = DemoSeedData.builtinStocks.indexOfFirst { it.symbol == entry.symbol }.coerceAtLeast(0)
        val list = mutableListOf<CandlePoint>()
        val base = entry.baselinePrice
        val drift = if (idx % 3 == 0) 0.0022 else if (idx % 3 == 1) 0.0009 else -0.0004
        for (d in 1..sessions) {
            val trend = 1.0 + drift * (d - sessions) + 0.028 * sin(d / 3.1 + idx) + 0.014 * sin(d * 0.77 + idx * 0.5)
            val close = (base * trend).coerceAtLeast(10.0)
            val prev = list.lastOrNull()?.close ?: (close * 0.995)
            val high = max(prev, close) * (1.0 + 0.008 + 0.004 * abs(sin(d.toDouble() + idx)))
            val low = min(prev, close) * (1.0 - 0.007 - 0.003 * abs(sin(d * 1.3 + idx)))
            val baseVol = 1_200_000L + (idx * 180_000L)
            val volBoost = if (d == sessions && idx % 4 == 0) 1.85 else (0.85 + 0.35 * abs(sin(d * 0.9 + idx)))
            val volume = (baseVol * volBoost).roundToLong()
            list.add(CandlePoint("D$d", prev, high, low, close, volume))
        }
        return list
    }

    /**
     * Portfolio Replay Engine (ported from replay.py):
     * Compares Original vs Revised portfolio weights over 30 sessions from equal starting equity.
     */
    fun runPortfolioReplay(
        holdings: List<HoldingRecord>,
        trimSymbol: String,
        trimPct: Double,
        addSymbol: String
    ): PortfolioReplayResult {
        val startingEquity = holdings.sumOf { it.currentValue }.coerceAtLeast(100_000.0)
        val origWeights = holdings.associate { it.symbol to (it.currentValue / startingEquity) }.toMutableMap()
        val revisedWeights = origWeights.toMutableMap()

        val currentTrim = revisedWeights[trimSymbol] ?: 0.0
        val shift = currentTrim * (trimPct.coerceIn(0.0, 100.0) / 100.0)
        revisedWeights[trimSymbol] = (currentTrim - shift).coerceAtLeast(0.0)
        revisedWeights[addSymbol] = (revisedWeights[addSymbol] ?: 0.0) + shift

        val curve = mutableListOf<ReplayPoint>()
        var origEq = startingEquity
        var revEq = startingEquity

        val symRet = mutableMapOf<String, Double>()
        for (step in 1..30) {
            var origDailyRet = 0.0
            var revDailyRet = 0.0
            val allSyms = (origWeights.keys + revisedWeights.keys).distinct()
            for ((idx, sym) in allSyms.withIndex()) {
                val r = 0.0018 + 0.0085 * sin(step * 0.48 + idx * 1.1)
                origDailyRet += (origWeights[sym] ?: 0.0) * r
                revDailyRet += (revisedWeights[sym] ?: 0.0) * r
                symRet[sym] = (symRet[sym] ?: 0.0) + ((revisedWeights[sym] ?: 0.0) - (origWeights[sym] ?: 0.0)) * r * startingEquity
            }
            origEq *= (1.0 + origDailyRet)
            revEq *= (1.0 + revDailyRet)
            curve.add(ReplayPoint("Session $step", origEq, revEq))
        }

        val csv = buildString {
            appendLine("session,original_equity_inr,revised_equity_inr,diff_inr")
            curve.forEach { p ->
                appendLine("${p.date},${String.format("%.2f", p.originalEquity)},${String.format("%.2f", p.revisedEquity)},${String.format("%.2f", p.revisedEquity - p.originalEquity)}")
            }
        }

        val attribution = symRet.entries
            .filter { abs(it.value) > 1.0 }
            .sortedByDescending { abs(it.value) }
            .map { it.key to it.value }

        return PortfolioReplayResult(
            startingEquity = startingEquity,
            originalFinalEquity = origEq,
            revisedFinalEquity = revEq,
            differenceRupees = revEq - origEq,
            curve = curve,
            attribution = attribution,
            csvExport = csv
        )
    }

    /**
     * Fund X-Ray Overlap Engine (ported from xray.py)
     * Explicitly reports unknown/undisclosed weights instead of fabricating 100% coverage.
     */
    fun compareFundsXRay(fundA: MutualFundScheme, fundB: MutualFundScheme): FundXRayComparison {
        val common = fundA.topHoldings.keys.intersect(fundB.topHoldings.keys)
        val rows = common.map { sym ->
            Triple(sym, fundA.topHoldings[sym] ?: 0.0, fundB.topHoldings[sym] ?: 0.0)
        }.sortedByDescending { min(it.second, it.third) }

        val overlap = rows.sumOf { min(it.second, it.third) }
        val knownA = fundA.topHoldings.values.sum()
        val knownB = fundB.topHoldings.values.sum()
        val noteA = "Disclosed top holdings cover ${String.format("%.1f", knownA)}%; remaining ${String.format("%.1f", (100.0 - knownA).coerceAtLeast(0.0))}% unknown until full factsheet CSV import."
        val noteB = "Disclosed top holdings cover ${String.format("%.1f", knownB)}%; remaining ${String.format("%.1f", (100.0 - knownB).coerceAtLeast(0.0))}% unknown until full factsheet CSV import."

        return FundXRayComparison(fundA, fundB, rows, overlap, noteA, noteB)
    }

    /**
     * CSV Import Parser & Validator (ported from scenarios.py / xray.py)
     * Holdings CSV format: market,symbol,name,sector,quantity,average_price,mark_price,as_of
     * Disclosures CSV format: fund,symbol,weight_pct,disclosure_date
     */
    fun parseCsv(kind: String, rawCsv: String): CsvImportPreview {
        val lines = rawCsv.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) {
            return CsvImportPreview(kind, rowErrors = listOf("CSV input is empty."))
        }
        val errors = mutableListOf<String>()
        val holdings = mutableListOf<HoldingRecord>()
        val disclosures = mutableListOf<FundDisclosureRecord>()

        val startIdx = if (lines.first().lowercase().contains("symbol") || lines.first().lowercase().contains("fund")) 1 else 0

        for (idx in startIdx until lines.size) {
            val cols = lines[idx].split(",").map { it.trim() }
            val lineNum = idx + 1
            if (kind == "holdings") {
                if (cols.size < 7) {
                    errors.add("Row $lineNum: expected at least 7 columns (market,symbol,name,sector,quantity,average_price,mark_price[,as_of]).")
                    continue
                }
                val market = cols[0].uppercase()
                if (market !in listOf("NSE", "BSE", "MF")) {
                    errors.add("Row $lineNum: invalid market '$market' (must be NSE, BSE, or MF).")
                    continue
                }
                val symbol = cols[1].uppercase()
                val name = cols[2].ifBlank { symbol }
                val sector = cols[3].ifBlank { if (market == "MF") "Mutual Fund" else "Equity" }
                val qty = cols[4].toDoubleOrNull()
                val avg = cols[5].toDoubleOrNull()
                val mark = cols[6].toDoubleOrNull()
                val asOf = cols.getOrNull(7)?.takeIf { it.isNotBlank() } ?: "2026-12-06"
                if (qty == null || qty <= 0 || avg == null || avg <= 0 || mark == null || mark <= 0) {
                    errors.add("Row $lineNum: quantity, average_price, and mark_price must be positive numbers.")
                    continue
                }
                holdings.add(
                    HoldingRecord(
                        id = "csv_${market.lowercase()}_${symbol.lowercase()}_$lineNum",
                        market = market,
                        symbol = symbol,
                        name = name,
                        sector = sector,
                        quantity = qty,
                        averagePrice = avg,
                        markPrice = mark,
                        asOf = asOf
                    )
                )
            } else {
                if (cols.size < 3) {
                    errors.add("Row $lineNum: expected at least 3 columns (fund,symbol,weight_pct[,disclosure_date]).")
                    continue
                }
                val fund = cols[0]
                val symbol = cols[1].uppercase()
                val weight = cols[2].toDoubleOrNull()
                val date = cols.getOrNull(3)?.takeIf { it.isNotBlank() } ?: "2026-11-30"
                if (fund.isBlank() || symbol.isBlank() || weight == null || weight <= 0.0 || weight > 100.0) {
                    errors.add("Row $lineNum: valid fund, symbol, and weight_pct (0–100) are required.")
                    continue
                }
                disclosures.add(
                    FundDisclosureRecord(
                        id = "csv_disc_${symbol.lowercase()}_$lineNum",
                        fundName = fund,
                        symbol = symbol,
                        weightPct = weight,
                        disclosureDate = date
                    )
                )
            }
        }
        return CsvImportPreview(kind, holdings, disclosures, errors)
    }

    private fun formatQty(q: Double): String {
        return if (abs(q - q.roundToLong().toDouble()) < 1e-4) {
            q.roundToLong().toString()
        } else {
            String.format("%.2f", q)
        }
    }
}
