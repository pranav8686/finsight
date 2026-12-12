package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.Formatters
import com.example.domain.DemoSeedData
import com.example.domain.HeadlineAndLabEngine
import com.example.ui.FinSightUiState
import com.example.ui.FinSightViewModel
import com.example.ui.components.DualLineReplayChart
import com.example.ui.components.FinCard
import com.example.ui.components.KpiMetricTile
import com.example.ui.theme.FinMonoNumberStyle
import com.example.ui.theme.LocalFinColors
import kotlin.math.abs

private enum class LabToolSection(val label: String) {
    HEADLINE("Test Headline"),
    LOSS_LIMIT("Loss Limit"),
    BUY_COMPARE("Test & Compare"),
    SIP_LAB("SIP & Benchmark"),
    REPLAY("Portfolio Replay"),
    OVERLAP_JOURNAL("Overlap & Journal")
}

@Composable
fun DecisionLabScreen(
    state: FinSightUiState,
    viewModel: FinSightViewModel
) {
    var activeTool by remember { mutableStateOf(LabToolSection.HEADLINE) }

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
                LabToolSection.entries.forEach { tool ->
                    FilterChip(
                        selected = activeTool == tool,
                        onClick = { activeTool = tool },
                        label = { Text(tool.label) },
                        modifier = Modifier.testTag("lab_tool_${tool.name.lowercase()}")
                    )
                }
            }
        }

        when (activeTool) {
            LabToolSection.HEADLINE -> item { HeadlineImpactTool(state = state, viewModel = viewModel) }
            LabToolSection.LOSS_LIMIT -> item { LossLimitTool() }
            LabToolSection.BUY_COMPARE -> item { BuyAndCompareTool(state = state) }
            LabToolSection.SIP_LAB -> item { SipLabTool(state = state) }
            LabToolSection.REPLAY -> item { PortfolioReplayTool(state = state) }
            LabToolSection.OVERLAP_JOURNAL -> item { OverlapAndJournalTool(state = state, viewModel = viewModel) }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun HeadlineImpactTool(
    state: FinSightUiState,
    viewModel: FinSightViewModel
) {
    val finColors = LocalFinColors.current
    val result = state.headlineResult
    var customPctText by remember(state.headlineMovePct) {
        mutableStateOf(String.format("%.1f", state.headlineMovePct).trimEnd('0').trimEnd('.'))
    }
    val sectors = listOf("RELIANCE", "Banking", "IT Services", "Pharma", "Telecom", "Infrastructure", "FMCG", "All Equities")

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Preset switcher: Judge Demo vs Active Portfolio
        FinCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Test This Headline", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = state.language == "en",
                        onClick = { viewModel.setLanguage("en") },
                        label = { Text("English") },
                        modifier = Modifier.testTag("lang_en_chip")
                    )
                    FilterChip(
                        selected = state.language == "mr",
                        onClick = { viewModel.setLanguage("mr") },
                        label = { Text("मराठी") },
                        modifier = Modifier.testTag("lang_mr_chip")
                    )
                }
            }
            Spacer(Modifier.height(8.dp))

            // Isolated One-Click Judge Example vs 5-Year/User Portfolio
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = state.headlineUseJudgeDemo,
                    onClick = { viewModel.launchJudgeHeadlineDemo(state.headlineMovePct) },
                    label = { Text("Judge Example (₹25k)") },
                    modifier = Modifier.testTag("judge_demo_dataset_chip")
                )
                FilterChip(
                    selected = !state.headlineUseJudgeDemo,
                    onClick = { viewModel.updateHeadlineInputs(useJudgeDemo = false) },
                    label = { Text(if (state.useFiveYearDemoPortfolio) "5-Year Demo Portfolio" else "My Portfolio") },
                    modifier = Modifier.testTag("portfolio_dataset_chip")
                )
            }

            Spacer(Modifier.height(8.dp))
            Text(result.headlineTitle, style = MaterialTheme.typography.titleMedium)
            Text(
                text = "${result.source} • ${result.publishedIst}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(10.dp))
            Text("Sector / Stock Target", style = MaterialTheme.typography.labelMedium)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                sectors.forEach { sec ->
                    FilterChip(
                        selected = state.headlineTarget.equals(sec, true),
                        onClick = { viewModel.updateHeadlineInputs(target = sec) },
                        label = { Text(sec) }
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Text("Assumed Move (%)", style = MaterialTheme.typography.labelMedium)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(-10.0, -5.0, -3.0, 3.0, 5.0).forEach { pct ->
                    FilterChip(
                        selected = abs(state.headlineMovePct - pct) < 0.01,
                        onClick = { viewModel.updateHeadlineInputs(movePct = pct) },
                        label = { Text(Formatters.formatPct(pct, decimals = 0)) },
                        modifier = Modifier.testTag("headline_pct_${pct.toInt()}")
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = customPctText,
                    onValueChange = { txt ->
                        customPctText = txt
                        txt.toDoubleOrNull()?.let { viewModel.updateHeadlineInputs(movePct = it) }
                    },
                    label = { Text("Custom % (e.g. -5 or -3)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("headline_custom_pct_input")
                )
            }
        }

        // Result Hero Card
        val isLoss = result.estimatedImpactRupees < 0
        FinCard(containerColor = if (isLoss) finColors.lossSoft else finColors.gainSoft) {
            Text(
                text = if (isLoss) "Estimated Rupee Impact (Assumed ${Formatters.formatPct(result.assumedMovePct)})"
                else "Estimated Rupee Impact (Assumed ${Formatters.formatPct(result.assumedMovePct)})",
                style = MaterialTheme.typography.labelMedium,
                color = if (isLoss) finColors.loss else finColors.gain
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = Formatters.formatRupees(result.estimatedImpactRupees, signed = true),
                style = MaterialTheme.typography.displaySmall,
                color = if (isLoss) finColors.loss else finColors.gain,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.testTag("headline_estimated_impact_value")
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                KpiMetricTile("Direct Exposure", Formatters.formatRupees(result.directExposureRupees), modifier = Modifier.weight(1f))
                KpiMetricTile("Indirect (MF)", Formatters.formatRupees(result.indirectExposureRupees), modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                KpiMetricTile("Known Exposure", Formatters.formatRupees(result.totalKnownExposureRupees), modifier = Modifier.weight(1f))
                KpiMetricTile(
                    "Missing Coverage",
                    Formatters.formatRupees(result.unknownFundValueRupees),
                    valueColor = if (result.unknownFundValueRupees > 0) finColors.warning else finColors.gain,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Holding Contributions Breakdown
        FinCard {
            Text("Holding-by-Holding Contribution", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            if (result.contributions.isEmpty()) {
                Text("No direct shares or disclosed mutual fund holdings match '${result.targetSectorOrSymbol}'.", style = MaterialTheme.typography.bodySmall)
            } else {
                result.contributions.forEach { c ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(c.label, style = MaterialTheme.typography.labelLarge)
                            Text("${c.kind} • ${c.note}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(Formatters.formatRupees(c.exposureRupees), style = FinMonoNumberStyle)
                            Text(
                                Formatters.formatRupees(c.impactRupees, signed = true),
                                style = FinMonoNumberStyle.copy(fontWeight = FontWeight.Bold),
                                color = if (c.impactRupees >= 0) finColors.gain else finColors.loss
                            )
                        }
                    }
                    HorizontalDivider(color = finColors.cardBorder)
                }
            }
            if (result.unknownFundNames.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Undisclosed mutual fund holdings excluded (not guessed): ${result.unknownFundNames.joinToString(", ")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = finColors.warning
                )
            }
        }

        // Plain-Language Explanation (English / Marathi + Firebase AI Logic Gemini)
        FinCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (state.language == "mr") "स्पष्टीकरण (मराठी)" else "Plain-Language Explanation",
                    style = MaterialTheme.typography.titleMedium
                )
                Button(
                    onClick = { viewModel.explainCurrentHeadlineWithGemini() },
                    enabled = !state.isExplainingWithAi,
                    modifier = Modifier.testTag("explain_with_gemini_button")
                ) {
                    if (state.isExplainingWithAi) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                    } else {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("Explain with Gemini")
                }
            }
            Spacer(Modifier.height(8.dp))
            val displayedText = state.aiExplanation ?: if (state.language == "mr") result.marathiSummary else result.englishSummary
            Text(displayedText, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (state.aiExplanation != null && state.aiExplanationFromGemini) {
                    "Generated via Firebase AI Logic (Gemini) preserving exact deterministic figures."
                } else {
                    "Deterministic calculation summary preserving exact figures. Tap 'Explain with Gemini' for AI narration."
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun LossLimitTool() {
    val finColors = LocalFinColors.current
    var symbol by remember { mutableStateOf("RELIANCE") }
    var priceText by remember { mutableStateOf("1000") }
    var cashText by remember { mutableStateOf("10000") }
    var budgetText by remember { mutableStateOf("10000") }
    var dropText by remember { mutableStateOf("10") }
    var limitText by remember { mutableStateOf("500") }

    val res = remember(symbol, priceText, cashText, budgetText, dropText, limitText) {
        HeadlineAndLabEngine.calculateRiskSizing(
            symbol = symbol,
            unitPriceRupees = priceText.toDoubleOrNull() ?: 1000.0,
            cashRupees = cashText.toDoubleOrNull() ?: 10000.0,
            budgetRupees = budgetText.toDoubleOrNull() ?: 10000.0,
            assumedDropPct = dropText.toDoubleOrNull() ?: 10.0,
            maxLossLimitRupees = limitText.toDoubleOrNull() ?: 500.0
        )
    }

    FinCard {
        Text("Set My Loss Limit (Position Sizing)", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Sizes your maximum share quantity so an adverse price decline never breaches your rupee loss limit. Simulation only — does not execute orders.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = symbol, onValueChange = { symbol = it.uppercase() }, label = { Text("Stock") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(value = priceText, onValueChange = { priceText = it }, label = { Text("Share Price ₹") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = cashText, onValueChange = { cashText = it }, label = { Text("Available Cash ₹") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(value = budgetText, onValueChange = { budgetText = it }, label = { Text("Budget ₹") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = dropText, onValueChange = { dropText = it }, label = { Text("Assumed Drop %") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(value = limitText, onValueChange = { limitText = it }, label = { Text("Max Loss Limit ₹") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            KpiMetricTile(
                label = "Max Shares",
                value = "${res.maxShares} shares",
                valueColor = finColors.gain,
                modifier = Modifier.weight(1f).testTag("risk_max_shares_tile")
            )
            KpiMetricTile(
                label = "Order Cost",
                value = Formatters.formatRupees(res.estimatedCostRupees),
                subValue = "Est. loss ${Formatters.formatRupees(res.estimatedLossAtDropRupees)}",
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))
        Text("Binding guardrail: ${res.bindingConstraint}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun BuyAndCompareTool(state: FinSightUiState) {
    var spendText by remember { mutableStateOf("25000") }
    var symA by remember { mutableStateOf("RELIANCE") }
    var symB by remember { mutableStateOf("TCS") }
    val holdings = state.activePortfolioHoldings
    val spend = spendText.toDoubleOrNull() ?: 25000.0
    val stockA = DemoSeedData.builtinStocks.firstOrNull { it.symbol == symA } ?: DemoSeedData.builtinStocks.first()
    val stockB = DemoSeedData.builtinStocks.firstOrNull { it.symbol == symB } ?: DemoSeedData.builtinStocks[1]
    val resA = remember(holdings, symA, spend) {
        HeadlineAndLabEngine.evaluateBuyImpact(holdings, stockA.symbol, stockA.sector, stockA.baselinePrice, spend)
    }
    val resB = remember(holdings, symB, spend) {
        HeadlineAndLabEngine.evaluateBuyImpact(holdings, stockB.symbol, stockB.sector, stockB.baselinePrice, spend)
    }

    FinCard {
        Text("Test This Buy & Compare Two Buys", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = spendText,
            onValueChange = { spendText = it.filter { ch -> ch.isDigit() } },
            label = { Text("Planned Investment Amount (₹)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Text("Option A", style = MaterialTheme.typography.labelSmall)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DemoSeedData.builtinStocks.take(7).forEach { s ->
                FilterChip(selected = symA == s.symbol, onClick = { symA = s.symbol }, label = { Text(s.symbol) })
            }
        }
        Text("Option B", style = MaterialTheme.typography.labelSmall)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DemoSeedData.builtinStocks.take(7).forEach { s ->
                FilterChip(selected = symB == s.symbol, onClick = { symB = s.symbol }, label = { Text(s.symbol) })
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            KpiMetricTile(
                label = "${resA.symbol} Weight",
                value = "${String.format("%.1f", resA.currentWeightPct)}% → ${String.format("%.1f", resA.newWeightPct)}%",
                subValue = resA.riskNote,
                modifier = Modifier.weight(1f)
            )
            KpiMetricTile(
                label = "${resB.symbol} Weight",
                value = "${String.format("%.1f", resB.currentWeightPct)}% → ${String.format("%.1f", resB.newWeightPct)}%",
                subValue = resB.riskNote,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun SipLabTool(state: FinSightUiState) {
    val finColors = LocalFinColors.current
    var newSipText by remember { mutableStateOf("16000") }
    var pauseMonths by remember { mutableIntStateOf(6) }
    var goalWithdrawText by remember { mutableStateOf("150000") }

    val allocations = remember(state.activePortfolioHoldings, newSipText) {
        HeadlineAndLabEngine.calculateNextSipAllocation(
            state.activePortfolioHoldings,
            newSipText.toDoubleOrNull() ?: 16000.0
        )
    }
    val pauseRes = remember(pauseMonths) {
        HeadlineAndLabEngine.simulateSipPause(16000.0, horizonYears = 10, pauseMonths = pauseMonths)
    }
    val benchmark = remember {
        HeadlineAndLabEngine.evaluateSipBenchmark(DemoSeedData.demoSipInstallments)
    }
    val withdrawalSteps = remember(state.activePortfolioHoldings, goalWithdrawText) {
        HeadlineAndLabEngine.planGoalWithdrawal(
            state.activePortfolioHoldings,
            goalWithdrawText.toDoubleOrNull() ?: 150000.0
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Next SIP Allocation
        FinCard {
            Text("Next SIP Allocation (Rebalance Without Selling)", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = newSipText,
                onValueChange = { newSipText = it.filter { ch -> ch.isDigit() } },
                label = { Text("New Monthly SIP Cash (₹)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            allocations.take(5).forEach { row ->
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${row.symbol} (${row.action})", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Text(Formatters.formatRupees(row.recommendedRupees), style = FinMonoNumberStyle, color = finColors.gain)
                }
            }
        }

        // SIP Pause Simulator
        FinCard {
            Text("SIP Pause Simulator (₹16,000/mo over 10 yrs @ 12%)", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(3, 6, 12, 18).forEach { m ->
                    FilterChip(selected = pauseMonths == m, onClick = { pauseMonths = m }, label = { Text("${m}m pause") })
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                KpiMetricTile("Continuous", Formatters.formatRupees(pauseRes.continuousCorpusRupees), modifier = Modifier.weight(1f))
                KpiMetricTile("Compounded Gap", Formatters.formatRupees(pauseRes.compoundedGapRupees), valueColor = finColors.loss, modifier = Modifier.weight(1f))
            }
        }

        // SIP Benchmark vs UTI Nifty 50 (120716)
        FinCard {
            Text("5-Year SIP Benchmark vs UTI Nifty 50 (120716)", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                KpiMetricTile("Demo SIP XIRR", Formatters.formatPct(benchmark.portfolioXirrPct), subValue = Formatters.formatRupees(benchmark.portfolioValue), valueColor = finColors.gain, modifier = Modifier.weight(1f))
                KpiMetricTile("Nifty 50 XIRR", Formatters.formatPct(benchmark.benchmarkXirrPct), subValue = Formatters.formatRupees(benchmark.benchmarkValue), valueColor = finColors.benchmark, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Excess wealth vs Nifty 50 Index SIP: ${Formatters.formatRupees(benchmark.excessRupees, signed = true)}",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = if (benchmark.excessRupees >= 0) finColors.gain else finColors.loss
            )
        }

        // Goal Withdrawal Planner
        FinCard {
            Text("Goal Withdrawal Planner (Largest Holdings First)", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = goalWithdrawText,
                onValueChange = { goalWithdrawText = it.filter { ch -> ch.isDigit() } },
                label = { Text("Target Withdrawal Amount (₹)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            withdrawalSteps.take(4).forEach { s ->
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${s.symbol} (${String.format("%.1f", s.unitsToSell)} units)", style = MaterialTheme.typography.bodySmall)
                    Text(Formatters.formatRupees(s.sellRupees), style = FinMonoNumberStyle)
                }
            }
        }
    }
}

@Composable
private fun PortfolioReplayTool(state: FinSightUiState) {
    val context = LocalContext.current
    val finColors = LocalFinColors.current
    val holdings = state.activePortfolioHoldings
    var trimSymbol by remember { mutableStateOf("RELIANCE") }
    var addSymbol by remember { mutableStateOf("ICICIBANK") }
    var trimPct by remember { mutableFloatStateOf(25f) }
    var scrubberIdx by remember { mutableFloatStateOf(29f) }

    val replay = remember(holdings, trimSymbol, addSymbol, trimPct) {
        HeadlineAndLabEngine.runPortfolioReplay(holdings, trimSymbol, trimPct.toDouble(), addSymbol)
    }
    val curPt = replay.curve[scrubberIdx.toInt().coerceIn(0, replay.curve.lastIndex)]

    FinCard {
        Text("Portfolio Replay (Original vs Revised)", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Equal starting equity (${Formatters.formatRupees(replay.startingEquity)}) replayed over 30 sessions.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        Text("Trim ${trimPct.toInt()}% of $trimSymbol → Reallocate into $addSymbol", style = MaterialTheme.typography.labelLarge)
        Slider(value = trimPct, onValueChange = { trimPct = it }, valueRange = 5f..60f)

        Spacer(Modifier.height(8.dp))
        DualLineReplayChart(points = replay.curve, highlightIndex = scrubberIdx.toInt())
        Spacer(Modifier.height(6.dp))
        Text("Scrub Session: ${curPt.date}", style = MaterialTheme.typography.labelSmall)
        Slider(value = scrubberIdx, onValueChange = { scrubberIdx = it }, valueRange = 0f..(replay.curve.lastIndex.toFloat()))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            KpiMetricTile("Original", Formatters.formatRupees(curPt.originalEquity), modifier = Modifier.weight(1f))
            KpiMetricTile("Revised", Formatters.formatRupees(curPt.revisedEquity), valueColor = finColors.gain, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "30-Session Difference: ${Formatters.formatRupees(replay.differenceRupees, signed = true)}",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = if (replay.differenceRupees >= 0) finColors.gain else finColors.loss
        )
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = {
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "FinSight Portfolio Replay CSV")
                    putExtra(Intent.EXTRA_TEXT, replay.csvExport)
                }
                runCatching { context.startActivity(Intent.createChooser(share, "Share Replay CSV")) }
            }
        ) {
            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Export Replay CSV")
        }
    }
}

@Composable
private fun OverlapAndJournalTool(
    state: FinSightUiState,
    viewModel: FinSightViewModel
) {
    val finColors = LocalFinColors.current
    var noteSymbol by remember { mutableStateOf("RELIANCE") }
    var noteChoice by remember { mutableStateOf("Hold") }
    var noteReason by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Stock & Fund Overlap
        FinCard {
            Text("Stock & Disclosed Mutual Fund Overlap", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            state.activeDisclosures.take(8).forEach { d ->
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${d.symbol} inside ${d.fundName}", style = MaterialTheme.typography.bodySmall)
                        Text("Disclosed ${d.disclosureDate}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("${String.format("%.2f", d.weightPct)}%", style = FinMonoNumberStyle, color = finColors.gain)
                }
            }
        }

        // Decision Journal
        FinCard {
            Text("Decision Journal (Cloud-Scoped)", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = noteSymbol, onValueChange = { noteSymbol = it.uppercase() }, label = { Text("Symbol") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = noteChoice, onValueChange = { noteChoice = it }, label = { Text("Decision") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = noteReason,
                onValueChange = { noteReason = it },
                label = { Text("Why am I making this decision?") },
                modifier = Modifier.fillMaxWidth().testTag("journal_reason_input")
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    if (noteReason.isNotBlank()) {
                        viewModel.addDecisionJournal(noteSymbol, noteChoice, noteReason)
                        noteReason = ""
                    }
                },
                modifier = Modifier.testTag("journal_save_button")
            ) {
                Text("Log Decision")
            }
            Spacer(Modifier.height(10.dp))
            state.decisionJournal.take(6).forEach { entry ->
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    Text("${entry.symbol} • ${entry.choice} (Day ${entry.day})", style = MaterialTheme.typography.labelLarge)
                    Text(entry.reason, style = MaterialTheme.typography.bodySmall)
                    Text(entry.createdIst, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HorizontalDivider(color = finColors.cardBorder)
            }
        }

        // Paper Trade Receipts & Corporate Actions
        FinCard {
            Text("Trade Receipts & Corporate Actions", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            if (state.paperAccount.trades.isEmpty()) {
                Text("No paper trades executed yet. Use Markets → Paper Studio to place an idempotent paper order.", style = MaterialTheme.typography.bodySmall)
            } else {
                state.paperAccount.trades.take(5).forEach { t ->
                    Text(
                        "• ${t.side} ${t.qty} ${t.symbol} @ ${Formatters.formatPaise(t.pricePaise)} (Day ${t.day} • Ref ${t.token})",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            DemoSeedData.corporateActionsFor("RELIANCE").forEach { act ->
                Text("• ${act.symbol} ${act.date}: ${act.detail}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
