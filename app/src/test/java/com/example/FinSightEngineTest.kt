package com.example

import com.example.core.Formatters
import com.example.data.SensexFreshnessResolver
import com.example.domain.DataStatus
import com.example.domain.DemoSeedData
import com.example.domain.HeadlineAndLabEngine
import com.example.domain.MarketQuote
import com.example.domain.PaperAccountSnapshot
import com.example.domain.WalletAndTaxEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FinSightEngineTest {

    @Test
    fun judgeDemoHeadline_5PercentAnd3PercentFall_producesExactRupeeImpact() {
        val res5 = HeadlineAndLabEngine.evaluateHeadlineImpact(
            headlineTitle = DemoSeedData.judgeDemoArticle.title,
            source = DemoSeedData.judgeDemoArticle.publisher,
            publishedIst = DemoSeedData.judgeDemoArticle.publishedIst,
            targetSectorOrSymbol = "RELIANCE",
            assumedMovePct = -5.0,
            holdings = DemoSeedData.judgeDemoHoldings,
            disclosures = DemoSeedData.judgeDemoDisclosures,
            isJudgeDemo = true
        )
        assertEquals(20_000.0, res5.directExposureRupees, 0.01)
        assertEquals(5_000.0, res5.indirectExposureRupees, 0.01)
        assertEquals(25_000.0, res5.totalKnownExposureRupees, 0.01)
        assertEquals(-1_250.0, res5.estimatedImpactRupees, 0.01)
        assertTrue(res5.englishSummary.contains("₹1,250"))
        assertTrue(res5.marathiSummary.contains("₹1,250"))

        val res3 = HeadlineAndLabEngine.evaluateHeadlineImpact(
            headlineTitle = DemoSeedData.judgeDemoArticle.title,
            source = DemoSeedData.judgeDemoArticle.publisher,
            publishedIst = DemoSeedData.judgeDemoArticle.publishedIst,
            targetSectorOrSymbol = "RELIANCE",
            assumedMovePct = -3.0,
            holdings = DemoSeedData.judgeDemoHoldings,
            disclosures = DemoSeedData.judgeDemoDisclosures,
            isJudgeDemo = true
        )
        assertEquals(25_000.0, res3.totalKnownExposureRupees, 0.01)
        assertEquals(-750.0, res3.estimatedImpactRupees, 0.01)
        assertTrue(res3.englishSummary.contains("₹750"))
        assertTrue(res3.marathiSummary.contains("₹750"))
    }

    @Test
    fun riskSizing_1000SharePrice_10000CashBudget_10PctDrop_500Limit_returns5Shares() {
        val sizing = HeadlineAndLabEngine.calculateRiskSizing(
            symbol = "RELIANCE",
            unitPriceRupees = 1000.0,
            cashRupees = 10_000.0,
            budgetRupees = 10_000.0,
            assumedDropPct = 10.0,
            maxLossLimitRupees = 500.0
        )
        assertEquals(5, sizing.maxShares)
        assertEquals(5_000.0, sizing.estimatedCostRupees, 0.01)
        assertEquals(500.0, sizing.estimatedLossAtDropRupees, 0.01)
    }

    @Test
    fun razorpayTestCallback_duplicateCreditsOnce_andUncapturedDoesNotCredit() {
        val initial = PaperAccountSnapshot()
        val secret = "test_secret_123"
        val orderId = "order_abc"
        val paymentId = "pay_xyz"
        val sig = WalletAndTaxEngine.computeHmacSha256Hex("$orderId|$paymentId", secret)

        // Failed / uncaptured payment MUST NOT credit wallet
        val failed = WalletAndTaxEngine.verifyAndCreditRazorpayTest(
            state = initial,
            callback = WalletAndTaxEngine.RazorpayTestCallback(
                orderId = orderId,
                paymentId = paymentId,
                signatureHex = sig,
                status = "failed",
                currency = "INR",
                amountPaise = 250_000L,
                expectedAmountPaise = 250_000L,
                ownerUid = "u1",
                expectedOwnerUid = "u1"
            ),
            testSecret = secret
        )
        assertTrue(failed.isFailure)

        // Valid captured callback credits once
        val validCb = WalletAndTaxEngine.RazorpayTestCallback(
            orderId = orderId,
            paymentId = paymentId,
            signatureHex = sig,
            status = "captured",
            currency = "INR",
            amountPaise = 250_000L,
            expectedAmountPaise = 250_000L,
            ownerUid = "u1",
            expectedOwnerUid = "u1"
        )
        val first = WalletAndTaxEngine.verifyAndCreditRazorpayTest(initial, validCb, secret).getOrThrow().first
        assertEquals(10_250_000L, first.cashPaise)
        assertEquals(10_250_000L, first.contributedPaise)

        // Duplicate callback with same order/payment MUST NOT double-credit
        val second = WalletAndTaxEngine.verifyAndCreditRazorpayTest(first, validCb, secret).getOrThrow().first
        assertEquals(10_250_000L, second.cashPaise)
        assertEquals(1, second.walletFlows.size)
    }

    @Test
    fun paperTrading_blocksInsufficientCashAndUnits_andReconcilesToZero() {
        val initial = PaperAccountSnapshot() // ₹1,00,000 = 10_000_000 paise
        // Trying to buy 1000 RELIANCE (> ₹1,00,000) must fail without negative balance
        val overBuy = WalletAndTaxEngine.executePaperTrade(initial, "tok_over", "RELIANCE", "BUY", 1000L)
        assertTrue(overBuy.isFailure)

        // Trying to sell unowned shares must fail
        val overSell = WalletAndTaxEngine.executePaperTrade(initial, "tok_sell0", "RELIANCE", "SELL", 1L)
        assertTrue(overSell.isFailure)

        // Valid BUY then advance day then partial SELL + withdrawal
        val bought = WalletAndTaxEngine.executePaperTrade(initial, "tok_buy1", "RELIANCE", "BUY", 4L).getOrThrow().first
        // Duplicate token must not buy twice
        val boughtDup = WalletAndTaxEngine.executePaperTrade(bought, "tok_buy1", "RELIANCE", "BUY", 4L).getOrThrow().first
        assertEquals(bought.cashPaise, boughtDup.cashPaise)
        assertEquals(4L, boughtDup.holdings["RELIANCE"]?.qty)

        val advanced = WalletAndTaxEngine.advanceReplayDay(boughtDup, 5)
        val sold = WalletAndTaxEngine.executePaperTrade(advanced, "tok_sell1", "RELIANCE", "SELL", 2L).getOrThrow().first
        val realizedBeforeWithdraw = sold.realizedPaise

        // Withdrawal changes cash & contributed capital equally without changing realized trading profit
        val withdrawn = WalletAndTaxEngine.applyWalletFlow(sold, "wd_01", 100_000L, "withdraw").getOrThrow().first
        assertEquals(sold.cashPaise - 100_000L, withdrawn.cashPaise)
        assertEquals(sold.contributedPaise - 100_000L, withdrawn.contributedPaise)
        assertEquals(realizedBeforeWithdraw, withdrawn.realizedPaise)

        // Balance sheet MUST reconcile to exact 0 paise difference
        val bs = WalletAndTaxEngine.computeBalanceSheet(withdrawn)
        assertEquals(0L, bs.reconciliationDiffPaise)
    }

    @Test
    fun sensexFreshness_olderQuoteCannotOverwriteNewerObservation() {
        val newerGroww = MarketQuote(
            symbol = "SENSEX",
            displayName = "SENSEX",
            market = "BSE",
            price = 81_900.50,
            previousClose = 81_400.0,
            change = 500.50,
            changePct = 0.61,
            source = "Groww BSE Live",
            exchangeTimestampMillis = 1796560000000L,
            status = DataStatus.LIVE
        )
        val olderYahoo = newerGroww.copy(
            price = 81_200.0,
            source = "Yahoo Finance",
            exchangeTimestampMillis = 1796550000000L
        )
        val winner = SensexFreshnessResolver.selectNewest(newerGroww, listOf(olderYahoo))
        assertEquals("Groww BSE Live", winner?.source)
        assertEquals(81_900.50, winner?.price ?: 0.0, 0.001)
    }

    @Test
    fun salaryTaxCalculator_fy2526_newRegimeRebateAndSlabsMatchSpec() {
        // ₹12,75,000 gross salary -> ₹75,000 std deduction -> ₹12,00,000 taxable -> ₹0 New Regime tax!
        val rebateCase = WalletAndTaxEngine.calculateSalaryTax(1_275_000L, 0L)
        assertEquals(1_200_000L, rebateCase.newTaxableIncome)
        assertEquals(0L, rebateCase.newTotalTax)
        assertEquals("New Regime", rebateCase.recommendedRegime)

        // Indian formatting check
        assertEquals("₹1,00,000.00", Formatters.formatPaise(10_000_000L))
        assertEquals("\u2212₹1,250", Formatters.formatRupees(-1250.0))
    }

    @Test
    fun demoPortfolio_preservesExact7StocksAnd5SipsAndXRayReportsUnknowns() {
        assertEquals(42, DemoSeedData.demoEquityLots.size)
        assertEquals(300, DemoSeedData.demoSipInstallments.size)
        assertEquals(12, DemoSeedData.demoPortfolioHoldings.size)

        val xray = HeadlineAndLabEngine.compareFundsXRay(
            DemoSeedData.archivedMutualFunds[0],
            DemoSeedData.archivedMutualFunds[3]
        )
        assertTrue(xray.overlapPct > 0.0)
        assertTrue(xray.unknownWeightNoteA.contains("unknown", ignoreCase = true))
        assertFalse(HeadlineAndLabEngine.evaluateSignalAtlas(emptyMap(), false).isEmpty())
    }
}
