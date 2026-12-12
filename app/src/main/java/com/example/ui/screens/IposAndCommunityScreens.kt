package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.Formatters
import com.example.domain.DemoSeedData
import com.example.ui.FinSightUiState
import com.example.ui.FinSightViewModel
import com.example.ui.components.FinCard
import com.example.ui.components.KpiMetricTile
import com.example.ui.components.StatusPill
import com.example.ui.theme.FinMonoNumberStyle
import com.example.ui.theme.LocalFinColors

@Composable
fun IposScreen(
    state: FinSightUiState,
    viewModel: FinSightViewModel
) {
    val finColors = LocalFinColors.current
    val tabs = listOf("all" to "All", "open" to "Open", "upcoming" to "Upcoming", "closed" to "Closed", "listed" to "Listed", "saved" to "Watchlist", "archive" to "Archive")
    var selectedFilter by remember { mutableStateOf("all") }
    var lotsApplied by remember { mutableIntStateOf(1) }
    var retailOversubText by remember { mutableStateOf("8") }
    var selectedSimIpoId by remember { mutableStateOf(state.ipoList.firstOrNull()?.id ?: "") }

    val filtered = state.ipoList.filter { ipo ->
        when (selectedFilter) {
            "all" -> true
            "saved" -> ipo.id in state.savedIpoIds
            else -> ipo.category.equals(selectedFilter, true)
        }
    }
    val simIpo = state.ipoList.firstOrNull { it.id == selectedSimIpoId } ?: state.ipoList.first()
    val lotCost = simIpo.upperBandRupees * simIpo.lotSize * lotsApplied
    val oversub = (retailOversubText.toDoubleOrNull() ?: 8.0).coerceAtLeast(1.0)
    val allotmentOddsPct = (100.0 / oversub).coerceIn(0.1, 100.0)
    val hypotheticalListingPrice = simIpo.upperBandRupees + simIpo.gmpEstimateRupees
    val hypotheticalGain = simIpo.gmpEstimateRupees * simIpo.lotSize * lotsApplied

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
                tabs.forEach { (key, label) ->
                    FilterChip(
                        selected = selectedFilter == key,
                        onClick = { selectedFilter = key },
                        label = { Text(label) },
                        modifier = Modifier.testTag("ipo_filter_$key")
                    )
                }
            }
        }

        // Lot & Allotment + Unofficial GMP Lab
        item {
            FinCard {
                Text("IPO Lot, Allotment & Hypothetical Listing Lab", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(4.dp))
                Text("Simulating: ${simIpo.name} (${simIpo.priceBand} • ${simIpo.lotSize} shares/lot)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 2, 5, 13).forEach { l ->
                        FilterChip(selected = lotsApplied == l, onClick = { lotsApplied = l }, label = { Text("$l Lot${if (l > 1) "s" else ""}") })
                    }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = retailOversubText,
                    onValueChange = { retailOversubText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text("Retail Oversubscription Multiple (×)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    KpiMetricTile("Cash Blocked", Formatters.formatRupees(lotCost), subValue = "${simIpo.lotSize * lotsApplied} shares", modifier = Modifier.weight(1f))
                    KpiMetricTile("Est. Allotment Odds", "${String.format("%.1f", allotmentOddsPct)}%", subValue = "1 in ${String.format("%.1f", oversub)}", modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    KpiMetricTile("Hypothetical Listing", Formatters.formatRupees(hypotheticalListingPrice), subValue = "Upper + ${Formatters.formatRupees(simIpo.gmpEstimateRupees)} GMP", modifier = Modifier.weight(1f))
                    KpiMetricTile("Hypothetical Gain", Formatters.formatRupees(hypotheticalGain, signed = true), valueColor = finColors.gain, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, contentDescription = null, tint = finColors.warning, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "SEBI Disclaimer: Grey Market Premium (GMP) is unofficial, unregulated, and not a reliable indicator of actual listing price. Always read the RHP.",
                        style = MaterialTheme.typography.labelSmall,
                        color = finColors.warning
                    )
                }
            }
        }

        items(filtered, key = { it.id }) { ipo ->
            val saved = ipo.id in state.savedIpoIds
            FinCard(modifier = Modifier.clickable { selectedSimIpoId = ipo.id }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(ipo.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f, fill = false))
                            Spacer(Modifier.width(6.dp))
                            StatusPill(ipo.status)
                        }
                        Text("${ipo.symbol} • ${ipo.category.uppercase()} • Issue ${ipo.issueSizeCr}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(
                        onClick = { viewModel.toggleIpoSaved(ipo) },
                        modifier = Modifier.testTag("ipo_save_${ipo.id}")
                    ) {
                        Icon(
                            imageVector = if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                            contentDescription = if (saved) "Remove IPO from watchlist" else "Save IPO to watchlist",
                            tint = if (saved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("Band: ${ipo.priceBand} • Lot: ${ipo.lotSize} shares (Min ${Formatters.formatRupees(ipo.upperBandRupees * ipo.lotSize)})", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                Text("Open ${ipo.openDate} • Close ${ipo.closeDate} • Listing ${ipo.listingDate}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
fun CommunityScreen(
    state: FinSightUiState,
    viewModel: FinSightViewModel
) {
    val finColors = LocalFinColors.current
    val selectedPost = state.communityPosts.firstOrNull { it.id == state.selectedPostId }

    if (selectedPost != null) {
        BackHandler { viewModel.openCommunityPost(null) }
        var replyBody by remember { mutableStateOf("") }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { viewModel.openCommunityPost(null) }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to room")
                    }
                    Text("Thread Discussion", style = MaterialTheme.typography.titleLarge)
                }
            }
            item {
                FinCard {
                    Text(selectedPost.title, style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(4.dp))
                    Text("By ${selectedPost.authorName} • ${Formatters.formatIstShortTime(selectedPost.createdAtMillis)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Text(selectedPost.body, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = { viewModel.upvoteCommunityPost(selectedPost.id) }) {
                            Icon(Icons.Filled.ThumbUp, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("${selectedPost.voteCount} Upvotes")
                        }
                        OutlinedButton(onClick = { viewModel.reportCommunityPost(selectedPost.id, "Flagged for moderator review") }) {
                            Icon(Icons.Filled.Flag, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (selectedPost.reported) "Reported" else "Report")
                        }
                    }
                }
            }
            item {
                FinCard {
                    Text("Post a Reply", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = replyBody,
                        onValueChange = { replyBody = it },
                        label = { Text("Share an evidence-based perspective") },
                        modifier = Modifier.fillMaxWidth().testTag("community_reply_input")
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            if (replyBody.isNotBlank()) {
                                viewModel.addCommunityReply(selectedPost.id, replyBody)
                                replyBody = ""
                            }
                        },
                        modifier = Modifier.testTag("community_reply_submit")
                    ) {
                        Text("Reply")
                    }
                }
            }
            items(state.selectedPostReplies, key = { it.id }) { rep ->
                FinCard {
                    Text(rep.authorName, style = MaterialTheme.typography.labelLarge)
                    Text(Formatters.formatIstShortTime(rep.createdAtMillis), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    Text(rep.body, style = MaterialTheme.typography.bodyMedium)
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
        return
    }

    var newTitle by remember { mutableStateOf("") }
    var newBody by remember { mutableStateOf("") }
    var showComposer by remember { mutableStateOf(false) }

    val visiblePosts = state.communityPosts
        .filter { it.room == state.selectedCommunityRoom }
        .let { list ->
            if (state.communitySortTop) list.sortedByDescending { it.voteCount }
            else list.sortedByDescending { it.createdAtMillis }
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
                DemoSeedData.communityRooms.forEach { (key, label) ->
                    FilterChip(
                        selected = state.selectedCommunityRoom == key,
                        onClick = { viewModel.selectCommunityRoom(key) },
                        label = { Text(label) },
                        modifier = Modifier.testTag("community_room_$key")
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = !state.communitySortTop, onClick = { viewModel.toggleCommunitySort(false) }, label = { Text("Newest") })
                    FilterChip(selected = state.communitySortTop, onClick = { viewModel.toggleCommunitySort(true) }, label = { Text("Top") })
                }
                Button(
                    onClick = { showComposer = !showComposer },
                    modifier = Modifier.testTag("community_new_post_toggle")
                ) {
                    Text(if (showComposer) "Close" else "New Thread")
                }
            }
        }

        if (showComposer) {
            item {
                FinCard {
                    Text("Start a Discussion", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = newTitle,
                        onValueChange = { newTitle = it },
                        label = { Text("Title (min 3 chars)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("community_post_title_input")
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = newBody,
                        onValueChange = { newBody = it },
                        label = { Text("Body (no stock tips or guaranteed return claims)") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth().testTag("community_post_body_input")
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            viewModel.createCommunityPost(newTitle, newBody)
                            if (newTitle.trim().length >= 3 && newBody.trim().length >= 5) {
                                newTitle = ""
                                newBody = ""
                                showComposer = false
                            }
                        },
                        modifier = Modifier.testTag("community_post_publish_button")
                    ) {
                        Text("Publish Thread")
                    }
                }
            }
        }

        if (visiblePosts.isEmpty()) {
            item {
                FinCard {
                    Text("No threads in this room yet. Start the conversation above!", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        items(visiblePosts, key = { it.id }) { post ->
            FinCard(modifier = Modifier.clickable { viewModel.openCommunityPost(post.id) }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(post.authorName, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(Formatters.formatIstShortTime(post.createdAtMillis), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(4.dp))
                Text(post.title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(post.body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3)
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = finColors.cardBorder)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { viewModel.upvoteCommunityPost(post.id) }
                    ) {
                        Icon(Icons.Filled.ThumbUp, contentDescription = "Upvote", modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(4.dp))
                        Text("${post.voteCount}", style = FinMonoNumberStyle)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Forum, contentDescription = "Replies", modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(4.dp))
                        Text("${post.replyCount} replies", style = MaterialTheme.typography.labelSmall)
                    }
                    if (post.reported) {
                        Text("Flagged", style = MaterialTheme.typography.labelSmall, color = finColors.warning)
                    }
                }
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}
