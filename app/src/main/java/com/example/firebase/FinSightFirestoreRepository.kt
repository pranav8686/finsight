package com.example.firebase

import android.content.Context
import com.example.R
import com.example.core.Formatters
import com.example.domain.CommunityPostItem
import com.example.domain.CommunityReplyItem
import com.example.domain.DecisionJournalEntry
import com.example.domain.FundDisclosureRecord
import com.example.domain.HoldingRecord
import com.example.domain.IpoRecord
import com.example.domain.PaperAccountSnapshot
import com.example.domain.PaperPosition
import com.example.domain.PaperTradeReceipt
import com.example.domain.PriceAlertRecord
import com.example.domain.WalletFlowRecord
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

/**
 * Cloud Firestore repository strictly bound to the provisioned named database
 * (R.string.firestore_database_id). All mutations align with firestore.rules.
 */
class FinSightFirestoreRepository(context: Context) {

    private val db: FirebaseFirestore =
        FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))

    private val estimate = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    suspend fun ensureUserProfileAndPaperAccount(
        uid: String,
        displayName: String,
        email: String?
    ): Result<Unit> {
        return try {
            val uRef = userDoc(uid)
            val uSnap = uRef.get().await()
            if (!uSnap.exists()) {
                val profile = mutableMapOf<String, Any>(
                    "uid" to uid,
                    "displayName" to displayName.ifBlank { "FinSight Investor" }.take(80),
                    "preferredLanguage" to "en",
                    "darkTheme" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (!email.isNullOrBlank()) profile["email"] = email.take(160)
                uRef.set(profile).await()
            }

            val paperRef = uRef.collection("paperAccount").document("state")
            val paperSnap = paperRef.get().await()
            if (!paperSnap.exists()) {
                paperRef.set(
                    mapOf(
                        "cashPaise" to 10_000_000L,
                        "contributedPaise" to 10_000_000L,
                        "realizedPaise" to 0L,
                        "day" to 12,
                        "lastLedgerRef" to "init",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$uid")
            Result.failure(e)
        }
    }

    fun observeHoldings(uid: String): Flow<List<HoldingRecord>> {
        val path = "users/$uid/holdings"
        return userDoc(uid).collection("holdings")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    val symbol = doc.getString("symbol") ?: return@mapNotNull null
                    HoldingRecord(
                        id = doc.id,
                        market = doc.getString("market") ?: "NSE",
                        symbol = symbol,
                        name = doc.getString("name") ?: symbol,
                        sector = doc.getString("sector") ?: "Equity",
                        quantity = doc.getDouble("quantity") ?: 0.0,
                        averagePrice = doc.getDouble("averagePrice") ?: 0.0,
                        markPrice = doc.getDouble("markPrice") ?: 0.0,
                        asOf = doc.getString("asOf") ?: "2026-12-06",
                        targetWeight = doc.getDouble("targetWeight") ?: 0.0
                    )
                }
            }
            .catch { e ->
                handleFirestoreError(e, OperationType.LIST, path)
                emit(emptyList())
            }
    }

    suspend fun saveHolding(uid: String, holding: HoldingRecord): Result<Unit> {
        val id = holding.id.ifBlank { "h_${UUID.randomUUID().toString().replace("-", "").take(12)}" }
        val path = "users/$uid/holdings/$id"
        return try {
            val ref = userDoc(uid).collection("holdings").document(id)
            val existing = ref.get().await()
            val payload = mapOf(
                "market" to holding.market,
                "symbol" to holding.symbol.uppercase().take(40),
                "name" to holding.name.take(140),
                "sector" to holding.sector.take(80),
                "quantity" to holding.quantity,
                "averagePrice" to holding.averagePrice,
                "markPrice" to holding.markPrice,
                "asOf" to holding.asOf.take(32),
                "targetWeight" to holding.targetWeight.coerceIn(0.0, 100.0),
                "createdAt" to (existing.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteHolding(uid: String, holdingId: String): Result<Unit> {
        val path = "users/$uid/holdings/$holdingId"
        return try {
            userDoc(uid).collection("holdings").document(holdingId).delete().await()
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeDisclosures(uid: String): Flow<List<FundDisclosureRecord>> {
        val path = "users/$uid/disclosures"
        return userDoc(uid).collection("disclosures")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    val fund = doc.getString("fund") ?: return@mapNotNull null
                    val symbol = doc.getString("symbol") ?: return@mapNotNull null
                    FundDisclosureRecord(
                        id = doc.id,
                        fundName = fund,
                        symbol = symbol,
                        weightPct = doc.getDouble("weight") ?: 0.0,
                        disclosureDate = doc.getString("disclosureDate") ?: "2026-11-30"
                    )
                }
            }
            .catch { e ->
                handleFirestoreError(e, OperationType.LIST, path)
                emit(emptyList())
            }
    }

    suspend fun saveDisclosure(uid: String, disc: FundDisclosureRecord): Result<Unit> {
        val id = disc.id.ifBlank { "d_${UUID.randomUUID().toString().replace("-", "").take(12)}" }
        val path = "users/$uid/disclosures/$id"
        return try {
            userDoc(uid).collection("disclosures").document(id).set(
                mapOf(
                    "fund" to disc.fundName.take(140),
                    "symbol" to disc.symbol.uppercase().take(40),
                    "weight" to disc.weightPct.coerceIn(0.01, 100.0),
                    "disclosureDate" to disc.disclosureDate.take(32),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    fun observeDecisions(uid: String): Flow<List<DecisionJournalEntry>> {
        val path = "users/$uid/decisions"
        return userDoc(uid).collection("decisions")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    val ts = doc.getTimestamp("createdAt", estimate)?.toDate()?.time ?: System.currentTimeMillis()
                    DecisionJournalEntry(
                        id = doc.id,
                        day = (doc.getLong("day") ?: 12L).toInt(),
                        symbol = doc.getString("symbol") ?: "",
                        choice = doc.getString("choice") ?: "",
                        reason = doc.getString("reason") ?: "",
                        createdIst = Formatters.formatIstShortTime(ts)
                    )
                }
            }
            .catch { e ->
                handleFirestoreError(e, OperationType.LIST, path)
                emit(emptyList())
            }
    }

    suspend fun addDecision(uid: String, day: Int, symbol: String, choice: String, reason: String): Result<Unit> {
        val id = "dec_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val path = "users/$uid/decisions/$id"
        return try {
            userDoc(uid).collection("decisions").document(id).set(
                mapOf(
                    "day" to day.coerceIn(0, 365),
                    "symbol" to symbol.uppercase().take(40),
                    "choice" to choice.take(40),
                    "reason" to reason.take(400),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    /**
     * Loads full paper account state + holdings + trades + wallet flows + alerts from Firestore.
     */
    suspend fun loadPaperAccount(uid: String): Result<PaperAccountSnapshot> {
        val path = "users/$uid/paperAccount/state"
        return try {
            val stateDoc = userDoc(uid).collection("paperAccount").document("state").get().await()
            val holdingsSnap = userDoc(uid).collection("paperHoldings").get().await()
            val tradesSnap = userDoc(uid).collection("paperTrades")
                .orderBy("createdAt", Query.Direction.DESCENDING).limit(50).get().await()
            val flowsSnap = userDoc(uid).collection("walletFlows")
                .orderBy("createdAt", Query.Direction.DESCENDING).limit(50).get().await()
            val alertsSnap = userDoc(uid).collection("alerts").get().await()

            val holdings = holdingsSnap.documents.mapNotNull { doc ->
                val sym = doc.getString("symbol") ?: return@mapNotNull null
                val qty = doc.getLong("qty") ?: 0L
                if (qty <= 0L) return@mapNotNull null
                sym to PaperPosition(sym, qty, doc.getLong("costPaise") ?: 0L)
            }.toMap()

            val trades = tradesSnap.documents.mapNotNull { doc ->
                val ts = doc.getTimestamp("createdAt", estimate)?.toDate()?.time ?: System.currentTimeMillis()
                PaperTradeReceipt(
                    token = doc.getString("token") ?: doc.id,
                    day = (doc.getLong("day") ?: 12L).toInt(),
                    symbol = doc.getString("symbol") ?: return@mapNotNull null,
                    side = doc.getString("side") ?: "BUY",
                    qty = doc.getLong("qty") ?: 0L,
                    pricePaise = doc.getLong("pricePaise") ?: 0L,
                    cashAfterPaise = doc.getLong("cashAfterPaise") ?: 0L,
                    realizedPaise = doc.getLong("realizedPaise") ?: 0L,
                    timestampIst = Formatters.formatIstShortTime(ts)
                )
            }

            val flows = flowsSnap.documents.mapNotNull { doc ->
                val ts = doc.getTimestamp("createdAt", estimate)?.toDate()?.time ?: System.currentTimeMillis()
                WalletFlowRecord(
                    reference = doc.getString("reference") ?: doc.id,
                    amountPaise = doc.getLong("amountPaise") ?: 0L,
                    kind = doc.getString("kind") ?: "deposit",
                    balanceAfterPaise = doc.getLong("balanceAfterPaise") ?: 0L,
                    paymentId = doc.getString("paymentId") ?: "",
                    orderId = doc.getString("orderId") ?: "",
                    timestampIst = Formatters.formatIstShortTime(ts)
                )
            }

            val alerts = alertsSnap.documents.mapNotNull { doc ->
                PriceAlertRecord(
                    id = doc.id,
                    symbol = doc.getString("symbol") ?: return@mapNotNull null,
                    direction = doc.getString("direction") ?: "above",
                    targetPaise = doc.getLong("targetPaise") ?: 0L,
                    triggeredDay = (doc.getLong("triggeredDay") ?: 0L).toInt()
                )
            }

            val snapshot = PaperAccountSnapshot(
                cashPaise = stateDoc.getLong("cashPaise") ?: 10_000_000L,
                contributedPaise = stateDoc.getLong("contributedPaise") ?: 10_000_000L,
                realizedPaise = stateDoc.getLong("realizedPaise") ?: 0L,
                day = (stateDoc.getLong("day") ?: 12L).toInt(),
                lastLedgerRef = stateDoc.getString("lastLedgerRef") ?: "init",
                holdings = holdings,
                trades = trades,
                walletFlows = flows,
                alerts = alerts
            )
            Result.success(snapshot)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    /**
     * Atomically commits a paper trade + updated paperAccount/state + updated paperHoldings/{symbol}.
     * Satisfies zero-trust Firestore rules requiring a newly created paperTrades/{token} doc.
     */
    suspend fun commitPaperTrade(
        uid: String,
        newState: PaperAccountSnapshot,
        receipt: PaperTradeReceipt
    ): Result<Unit> {
        val path = "users/$uid/paperTrades/${receipt.token}"
        return try {
            val batch = db.batch()
            val uRef = userDoc(uid)
            val tradeRef = uRef.collection("paperTrades").document(receipt.token)
            val stateRef = uRef.collection("paperAccount").document("state")
            val posRef = uRef.collection("paperHoldings").document(receipt.symbol)

            batch.set(
                tradeRef,
                mapOf(
                    "token" to receipt.token,
                    "day" to receipt.day,
                    "symbol" to receipt.symbol,
                    "side" to receipt.side,
                    "qty" to receipt.qty,
                    "pricePaise" to receipt.pricePaise,
                    "cashAfterPaise" to receipt.cashAfterPaise,
                    "realizedPaise" to receipt.realizedPaise,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                stateRef,
                mapOf(
                    "cashPaise" to newState.cashPaise,
                    "realizedPaise" to newState.realizedPaise,
                    "lastLedgerRef" to receipt.token,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            val updatedPos = newState.holdings[receipt.symbol]
            if (updatedPos == null || updatedPos.qty <= 0L) {
                batch.delete(posRef)
            } else {
                batch.set(
                    posRef,
                    mapOf(
                        "symbol" to updatedPos.symbol,
                        "qty" to updatedPos.qty,
                        "costPaise" to updatedPos.costPaise,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    /**
     * Atomically commits an idempotent deposit/withdrawal/razorpay_test flow + updated paperAccount/state.
     */
    suspend fun commitWalletFlow(
        uid: String,
        newState: PaperAccountSnapshot,
        flow: WalletFlowRecord
    ): Result<Unit> {
        val path = "users/$uid/walletFlows/${flow.reference}"
        return try {
            val batch = db.batch()
            val uRef = userDoc(uid)
            val flowRef = uRef.collection("walletFlows").document(flow.reference)
            val stateRef = uRef.collection("paperAccount").document("state")

            val payload = mutableMapOf<String, Any>(
                "reference" to flow.reference,
                "amountPaise" to flow.amountPaise,
                "kind" to flow.kind,
                "balanceAfterPaise" to flow.balanceAfterPaise,
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (flow.paymentId.isNotBlank()) payload["paymentId"] = flow.paymentId.take(100)
            if (flow.orderId.isNotBlank()) payload["orderId"] = flow.orderId.take(100)

            batch.set(flowRef, payload)
            batch.update(
                stateRef,
                mapOf(
                    "cashPaise" to newState.cashPaise,
                    "contributedPaise" to newState.contributedPaise,
                    "lastLedgerRef" to flow.reference,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateReplayDay(uid: String, day: Int): Result<Unit> {
        val path = "users/$uid/paperAccount/state"
        return try {
            userDoc(uid).collection("paperAccount").document("state").update(
                mapOf(
                    "day" to day.coerceIn(1, 365),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun savePriceAlert(uid: String, alert: PriceAlertRecord): Result<Unit> {
        val path = "users/$uid/alerts/${alert.id}"
        return try {
            userDoc(uid).collection("alerts").document(alert.id).set(
                mapOf(
                    "symbol" to alert.symbol.uppercase().take(40),
                    "direction" to alert.direction,
                    "targetPaise" to alert.targetPaise,
                    "triggeredDay" to alert.triggeredDay,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleSavedIpo(uid: String, ipo: IpoRecord, save: Boolean): Result<Unit> {
        val path = "users/$uid/savedIpos/${ipo.id}"
        return try {
            val ref = userDoc(uid).collection("savedIpos").document(ipo.id)
            if (save) {
                ref.set(
                    mapOf(
                        "name" to ipo.name.take(140),
                        "symbol" to ipo.symbol.take(40),
                        "band" to ipo.priceBand.take(60),
                        "lot" to ipo.lotSize,
                        "openDate" to ipo.openDate,
                        "closeDate" to ipo.closeDate,
                        "listingDate" to ipo.listingDate,
                        "url" to ipo.sourceUrl.take(300),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.delete().await()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeSavedIpoIds(uid: String): Flow<Set<String>> {
        val path = "users/$uid/savedIpos"
        return userDoc(uid).collection("savedIpos")
            .snapshots()
            .map { snap -> snap.documents.map { it.id }.toSet() }
            .catch { e ->
                handleFirestoreError(e, OperationType.LIST, path)
                emit(emptySet())
            }
    }

    // --- Community Rooms ---

    fun observeCommunityPosts(room: String): Flow<List<CommunityPostItem>> {
        val path = "communityPosts"
        return db.collection("communityPosts")
            .whereEqualTo("room", room)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(40)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    val ts = doc.getTimestamp("createdAt", estimate)?.toDate()?.time ?: System.currentTimeMillis()
                    CommunityPostItem(
                        id = doc.id,
                        room = doc.getString("room") ?: room,
                        authorId = doc.getString("authorId") ?: "",
                        authorName = doc.getString("authorName") ?: "Investor",
                        title = doc.getString("title") ?: return@mapNotNull null,
                        body = doc.getString("body") ?: "",
                        voteCount = (doc.getLong("voteCount") ?: 0L).toInt(),
                        replyCount = (doc.getLong("replyCount") ?: 0L).toInt(),
                        reported = doc.getBoolean("reported") ?: false,
                        createdAtMillis = ts
                    )
                }
            }
            .catch { e ->
                handleFirestoreError(e, OperationType.LIST, path)
                emit(emptyList())
            }
    }

    suspend fun createCommunityPost(
        room: String,
        authorId: String,
        authorName: String,
        title: String,
        body: String
    ): Result<Unit> {
        val id = "post_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val path = "communityPosts/$id"
        return try {
            db.collection("communityPosts").document(id).set(
                mapOf(
                    "room" to room,
                    "authorId" to authorId,
                    "authorName" to authorName.ifBlank { "FinSight Investor" }.take(80),
                    "title" to title.trim().take(120),
                    "body" to body.trim().take(2000),
                    "voteCount" to 0,
                    "replyCount" to 0,
                    "reported" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun upvoteCommunityPost(postId: String, uid: String): Result<Unit> {
        val path = "communityPosts/$postId"
        return try {
            val postRef = db.collection("communityPosts").document(postId)
            val voteRef = postRef.collection("votes").document(uid)
            val voteSnap = voteRef.get().await()
            val postSnap = postRef.get().await()
            val currentVotes = (postSnap.getLong("voteCount") ?: 0L).toInt()
            val batch = db.batch()
            if (voteSnap.exists()) {
                batch.delete(voteRef)
                batch.update(
                    postRef,
                    mapOf(
                        "voteCount" to (currentVotes - 1).coerceAtLeast(0),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.set(voteRef, mapOf("voterId" to uid, "createdAt" to FieldValue.serverTimestamp()))
                batch.update(
                    postRef,
                    mapOf(
                        "voteCount" to currentVotes + 1,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun addCommunityReply(
        postId: String,
        authorId: String,
        authorName: String,
        body: String
    ): Result<Unit> {
        val replyId = "rep_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val path = "communityPosts/$postId/replies/$replyId"
        return try {
            val postRef = db.collection("communityPosts").document(postId)
            val postSnap = postRef.get().await()
            val count = (postSnap.getLong("replyCount") ?: 0L).toInt()
            val batch = db.batch()
            batch.set(
                postRef.collection("replies").document(replyId),
                mapOf(
                    "postId" to postId,
                    "authorId" to authorId,
                    "authorName" to authorName.ifBlank { "Investor" }.take(80),
                    "body" to body.trim().take(1000),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                postRef,
                mapOf(
                    "replyCount" to count + 1,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    fun observeCommunityReplies(postId: String): Flow<List<CommunityReplyItem>> {
        val path = "communityPosts/$postId/replies"
        return db.collection("communityPosts").document(postId)
            .collection("replies")
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    val ts = doc.getTimestamp("createdAt", estimate)?.toDate()?.time ?: System.currentTimeMillis()
                    CommunityReplyItem(
                        id = doc.id,
                        postId = postId,
                        authorId = doc.getString("authorId") ?: "",
                        authorName = doc.getString("authorName") ?: "Investor",
                        body = doc.getString("body") ?: return@mapNotNull null,
                        createdAtMillis = ts
                    )
                }
            }
            .catch { e ->
                handleFirestoreError(e, OperationType.LIST, path)
                emit(emptyList())
            }
    }

    suspend fun reportCommunityPost(postId: String, reporterId: String, reason: String): Result<Unit> {
        val reportId = "rpt_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val path = "communityReports/$reportId"
        return try {
            val postRef = db.collection("communityPosts").document(postId)
            val reportRef = db.collection("communityReports").document(reportId)
            val batch = db.batch()
            batch.set(
                reportRef,
                mapOf(
                    "postId" to postId,
                    "reporterId" to reporterId,
                    "reason" to reason.trim().take(300),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                postRef,
                mapOf(
                    "reported" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }
}
