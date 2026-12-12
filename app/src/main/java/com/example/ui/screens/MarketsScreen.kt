package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.Formatters
import com.example.domain.ArticleItem
import com.example.domain.DemoSeedData
import com.example.domain.StockDetailData
import com.example.domain.StockDirectoryEntry
import com.example.domain.WalletAndTaxEngine
import com.example.ui.FinSightUiState
import com.example.ui.FinSightViewModel
import com.example.ui.components.CandlestickVolumeChart
import com.example.ui.components.FinCard
import com.example.ui.components.KpiMetricTile
import com.example.ui.components.StatusPill
import com.example.ui.theme.FinMonoNumberStyle
import com.example.ui.theme.LocalFinColors

private enum class MarketsSubView(val label: String) {
    OVERVIEW("Overview"),
    SIGNALS("Signal Atlas"),
    ARTICLES("Articles"),
    PAPER_STUDIO("Paper Studio"),
    SOURCES("Data Sources")
}

@Composable
fun MarketsScreen(
    state: FinSightUiState,
    viewModel: FinSightViewModel
) {
    val stockDetail = state.selectedStockDetail
    if (stockDetail != null) {
        BackHandler { viewModel.closeStockDetail() }
        StockDetailView(
            detail = stockDetail,
            selectedRange = state.selectedStockRange,
            isLoading = state.isLoadingStockDetail,
            onBack = { viewModel.closeStockDetail() },
            onRangeChange = { viewModel.openStockDetail(stockDetail.entry, it) },
            onPaperBuy = { qty -> viewModel.executePaperTrade(stockDetail.entry.symbol, "BUY", qty) },
            onTestArticle = { viewModel.testArticleHeadline(it) }
        )
        return
    }

    var subView by remember { mutableStateOf(MarketsSubView.OVERVIEW) }
    val finColors = LocalFinColors.current

    val holdings = state.activePortfolioHoldings
    val totalInvested = holdings.sumOf { it.investedValue }
    val totalCurrent = holdings.sumOf { it.currentValue }
    val totalPnl = totalCurrent - totalInvested
    val totalPnlPct = if (totalInvested > 0) (totalPnl / totalInvested) * 100.0 else 0.0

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
                MarketsSubView.entries.forEach { tab ->
                    FilterChip(
                        selected = subView == tab,
                        onClick = { subView = tab },
                        label = { Text(tab.label) },
                        modifier = Modifier.testTag("markets_subtab_${tab.name.lowercase()}")
                    )
                }
            }
        }

        when (subView) {
            MarketsSubView.OVERVIEW -> {
                // 1. Portfolio Summary Hero Banner
                item {
                    FinCard(containerColor = finColors.heroBg) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (state.useFiveYearDemoPortfolio) "5-Year Demo Portfolio" else "Your Cloud Portfolio",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFF9AD9C3)
                                )
                                Text(
                                    text = Formatters.formatRupees(totalCurrent),
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            IconButton(
                                onClick = { viewModel.refreshMarketData() },
                                modifier = Modifier.testTag("refresh_markets_button")
                            ) {
                                if (state.isLoadingMarkets) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = Color(0xFF63DDB0)
                                    )
                                } else {
                                    Icon(
                                        Icons.Filled.Refresh,
                                        contentDescription = "Refresh live quotes",
                                        tint = Color(0xFF63DDB0)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Invested", style = MaterialTheme.typography.labelSmall, color = Color(0xFFAAD2C5))
                                Text(
                                    Formatters.formatRupees(totalInvested),
                                    style = FinMonoNumberStyle.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White
                                )
                            }
                            Column {
                                Text("Unrealized P&L", style = MaterialTheme.typography.labelSmall, color = Color(0xFFAAD2C5))
                                Text(
                                    "${Formatters.formatRupees(totalPnl, signed = true)} (${Formatters.formatPct(totalPnlPct)})",
                                    style = FinMonoNumberStyle.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (totalPnl >= 0) Color(0xFF63DDB0) else Color(0xFFFF8D9D)
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Valued as of 06 Dec 2026 • Paper Wallet Cash: ${Formatters.formatPaise(state.paperAccount.cashPaise, showDecimals = false)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF8AB8AA)
                        )
                    }
                }

                // 2. Signature USP Card: Test This Headline + 60-Second Judge Demo CTA
                item {
                    FinCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Test This Headline",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            StatusPill(DemoSeedData.judgeDemoArticle.status)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Pick any dated Indian market article, enter an assumed % move, and see the exact rupee impact across direct shares and disclosed mutual funds in English or Marathi.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { viewModel.launchJudgeHeadlineDemo(-5.0) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("home_judge_demo_cta")
                            ) {
                                Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Try 60-Second Demo")
                            }
                            OutlinedButton(
                                onClick = { subView = MarketsSubView.ARTICLES },
                                modifier = Modifier.testTag("browse_articles_cta")
                            ) {
                                Text("Browse News")
                            }
                        }
                    }
                }

                // 3. Indian Indices with SENSEX Freshness Guard
                item {
                    Text(
                        text = "Indian Indices (IST Freshness Guard)",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(6.dp))
                    val indices = state.tickerQuotes.take(3)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        indices.forEach { q ->
                            FinCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(q.displayName, style = MaterialTheme.typography.titleMedium)
                                            Spacer(Modifier.width(8.dp))
                                            StatusPill(q.status)
                                        }
                                        Text(
                                            text = "${q.source} • ${Formatters.formatIstShortTime(q.exchangeTimestampMillis)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = Formatters.formatRupees(q.price, showDecimals = true),
                                            style = FinMonoNumberStyle.copy(fontWeight = FontWeight.Bold)
                                        )
                                        Text(
                                            text = Formatters.formatPct(q.changePct),
                                            style = FinMonoNumberStyle,
                                            color = if (q.change >= 0) finColors.gain else finColors.loss
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 4. NSE/BSE Stock Directory & Search
                item {
                    Spacer(Modifier.height(4.dp))
                    Text("NSE / BSE Stock Explorer", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = state.stockSearchQuery,
                        onValueChange = { viewModel.updateStockSearch(it) },
                        label = { Text("Search symbol, company, or sector") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("stock_search_input")
                    )
                }

                val filteredStocks = DemoSeedData.builtinStocks.filter { s ->
                    val q = state.stockSearchQuery.trim()
                    q.isBlank() || s.symbol.contains(q, true) || s.name.contains(q, true) || s.sector.contains(q, true)
                }
                items(filteredStocks, key = { it.symbol }) { stock ->
                    val liveQuote = state.tickerQuotes.firstOrNull { it.symbol.equals(stock.symbol, true) }
                    val price = liveQuote?.price ?: stock.baselinePrice
                    val pct = liveQuote?.changePct ?: 0.62
                    FinCard(
                        modifier = Modifier
                            .clickable { viewModel.openStockDetail(stock) }
                            .testTag("stock_row_${stock.symbol.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${stock.symbol} • ${stock.market}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${stock.name} • ${stock.sector}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = Formatters.formatRupees(price, showDecimals = true),
                                    style = FinMonoNumberStyle.copy(fontWeight = FontWeight.SemiBold)
                                )
                                Text(
                                    text = Formatters.formatPct(pct),
                                    style = FinMonoNumberStyle,
                                    color = if (pct >= 0) finColors.gain else finColors.loss
                                )
                            }
                        }
                    }
                }
            }

            MarketsSubView.SIGNALS -> {
                item {
                    FinCard {
                        Text("Signal Atlas — Which Stock Qualifies & Why?", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Criteria: positive 5-session move, close above 20-session SMA, positive median 5-session follow-through across ≥5 historical periods, and >50% win rate.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.FilterAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("High Volume Only (≥1.5× 20d avg)", style = MaterialTheme.typography.labelLarge)
                            }
                            Switch(
                                checked = state.signalHighVolumeOnly,
                                onCheckedChange = { viewModel.toggleSignalHighVolume(it) },
                                modifier = Modifier.testTag("signal_high_volume_switch")
                            )
                        }
                    }
                }

                val qualifying = state.signalAtlasRows.filter { it.qualifies }
                if (qualifying.isEmpty()) {
                    item {
                        FinCard(containerColor = finColors.warningSoft) {
                            Text(
                                text = "No stock currently passes every filter.",
                                style = MaterialTheme.typography.titleMedium,
                                color = finColors.warning
                            )
                            Text(
                                text = "Below are the nearest matches showing the exact criterion each stock missed (e.g., relative volume < 1.5x or win rate ≤ 50%).",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                items(state.signalAtlasRows, key = { it.symbol }) { row ->
                    FinCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${row.symbol} (${row.market})", style = MaterialTheme.typography.titleMedium)
                                Text(row.sector, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (row.qualifies) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = finColors.gain, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("QUALIFIES", style = MaterialTheme.typography.labelSmall, color = finColors.gain, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Text("WATCHLIST", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            KpiMetricTile("5d Move", Formatters.formatPct(row.fiveDayReturnPct), modifier = Modifier.weight(1f))
                            KpiMetricTile("Win Rate", "${String.format("%.0f", row.winRatePct)}% (n=${row.sampleSize})", modifier = Modifier.weight(1f))
                            KpiMetricTile("Rel. Vol", "${String.format("%.2f", row.relativeVolume)}x", modifier = Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = row.reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (row.qualifies) finColors.gain else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            MarketsSubView.ARTICLES -> {
                item {
                    val topics = listOf("All", "Markets", "Rumor Radar", "IPOs", "Mutual funds", "Earnings", "Economy")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        topics.forEach { t ->
                            FilterChip(
                                selected = state.selectedArticleTopic == t,
                                onClick = { viewModel.selectArticleTopic(t) },
                                label = { Text(t) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = state.articleSearchQuery,
                        onValueChange = { viewModel.updateArticleSearch(it) },
                        label = { Text("Filter headlines by keyword or publisher") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                val filteredArticles = state.articles.filter { art ->
                    val topicMatch = state.selectedArticleTopic == "All" || art.topic.equals(state.selectedArticleTopic, true)
                    val q = state.articleSearchQuery.trim()
                    val queryMatch = q.isBlank() || art.title.contains(q, true) || art.publisher.contains(q, true)
                    topicMatch && queryMatch
                }

                items(filteredArticles, key = { it.id }) { article ->
                    ArticleCard(
                        article = article,
                        onTestHeadline = { viewModel.testArticleHeadline(article) }
                    )
                }
            }

            MarketsSubView.PAPER_STUDIO -> {
                item {
                    PaperTradingStudioSection(state = state, viewModel = viewModel)
                }
            }

            MarketsSubView.SOURCES -> {
                item {
                    FinCard {
                        Text("Live Feed & Provider Status", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "FinSight explicitly labels every quote, headline, and fund NAV as Live, Cached, Archive, Snapshot, or Simulated — never fabricating live data.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                items(state.providerStatuses, key = { it.name }) { p ->
                    FinCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.titleMedium)
                                Text(p.purpose, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            StatusPill(p.status)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text("${p.detail} • Checked ${p.updatedAtIst}", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun ArticleCard(
    article: ArticleItem,
    onTestHeadline: () -> Unit
) {
    val context = LocalContext.current
    FinCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${article.topic} • ${article.publisher}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            StatusPill(article.status)
        }
        Spacer(Modifier.height(6.dp))
        Text(article.title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            text = article.publishedIst,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(6.dp))
        Text(article.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onTestHeadline,
                modifier = Modifier.testTag("test_headline_${article.id}")
            ) {
                Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Test this headline")
            }
            if (article.url.startsWith("https://")) {
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(article.url)))
                        }
                    }
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Source")
                }
            }
        }
    }
}

@Composable
private fun PaperTradingStudioSection(
    state: FinSightUiState,
    viewModel: FinSightViewModel
) {
    val finColors = LocalFinColors.current
    val bs = state.balanceSheet
    var selectedSymbol by remember { mutableStateOf("RELIANCE") }
    var qtyText by remember { mutableStateOf("2") }
    var alertPriceText by remember { mutableStateOf("1350") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FinCard(containerColor = finColors.heroBg) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Deterministic Paper Trading Studio", style = MaterialTheme.typography.labelMedium, color = Color(0xFF9AD9C3))
                    Text("Replay Day ${state.paperAccount.day} / 365", style = MaterialTheme.typography.headlineSmall, color = Color.White)
                }
                Button(
                    onClick = { viewModel.advancePaperReplayDay(1) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF63DDB0), contentColor = Color(0xFF04261B)),
                    modifier = Modifier.testTag("advance_replay_day_button")
                ) {
                    Icon(Icons.Filled.SkipNext, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Next Day")
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("Paper Cash", style = MaterialTheme.typography.labelSmall, color = Color(0xFFAAD2C5))
                    Text(Formatters.formatPaise(bs.cashPaise), style = FinMonoNumberStyle, color = Color.White)
                }
                Column {
                    Text("Total Equity", style = MaterialTheme.typography.labelSmall, color = Color(0xFFAAD2C5))
                    Text(Formatters.formatPaise(bs.totalEquityPaise), style = FinMonoNumberStyle, color = Color.White)
                }
                Column {
                    Text("Realized P&L", style = MaterialTheme.typography.labelSmall, color = Color(0xFFAAD2C5))
                    Text(
                        Formatters.formatPaise(bs.realizedPaise, signed = true),
                        style = FinMonoNumberStyle,
                        color = if (bs.realizedPaise >= 0) Color(0xFF63DDB0) else Color(0xFFFF8D9D)
                    )
                }
            }
        }

        FinCard {
            Text("Place Idempotent Paper Order", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DemoSeedData.studioAssets.take(10).forEach { asset ->
                    FilterChip(
                        selected = selectedSymbol == asset.symbol,
                        onClick = { selectedSymbol = asset.symbol },
                        label = { Text(asset.symbol) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            val markPaise = DemoSeedData.studioPricePaise(selectedSymbol, state.paperAccount.day)
            val heldQty = state.paperAccount.holdings[selectedSymbol]?.qty ?: 0L
            Text(
                text = "$selectedSymbol Day-${state.paperAccount.day} Price: ${Formatters.formatPaise(markPaise)} • Held: $heldQty units",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = qtyText,
                onValueChange = { qtyText = it.filter { ch -> ch.isDigit() } },
                label = { Text("Quantity (integer units)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        val q = qtyText.toLongOrNull() ?: 0L
                        viewModel.executePaperTrade(selectedSymbol, "BUY", q)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("paper_buy_button")
                ) {
                    Text("Paper BUY")
                }
                OutlinedButton(
                    onClick = {
                        val q = qtyText.toLongOrNull() ?: 0L
                        viewModel.executePaperTrade(selectedSymbol, "SELL", q)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("paper_sell_button")
                ) {
                    Text("Paper SELL")
                }
            }
        }

        // Price alerts
        FinCard {
            Text("Price Alerts", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = alertPriceText,
                    onValueChange = { alertPriceText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text("Target ₹ for $selectedSymbol") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        val target = alertPriceText.toDoubleOrNull() ?: 0.0
                        if (target > 0) viewModel.addPriceAlert(selectedSymbol, "above", target)
                    }
                ) {
                    Icon(Icons.Filled.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Set")
                }
            }
            if (state.paperAccount.alerts.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                state.paperAccount.alerts.take(4).forEach { al ->
                    Text(
                        text = "• ${al.symbol} ${al.direction} ${Formatters.formatPaise(al.targetPaise)} — " +
                            if (al.triggeredDay > 0) "TRIGGERED on Day ${al.triggeredDay}" else "Active",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (al.triggeredDay > 0) finColors.gain else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Open positions & recent receipts
        if (state.paperAccount.holdings.isNotEmpty()) {
            FinCard {
                Text("Open Paper Positions", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                state.paperAccount.holdings.values.forEach { pos ->
                    val mark = DemoSeedData.studioPricePaise(pos.symbol, state.paperAccount.day)
                    val mv = pos.qty * mark
                    val pnl = mv - pos.costPaise
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${pos.symbol} × ${pos.qty}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${Formatters.formatPaise(mv)} (${Formatters.formatPaise(pnl, signed = true)})",
                            style = FinMonoNumberStyle,
                            color = if (pnl >= 0) finColors.gain else finColors.loss
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StockDetailView(
    detail: StockDetailData,
    selectedRange: String,
    isLoading: Boolean,
    onBack: () -> Unit,
    onRangeChange: (String) -> Unit,
    onPaperBuy: (Long) -> Unit,
    onTestArticle: (ArticleItem) -> Unit
) {
    val finColors = LocalFinColors.current
    val ranges = listOf("1d" to "1D", "1mo" to "1M", "3mo" to "3M", "1y" to "1Y", "5y" to "5Y")
    val brokerageRows = remember(detail.quote.price) {
        WalletAndTaxEngine.compareDeliveryBrokerage(detail.quote.price * 10.0)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("stock_detail_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Markets")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("${detail.entry.symbol} • ${detail.entry.market}", style = MaterialTheme.typography.titleLarge)
                    Text(detail.entry.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                StatusPill(detail.quote.status)
            }
        }

        item {
            FinCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = Formatters.formatRupees(detail.quote.price, showDecimals = true),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${Formatters.formatRupees(detail.quote.change, showDecimals = true, signed = true)} (${Formatters.formatPct(detail.quote.changePct)})",
                            style = FinMonoNumberStyle,
                            color = if (detail.quote.change >= 0) finColors.gain else finColors.loss
                        )
                    }
                    Button(
                        onClick = { onPaperBuy(2L) },
                        modifier = Modifier.testTag("stock_quick_paper_buy")
                    ) {
                        Text("Paper Buy 2")
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${detail.quote.source} • ${Formatters.formatIstTimestamp(detail.quote.exchangeTimestampMillis)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ranges.forEach { (key, label) ->
                        FilterChip(
                            selected = selectedRange == key,
                            onClick = { onRangeChange(key) },
                            label = { Text(label) }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (isLoading) {
                    Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    CandlestickVolumeChart(candles = detail.candles)
                }
            }
        }

        // Quarterly Financials
        item {
            FinCard {
                Text("Quarterly Financials (₹ Crore)", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                detail.quarterlyResults.forEach { q ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(q.quarter, style = MaterialTheme.typography.labelLarge)
                        Text("Rev ₹${Formatters.formatIndianInteger(q.revenueCr.toLong())} Cr", style = FinMonoNumberStyle)
                        Text("PAT ₹${Formatters.formatIndianInteger(q.patCr.toLong())} Cr", style = FinMonoNumberStyle, color = finColors.gain)
                        Text("${String.format("%.1f", q.operatingMarginPct)}%", style = FinMonoNumberStyle)
                    }
                    HorizontalDivider(color = finColors.cardBorder)
                }
            }
        }

        // Ownership & Corporate Actions
        item {
            FinCard {
                Text("Shareholding & Corporate Actions", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                detail.institutionalOwnership.forEach { (holder, pct) ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(holder, style = MaterialTheme.typography.bodySmall)
                        Text("${String.format("%.1f", pct)}%", style = FinMonoNumberStyle)
                    }
                }
                Spacer(Modifier.height(10.dp))
                detail.corporateActions.forEach { act ->
                    Text("• ${act.date} — ${act.kind}: ${act.detail}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        // Groww vs Zerodha Delivery Brokerage Comparison
        item {
            FinCard {
                Text("Delivery Brokerage Estimate (10 Shares)", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                brokerageRows.forEach { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(row.broker, style = MaterialTheme.typography.labelLarge)
                            Text(row.note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(Formatters.formatRupees(row.totalChargesRupees, showDecimals = true), style = FinMonoNumberStyle)
                    }
                }
            }
        }

        // Company News with Test Headline CTA
        items(detail.news, key = { it.id }) { art ->
            ArticleCard(article = art, onTestHeadline = { onTestArticle(art) })
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}
