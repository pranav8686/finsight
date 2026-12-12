package com.example.domain

import com.example.core.Formatters
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

object WalletAndTaxEngine {

    /**
     * Executes an atomic, idempotent paper BUY or SELL order in integer paise.
     * - Duplicate token returns existing state without re-executing.
     * - Insufficient cash (BUY) or insufficient units (SELL) fails cleanly with zero mutation.
     * - Preserves integer cost-basis release on SELL.
     */
    fun executePaperTrade(
        state: PaperAccountSnapshot,
        token: String,
        symbol: String,
        side: String,
        qty: Long,
        pricePaise: Long = DemoSeedData.studioPricePaise(symbol, state.day)
    ): Result<Pair<PaperAccountSnapshot, PaperTradeReceipt>> {
        val cleanToken = token.trim()
        if (cleanToken.isBlank()) return Result.failure(IllegalArgumentException("Order token is required."))
        if (qty <= 0L) return Result.failure(IllegalArgumentException("Quantity must be greater than zero."))
        if (pricePaise <= 0L) return Result.failure(IllegalArgumentException("Price must be positive."))

        // Idempotency check: same token must NEVER execute twice
        state.trades.firstOrNull { it.token == cleanToken }?.let { existing ->
            return Result.success(state to existing)
        }

        val upperSide = side.uppercase()
        val upperSymbol = symbol.uppercase()
        val orderValuePaise = qty * pricePaise
        val currentPos = state.holdings[upperSymbol] ?: PaperPosition(upperSymbol, 0L, 0L)

        var newCash = state.cashPaise
        var newRealized = state.realizedPaise
        val newHoldings = state.holdings.toMutableMap()

        when (upperSide) {
            "BUY" -> {
                if (orderValuePaise > state.cashPaise) {
                    return Result.failure(
                        IllegalStateException(
                            "Insufficient paper cash: need ${Formatters.formatPaise(orderValuePaise)}, available ${Formatters.formatPaise(state.cashPaise)}."
                        )
                    )
                }
                newCash -= orderValuePaise
                newHoldings[upperSymbol] = PaperPosition(
                    symbol = upperSymbol,
                    qty = currentPos.qty + qty,
                    costPaise = currentPos.costPaise + orderValuePaise
                )
            }
            "SELL" -> {
                if (qty > currentPos.qty) {
                    return Result.failure(
                        IllegalStateException(
                            "Insufficient units of $upperSymbol: trying to sell $qty, holding ${currentPos.qty}."
                        )
                    )
                }
                // Integer cost-basis release matching studio.py
                val releasedCost = if (qty == currentPos.qty) {
                    currentPos.costPaise
                } else {
                    (currentPos.costPaise * qty) / currentPos.qty
                }
                val tradeRealized = orderValuePaise - releasedCost
                newCash += orderValuePaise
                newRealized += tradeRealized
                val remQty = currentPos.qty - qty
                val remCost = (currentPos.costPaise - releasedCost).coerceAtLeast(0L)
                if (remQty == 0L) {
                    newHoldings.remove(upperSymbol)
                } else {
                    newHoldings[upperSymbol] = PaperPosition(upperSymbol, remQty, remCost)
                }
            }
            else -> return Result.failure(IllegalArgumentException("Side must be BUY or SELL."))
        }

        val receipt = PaperTradeReceipt(
            token = cleanToken,
            day = state.day,
            symbol = upperSymbol,
            side = upperSide,
            qty = qty,
            pricePaise = pricePaise,
            cashAfterPaise = newCash,
            realizedPaise = newRealized,
            timestampIst = Formatters.formatIstShortTime(System.currentTimeMillis())
        )

        val updated = state.copy(
            cashPaise = newCash,
            realizedPaise = newRealized,
            lastLedgerRef = cleanToken,
            holdings = newHoldings,
            trades = listOf(receipt) + state.trades
        )
        return Result.success(updated to receipt)
    }

    /**
     * Executes an atomic, idempotent paper deposit or withdrawal in integer paise.
     * - Deposit/withdrawal changes cashPaise AND contributedPaise equally, NEVER altering realizedPaise.
     * - Duplicate reference token returns existing state without double-crediting or double-debiting.
     * - Withdrawal exceeding available cash is rejected cleanly.
     */
    fun applyWalletFlow(
        state: PaperAccountSnapshot,
        reference: String,
        amountPaise: Long,
        kind: String, // "deposit", "withdraw", "razorpay_test"
        paymentId: String = "",
        orderId: String = ""
    ): Result<Pair<PaperAccountSnapshot, WalletFlowRecord>> {
        val cleanRef = reference.trim()
        if (cleanRef.isBlank()) return Result.failure(IllegalArgumentException("Reference token is required."))
        if (amountPaise == 0L) return Result.failure(IllegalArgumentException("Amount must be non-zero."))

        // Idempotency check: duplicate callback/reference credits or debits at most once
        state.walletFlows.firstOrNull { it.reference == cleanRef }?.let { existing ->
            return Result.success(state to existing)
        }

        val signedAmount = when (kind) {
            "withdraw" -> -abs(amountPaise)
            "deposit", "razorpay_test" -> abs(amountPaise)
            else -> return Result.failure(IllegalArgumentException("Invalid flow kind: $kind"))
        }

        val newCash = state.cashPaise + signedAmount
        if (newCash < 0L) {
            return Result.failure(
                IllegalStateException(
                    "Insufficient paper cash for withdrawal: requested ${Formatters.formatPaise(abs(signedAmount))}, available ${Formatters.formatPaise(state.cashPaise)}."
                )
            )
        }
        val newContributed = state.contributedPaise + signedAmount

        val flow = WalletFlowRecord(
            reference = cleanRef,
            amountPaise = signedAmount,
            kind = kind,
            balanceAfterPaise = newCash,
            paymentId = paymentId,
            orderId = orderId,
            timestampIst = Formatters.formatIstShortTime(System.currentTimeMillis())
        )

        val updated = state.copy(
            cashPaise = newCash,
            contributedPaise = newContributed,
            // Notice: realizedPaise is strictly unchanged by deposits or withdrawals!
            realizedPaise = state.realizedPaise,
            lastLedgerRef = cleanRef,
            walletFlows = listOf(flow) + state.walletFlows
        )
        return Result.success(updated to flow)
    }

    /**
     * Razorpay TEST MODE Verification (ported from finance.py):
     * Verifies HMAC-SHA256(orderId + "|" + paymentId, secret), captured status, INR currency,
     * exact amount match, and ownership before crediting via idempotent reference.
     */
    data class RazorpayTestCallback(
        val orderId: String,
        val paymentId: String,
        val signatureHex: String,
        val status: String, // must be "captured"
        val currency: String, // must be "INR"
        val amountPaise: Long,
        val expectedAmountPaise: Long,
        val ownerUid: String,
        val expectedOwnerUid: String
    )

    fun computeHmacSha256Hex(payload: String, secret: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        return mac.doFinal(payload.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    fun verifyAndCreditRazorpayTest(
        state: PaperAccountSnapshot,
        callback: RazorpayTestCallback,
        testSecret: String
    ): Result<Pair<PaperAccountSnapshot, WalletFlowRecord>> {
        if (testSecret.isBlank()) {
            return Result.failure(IllegalStateException("Razorpay TEST MODE secret is not configured."))
        }
        if (callback.status.lowercase() != "captured") {
            return Result.failure(IllegalStateException("Payment status is '${callback.status}', not 'captured'. Wallet not credited."))
        }
        if (callback.currency.uppercase() != "INR") {
            return Result.failure(IllegalStateException("Payment currency '${callback.currency}' is not INR."))
        }
        if (callback.amountPaise <= 0L || callback.amountPaise != callback.expectedAmountPaise) {
            return Result.failure(IllegalStateException("Payment amount mismatch."))
        }
        if (callback.ownerUid != callback.expectedOwnerUid) {
            return Result.failure(IllegalStateException("Payment ownership mismatch."))
        }
        val expectedSig = computeHmacSha256Hex("${callback.orderId}|${callback.paymentId}", testSecret)
        if (!constantTimeEquals(expectedSig, callback.signatureHex)) {
            return Result.failure(IllegalStateException("Invalid Razorpay HMAC-SHA256 signature."))
        }
        return applyWalletFlow(
            state = state,
            reference = "rzp_${callback.orderId}_${callback.paymentId}",
            amountPaise = callback.amountPaise,
            kind = "razorpay_test",
            paymentId = callback.paymentId,
            orderId = callback.orderId
        )
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) {
            diff = diff or (a[i].code xor b[i].code)
        }
        return diff == 0
    }

    /**
     * Reconciled Balance Sheet (ported from studio.py & finance.py):
     * equity = cash + holdingsMarketValue
     * unrealized = holdingsMarketValue - holdingsCost
     * reconciliationDiff = equity - contributed - realized - unrealized == 0L
     */
    fun computeBalanceSheet(state: PaperAccountSnapshot): BalanceSheetSummary {
        var holdingsMarket = 0L
        var holdingsCost = 0L
        state.holdings.values.forEach { pos ->
            val markPrice = DemoSeedData.studioPricePaise(pos.symbol, state.day)
            holdingsMarket += pos.qty * markPrice
            holdingsCost += pos.costPaise
        }
        val equity = state.cashPaise + holdingsMarket
        val unrealized = holdingsMarket - holdingsCost
        val diff = equity - state.contributedPaise - state.realizedPaise - unrealized
        return BalanceSheetSummary(
            cashPaise = state.cashPaise,
            holdingsValuePaise = holdingsMarket,
            totalEquityPaise = equity,
            contributedPaise = state.contributedPaise,
            realizedPaise = state.realizedPaise,
            unrealizedPaise = unrealized,
            reconciliationDiffPaise = diff
        )
    }

    /**
     * Advance replay day (12..365) and check triggered price alerts.
     */
    fun advanceReplayDay(state: PaperAccountSnapshot, steps: Int = 1): PaperAccountSnapshot {
        val nextDay = (state.day + steps).coerceIn(12, 365)
        val updatedAlerts = state.alerts.map { alert ->
            if (alert.triggeredDay > 0) alert
            else {
                val p = DemoSeedData.studioPricePaise(alert.symbol, nextDay)
                val hit = (alert.direction == "above" && p >= alert.targetPaise) ||
                    (alert.direction == "below" && p <= alert.targetPaise)
                if (hit) alert.copy(triggeredDay = nextDay) else alert
            }
        }
        return state.copy(day = nextDay, alerts = updatedAlerts)
    }

    /**
     * FY 2025–26 / AY 2026–27 Old vs New Salary Tax Calculator (exact port of finance.py)
     * Scope: Resident salaried individuals under age 60, gross salary up to ₹50,00,000.
     * - Old regime: ₹50,000 std ded, chapter VI-A deductions allowed, slabs 2.5L(5%), 5L(+15%), 10L(+10%), 87A rebate up to ₹5,00,000.
     * - New regime: ₹75,000 std ded, deductions ignored, slabs every ₹4L up to ₹24L (+5% each), 87A rebate up to ₹12,00,000 with marginal relief.
     * - 4% Health & Education Cess + rounding to nearest ₹10.
     * - Separate Trading Profit Tax Reserve scenario.
     */
    fun calculateSalaryTax(
        grossSalaryRupees: Long,
        oldRegimeDeductionsRupees: Long,
        realizedTradingProfitRupees: Long = 0L,
        tradingReserveRatePct: Double = 20.0
    ): TaxCalculationResult {
        val gross = grossSalaryRupees.coerceIn(0L, 5_000_000L)
        val oldStd = min(gross, 50_000L)
        val oldDed = oldRegimeDeductionsRupees.coerceIn(0L, (gross - oldStd).coerceAtLeast(0L))
        val oldTaxable = (gross - oldStd - oldDed).coerceAtLeast(0L)

        val oldSlab =
            max(0L, oldTaxable - 250_000L) * 0.05 +
                max(0L, oldTaxable - 500_000L) * 0.15 +
                max(0L, oldTaxable - 1_000_000L) * 0.10
        val oldNet = if (oldTaxable <= 500_000L) 0.0 else oldSlab
        val oldTotal = (((oldNet * 1.04) + 5.0) / 10.0).toLong() * 10L

        val newStd = min(gross, 75_000L)
        val newTaxable = (gross - newStd).coerceAtLeast(0L)
        var newSlab = 0.0
        for (i in 1..6) {
            newSlab += max(0L, newTaxable - (400_000L * i)) * 0.05
        }
        val newNet = when {
            newTaxable <= 1_200_000L -> 0.0
            else -> min(newSlab, (newTaxable - 1_200_000L).toDouble())
        }
        val newTotal = (((newNet * 1.04) + 5.0) / 10.0).toLong() * 10L

        val recommended = if (newTotal <= oldTotal) "New Regime" else "Old Regime"
        val savings = abs(oldTotal - newTotal)

        val reserve = if (realizedTradingProfitRupees > 0L) {
            (realizedTradingProfitRupees * (tradingReserveRatePct.coerceIn(0.0, 42.74) / 100.0)).roundToLong()
        } else 0L

        return TaxCalculationResult(
            financialYear = "FY 2025–26",
            assessmentYear = "AY 2026–27",
            grossSalaryRupees = gross,
            oldStandardDeduction = oldStd,
            oldDeductionsAllowed = oldDed,
            oldTaxableIncome = oldTaxable,
            oldTotalTax = oldTotal,
            newStandardDeduction = newStd,
            newTaxableIncome = newTaxable,
            newTotalTax = newTotal,
            recommendedRegime = recommended,
            savingsRupees = savings,
            tradingProfitReserveRupees = reserve,
            tradingReserveRatePct = tradingReserveRatePct,
            disclaimer = "Educational estimate for resident salaried individuals (<60 yrs, up to ₹50 lakh) under FY 2025–26 / AY 2026–27 slabs. Capital gains & F&O rules differ; consult a Chartered Accountant before filing."
        )
    }

    /**
     * Delivery brokerage estimate comparing Groww vs Zerodha on NSE/BSE equity delivery.
     */
    data class BrokerageRow(
        val broker: String,
        val brokerageRupees: Double,
        val sttAndExchangeRupees: Double,
        val totalChargesRupees: Double,
        val note: String
    )

    fun compareDeliveryBrokerage(orderValueRupees: Double): List<BrokerageRow> {
        val value = orderValueRupees.coerceAtLeast(0.0)
        val sttAndStatutory = value * 0.00105 // 0.1% STT + exchange/SEBI/stamp approx
        val growwBrok = min(20.0, max(if (value > 0) 2.0 else 0.0, value * 0.0005))
        val zerodhaBrok = 0.0
        return listOf(
            BrokerageRow("Zerodha Equity Delivery", zerodhaBrok, sttAndStatutory, zerodhaBrok + sttAndStatutory, "₹0 brokerage on equity delivery; statutory STT/exchange/DP charges apply."),
            BrokerageRow("Groww Equity Delivery", growwBrok, sttAndStatutory, growwBrok + sttAndStatutory, "0.05% or ₹20 max per order + statutory STT/exchange charges.")
        )
    }
}
