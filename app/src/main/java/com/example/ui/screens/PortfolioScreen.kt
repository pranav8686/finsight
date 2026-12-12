package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.Formatters
import com.example.domain.DemoSeedData
import com.example.domain.HeadlineAndLabEngine
import com.example.domain.HoldingRecord
import com.example.domain.WalletAndTaxEngine
import com.example.ui.FinSightUiState
import com.example.ui.FinSightViewModel
import com.example.ui.components.FinCard
import com.example.ui.components.KpiMetricTile
import com.example.ui.components.StatusPill
import com.example.ui.theme.FinMonoNumberStyle
import com.example.ui.theme.LocalFinColors
import java.util.UUID

private enum class PortfolioSubTab(val label: String) {
    HOLDINGS("Holdings & SIPs"),
    MUTUAL_FUNDS("Mutual Funds & X-Ray"),
    WALLET_TAX("Wallet & Tax"),
    CSV_IMPORT("Import CSV")
}

@Composable
fun PortfolioScreen(
    state: FinSightUiState,
    viewModel: FinSightViewModel
) {
    var subTab by remember { mutableStateOf(PortfolioSubTab.HOLDINGS) }
    var showAddHoldingDialog by remember { mutableStateOf(false) }

    if (showAddHoldingDialog) {
        AddHoldingDialog(
            onDismiss = { showAddHoldingDialog = false },
            onSave = {
                viewModel.addOrUpdateHolding(it)
                showAddHoldingDialog = false
            }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PortfolioSubTab.entries.forEach { tab ->
                    FilterChip(
                        selected = subTab == tab,
                        onClick = { subTab = tab },
                        label = { Text(tab.label) },
                        modifier = Modifier.testTag("portfolio_subtab_${tab.name.lowercase()}")
                    )
                }
            }
        }

        when (subTab) {
            PortfolioSubTab.HOLDINGS -> {
                item {
                    HoldingsSummarySection(
                        state = state,
                        onToggleDemoPortfolio = { viewModel.setUseFiveYearDemoPortfolio(it) },
                        onOpenAddDialog = { showAddHoldingDialog = true }
                    )
                }
                items(state.activePortfolioHoldings, key = { it.id }) { h ->
                    val finColors = LocalFinColors.current
                    FinCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${h.symbol} • ${h.market}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(h.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    "Qty ${String.format("%.2f", h.quantity)} • Avg ${Formatters.formatRupees(h.averagePrice)} • Mark ${Formatters.formatRupees(h.markPrice)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(Formatters.formatRupees(h.currentValue), style = FinMonoNumberStyle.copy(fontWeight = FontWeight.Bold))
                                Text(
                                    "${Formatters.formatRupees(h.unrealizedPnl, signed = true)} (${Formatters.formatPct(h.returnPct)})",
                                    style = FinMonoNumberStyle,
                                    color = if (h.unrealizedPnl >= 0) finColors.gain else finColors.loss
                                )
                                if (!state.useFiveYearDemoPortfolio) {
                                    IconButton(onClick = { viewModel.deleteHolding(h.id) }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Delete holding", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            PortfolioSubTab.MUTUAL_FUNDS -> {
                item {
                    MutualFundsAndXRaySection(state = state, viewModel = viewModel)
                }
            }

            PortfolioSubTab.WALLET_TAX -> {
                item {
                    WalletAndTaxSection(state = state, viewModel = viewModel)
                }
            }

            PortfolioSubTab.CSV_IMPORT -> {
                item {
                    CsvImportSection(state = state, viewModel = viewModel)
                }
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun HoldingsSummarySection(
    state: FinSightUiState,
    onToggleDemoPortfolio: (Boolean) -> Unit,
    onOpenAddDialog: () -> Unit
) {
    val context = LocalContext.current
    val finColors = LocalFinColors.current
    val holdings = state.activePortfolioHoldings
    val invested = holdings.sumOf { it.investedValue }
    val current = holdings.sumOf { it.currentValue }
    val pnl = current - invested
    val eqValue = holdings.filter { it.market != "MF" }.sumOf { it.currentValue }
    val mfValue = holdings.filter { it.market == "MF" }.sumOf { it.currentValue }
    val eqPct = if (current > 0) (eqValue / current) * 100.0 else 0.0
    val mfPct = if (current > 0) (mfValue / current) * 100.0 else 0.0
    val sipBenchmark = remember { HeadlineAndLabEngine.evaluateSipBenchmark(DemoSeedData.demoSipInstallments) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FinCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (state.useFiveYearDemoPortfolio) "5-Year Demo Portfolio" else "My Private Holdings",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = if (state.useFiveYearDemoPortfolio) {
                            "7 stocks (42 annual lots) + 5 HDFC Direct SIPs (300 installments Jan 2022–Dec 2026)"
                        } else {
                            "Synced with your private Firestore collection"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = state.useFiveYearDemoPortfolio,
                    onCheckedChange = onToggleDemoPortfolio,
                    modifier = Modifier.testTag("toggle_5yr_demo_portfolio")
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                KpiMetricTile("Invested", Formatters.formatRupees(invested), modifier = Modifier.weight(1f))
                KpiMetricTile("Current Value", Formatters.formatRupees(current), modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                KpiMetricTile(
                    "Unrealized P&L",
                    Formatters.formatRupees(pnl, signed = true),
                    valueColor = if (pnl >= 0) finColors.gain else finColors.loss,
                    modifier = Modifier.weight(1f)
                )
                KpiMetricTile(
                    "5Y SIP XIRR",
                    Formatters.formatPct(sipBenchmark.portfolioXirrPct),
                    subValue = "vs Nifty ${Formatters.formatPct(sipBenchmark.benchmarkXirrPct)}",
                    valueColor = finColors.gain,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Allocation: Direct Equity ${String.format("%.1f", eqPct)}% (target 40%) • Mutual Funds ${String.format("%.1f", mfPct)}% (target 60%)",
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onOpenAddDialog,
                    modifier = Modifier.testTag("add_holding_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add Holding")
                }
                OutlinedButton(
                    onClick = {
                        val csv = buildString {
                            appendLine("market,symbol,name,quantity,avg_price,mark_price,current_value")
                            holdings.forEach {
                                appendLine("${it.market},${it.symbol},\"${it.name}\",${it.quantity},${it.averagePrice},${it.markPrice},${it.currentValue}")
                            }
                        }
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "FinSight Holdings Report")
                            putExtra(Intent.EXTRA_TEXT, csv)
                        }
                        runCatching { context.startActivity(Intent.createChooser(share, "Export Holdings CSV")) }
                    }
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Export CSV")
                }
            }
        }
    }
}

@Composable
private fun MutualFundsAndXRaySection(
    state: FinSightUiState,
    viewModel: FinSightViewModel
) {
    val finColors = LocalFinColors.current
    val allFunds = (state.mfResults + DemoSeedData.archivedMutualFunds).distinctBy { it.code }
    val fundA = allFunds.firstOrNull { it.code == state.xrayFundACode } ?: DemoSeedData.archivedMutualFunds.first()
    val fundB = allFunds.firstOrNull { it.code == state.xrayFundBCode } ?: DemoSeedData.archivedMutualFunds[3]
    val xray = remember(fundA.code, fundB.code) { HeadlineAndLabEngine.compareFundsXRay(fundA, fundB) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FinCard {
            Text("AMFI Mutual Fund Search & Compare", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = state.mfSearchQuery,
                onValueChange = { viewModel.searchMutualFunds(it) },
                label = { Text("Search fund name or AMFI code (e.g. 118955)") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("mf_search_input")
            )
            Spacer(Modifier.height(8.dp))
            state.mfResults.take(6).forEach { f ->
                val isCompared = f.code in state.comparedFundCodes
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(f.name, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f, fill = false))
                            Spacer(Modifier.width(6.dp))
                            StatusPill(f.status)
                        }
                        Text(
                            text = "AMFI ${f.code} • NAV ${Formatters.formatRupees(f.nav, showDecimals = true)} (${f.navDate}) • ER ${f.expenseRatioPct}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilterChip(
                        selected = isCompared,
                        onClick = { viewModel.toggleCompareFund(f.code) },
                        label = { Text(if (isCompared) "Comparing" else "Compare") }
                    )
                }
                HorizontalDivider(color = finColors.cardBorder)
            }
        }

        // Compare up to 3 plans
        val compared = allFunds.filter { it.code in state.comparedFundCodes }
        if (compared.isNotEmpty()) {
            FinCard {
                Text("Plan Comparison (${compared.size}/3 Selected)", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                compared.forEach { f ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(f.name, style = MaterialTheme.typography.labelLarge)
                            Text("3Y CAGR ${Formatters.formatPct(f.threeYearCagrPct)} • Max DD ${Formatters.formatPct(f.maxDrawdownPct)}", style = MaterialTheme.typography.labelSmall)
                        }
                        Text("ER ${f.expenseRatioPct}%", style = FinMonoNumberStyle)
                    }
                }
            }
        }

        // Fund X-Ray Overlap
        FinCard {
            Text("Fund X-Ray — Overlap & Sector Weights", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(6.dp))
            Text("Fund A", style = MaterialTheme.typography.labelSmall)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DemoSeedData.archivedMutualFunds.forEach { f ->
                    FilterChip(
                        selected = state.xrayFundACode == f.code,
                        onClick = { viewModel.selectXRayFunds(f.code, state.xrayFundBCode) },
                        label = { Text(f.code) }
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text("Fund B", style = MaterialTheme.typography.labelSmall)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DemoSeedData.archivedMutualFunds.forEach { f ->
                    FilterChip(
                        selected = state.xrayFundBCode == f.code,
                        onClick = { viewModel.selectXRayFunds(state.xrayFundACode, f.code) },
                        label = { Text(f.code) }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                KpiMetricTile("Disclosed Overlap", "${String.format("%.2f", xray.overlapPct)}%", modifier = Modifier.weight(1f))
                KpiMetricTile("90d Return A / B", "${Formatters.formatPct(fundA.rolling90dReturnPct)} / ${Formatters.formatPct(fundB.rolling90dReturnPct)}", modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            if (xray.overlappingStocks.isEmpty()) {
                Text("No overlapping disclosed stocks between these two schemes.", style = MaterialTheme.typography.bodySmall)
            } else {
                xray.overlappingStocks.forEach { (sym, wA, wB) ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(sym, style = MaterialTheme.typography.labelLarge)
                        Text("A: ${String.format("%.2f", wA)}%  •  B: ${String.format("%.2f", wB)}%", style = FinMonoNumberStyle)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(xray.unknownWeightNoteA, style = MaterialTheme.typography.labelSmall, color = finColors.warning)
            Text(xray.unknownWeightNoteB, style = MaterialTheme.typography.labelSmall, color = finColors.warning)
        }
    }
}

@Composable
private fun WalletAndTaxSection(
    state: FinSightUiState,
    viewModel: FinSightViewModel
) {
    val finColors = LocalFinColors.current
    val bs = state.balanceSheet
    var flowAmountText by remember { mutableStateOf("5000") }
    var salaryText by remember { mutableStateOf("1400000") }
    var deductionsText by remember { mutableStateOf("250000") }
    var reserveRateText by remember { mutableStateOf("20") }

    val taxResult = remember(salaryText, deductionsText, bs.realizedPaise, reserveRateText) {
        WalletAndTaxEngine.calculateSalaryTax(
            grossSalaryRupees = salaryText.toLongOrNull() ?: 0L,
            oldRegimeDeductionsRupees = deductionsText.toLongOrNull() ?: 0L,
            realizedTradingProfitRupees = (bs.realizedPaise / 100L).coerceAtLeast(0L),
            tradingReserveRatePct = reserveRateText.toDoubleOrNull() ?: 20.0
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Reconciled Paper Wallet Hero
        FinCard(containerColor = finColors.heroBg) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = Color(0xFF63DDB0), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Reconciled Paper Wallet (Integer Paise)",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF9AD9C3)
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = Formatters.formatPaise(bs.totalEquityPaise),
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("Cash", style = MaterialTheme.typography.labelSmall, color = Color(0xFFAAD2C5))
                    Text(Formatters.formatPaise(bs.cashPaise), style = FinMonoNumberStyle, color = Color.White)
                }
                Column {
                    Text("Contributed", style = MaterialTheme.typography.labelSmall, color = Color(0xFFAAD2C5))
                    Text(Formatters.formatPaise(bs.contributedPaise), style = FinMonoNumberStyle, color = Color.White)
                }
                Column {
                    Text("Realized P&L", style = MaterialTheme.typography.labelSmall, color = Color(0xFFAAD2C5))
                    Text(Formatters.formatPaise(bs.realizedPaise, signed = true), style = FinMonoNumberStyle, color = Color(0xFF63DDB0))
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Balance Sheet Check (Equity − Contributed − Realized − Unrealized): ${Formatters.formatPaise(bs.reconciliationDiffPaise)}",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF63DDB0)
            )
        }

        // Paper Deposit / Withdraw / Razorpay Test Mode
        FinCard {
            Text("Paper Wallet & Razorpay TEST MODE", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Deposits & withdrawals update cash and contributed capital without altering realized trading profit. Razorpay Test Mode verifies HMAC-SHA256 signature & captured INR status.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = flowAmountText,
                onValueChange = { flowAmountText = it.filter { ch -> ch.isDigit() } },
                label = { Text("Amount in ₹") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { viewModel.applyPaperWalletFlow(flowAmountText.toLongOrNull() ?: 0L, "deposit") },
                    modifier = Modifier.weight(1f).testTag("wallet_deposit_button")
                ) {
                    Text("Deposit")
                }
                OutlinedButton(
                    onClick = { viewModel.applyPaperWalletFlow(flowAmountText.toLongOrNull() ?: 0L, "withdraw") },
                    modifier = Modifier.weight(1f).testTag("wallet_withdraw_button")
                ) {
                    Text("Withdraw")
                }
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { viewModel.applyPaperWalletFlow(flowAmountText.toLongOrNull() ?: 0L, "razorpay_test") },
                colors = ButtonDefaults.buttonColors(containerColor = finColors.benchmark),
                modifier = Modifier.fillMaxWidth().testTag("razorpay_test_verify_button")
            ) {
                Text("Simulate Razorpay TEST MODE Verified Top-Up")
            }
        }

        // FY 2025-26 Old vs New Salary Tax Calculator
        FinCard {
            Text("Salary Tax Calculator (${taxResult.financialYear} / ${taxResult.assessmentYear})", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = salaryText,
                onValueChange = { salaryText = it.filter { ch -> ch.isDigit() } },
                label = { Text("Annual Gross Salary (₹, up to ₹50,00,000)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("tax_salary_input")
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = deductionsText,
                    onValueChange = { deductionsText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Old Regime 80C/HRA (₹)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = reserveRateText,
                    onValueChange = { reserveRateText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text("Trading Reserve %") },
                    singleLine = true,
                    modifier = Modifier.weight(0.7f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                KpiMetricTile(
                    label = "New Regime Tax",
                    value = Formatters.formatRupees(taxResult.newTotalTax.toDouble()),
                    subValue = "Taxable ${Formatters.formatRupees(taxResult.newTaxableIncome.toDouble())}",
                    valueColor = if (taxResult.recommendedRegime == "New Regime") finColors.gain else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                KpiMetricTile(
                    label = "Old Regime Tax",
                    value = Formatters.formatRupees(taxResult.oldTotalTax.toDouble()),
                    subValue = "Taxable ${Formatters.formatRupees(taxResult.oldTaxableIncome.toDouble())}",
                    valueColor = if (taxResult.recommendedRegime == "Old Regime") finColors.gain else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Lower Tax: ${taxResult.recommendedRegime} (Saves ${Formatters.formatRupees(taxResult.savingsRupees.toDouble())}) • Trading Profit Tax Reserve: ${Formatters.formatRupees(taxResult.tradingProfitReserveRupees.toDouble())}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = finColors.gain
            )
            Spacer(Modifier.height(4.dp))
            Text(taxResult.disclaimer, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CsvImportSection(
    state: FinSightUiState,
    viewModel: FinSightViewModel
) {
    val finColors = LocalFinColors.current
    var kind by remember { mutableStateOf("disclosures") }
    var rawCsv by remember {
        mutableStateOf(
            "fund,symbol,weight_pct,disclosure_date\nHDFC Flexi Cap Fund - Direct Plan - Growth,RELIANCE,1.46,2026-11-30\nParag Parikh Flexi Cap Fund - Direct - Growth,HDFCBANK,8.10,2026-11-30"
        )
    }

    FinCard {
        Text("CSV Import — Holdings & Dated Fund Disclosures", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = kind == "disclosures",
                onClick = {
                    kind = "disclosures"
                    rawCsv = "fund,symbol,weight_pct,disclosure_date\nHDFC Flexi Cap Fund - Direct Plan - Growth,RELIANCE,1.46,2026-11-30"
                },
                label = { Text("Fund Disclosures CSV") }
            )
            FilterChip(
                selected = kind == "holdings",
                onClick = {
                    kind = "holdings"
                    rawCsv = "market,symbol,name,sector,quantity,average_price,mark_price,as_of\nNSE,RELIANCE,Reliance Industries,Energy & Telecom,25,1240,1310,2026-12-06"
                },
                label = { Text("Holdings CSV") }
            )
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = rawCsv,
            onValueChange = { rawCsv = it },
            label = { Text("Paste CSV rows") },
            minLines = 4,
            modifier = Modifier.fillMaxWidth().testTag("csv_paste_input")
        )
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = { viewModel.previewCsvImport(kind, rawCsv) },
            modifier = Modifier.testTag("csv_validate_button")
        ) {
            Text("Validate & Preview CSV")
        }

        state.csvPreview?.let { preview ->
            Spacer(Modifier.height(10.dp))
            val validCount = if (preview.kind == "holdings") preview.validHoldings.size else preview.validDisclosures.size
            Text("Valid rows: $validCount • Errors: ${preview.rowErrors.size}", style = MaterialTheme.typography.titleSmall)
            preview.rowErrors.forEach { err ->
                Text("• $err", style = MaterialTheme.typography.bodySmall, color = finColors.loss)
            }
            if (validCount > 0) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { viewModel.confirmCsvImport() },
                        modifier = Modifier.testTag("csv_confirm_import_button")
                    ) {
                        Text("Confirm Import ($validCount)")
                    }
                    OutlinedButton(onClick = { viewModel.clearCsvPreview() }) {
                        Text("Cancel")
                    }
                }
            }
        }
    }
}

@Composable
private fun AddHoldingDialog(
    onDismiss: () -> Unit,
    onSave: (HoldingRecord) -> Unit
) {
    var market by remember { mutableStateOf("NSE") }
    var symbol by remember { mutableStateOf("RELIANCE") }
    var name by remember { mutableStateOf("Reliance Industries Ltd") }
    var sector by remember { mutableStateOf("Energy & Telecom") }
    var qty by remember { mutableStateOf("10") }
    var avg by remember { mutableStateOf("1250") }
    var mark by remember { mutableStateOf("1310") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Holding") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("NSE", "BSE", "MF").forEach { m ->
                        FilterChip(selected = market == m, onClick = { market = m }, label = { Text(m) })
                    }
                }
                OutlinedTextField(value = symbol, onValueChange = { symbol = it.uppercase() }, label = { Text("Symbol / AMFI Code") }, singleLine = true)
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(value = sector, onValueChange = { sector = it }, label = { Text("Sector") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = qty, onValueChange = { qty = it }, label = { Text("Qty") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = avg, onValueChange = { avg = it }, label = { Text("Avg ₹") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = mark, onValueChange = { mark = it }, label = { Text("Mark ₹") }, singleLine = true, modifier = Modifier.weight(1f))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val q = qty.toDoubleOrNull() ?: return@Button
                    val a = avg.toDoubleOrNull() ?: return@Button
                    val m = mark.toDoubleOrNull() ?: a
                    if (symbol.isBlank() || q <= 0 || a <= 0) return@Button
                    onSave(
                        HoldingRecord(
                            id = "h_${UUID.randomUUID().toString().replace("-", "").take(10)}",
                            market = market,
                            symbol = symbol.trim(),
                            name = name.ifBlank { symbol },
                            sector = sector.ifBlank { "Equity" },
                            quantity = q,
                            averagePrice = a,
                            markPrice = m,
                            asOf = "2026-12-06"
                        )
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
