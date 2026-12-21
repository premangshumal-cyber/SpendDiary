package diary

import android.content.Context
import androidx.work.*
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.*
import diary.spend.BuildConfig
import java.time.YearMonth
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await

// Firebase is optional. An unconfigured build never constructs a cloud client.
object Cloud {
    val auth by lazy { if (BuildConfig.LINKED) FirebaseAuth.getInstance() else null }
    val store by lazy {
        FirebaseFirestore.getInstance().apply {
            firestoreSettings = FirebaseFirestoreSettings.Builder()
                .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build()).build()
        }
    }
    val gate = Mutex()
    val uid get() = auth?.currentUser?.uid
    fun checkUser(owner: String) = check(owner == uid)
    fun closed(owner: String) = store.collection("closed").document(owner)
    fun expenses(owner: String) = store.collection("users").document(owner).collection("expenses")

    fun schedule(context: Context, owner: String?, periodic: Boolean = false) {
        if (owner == null || owner != uid) return
        val wm = WorkManager.getInstance(context)
        val input = workDataOf("owner" to owner)
        val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        if (periodic) {
            wm.enqueueUniquePeriodicWork("period/$owner",ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<DiaryWorker>(12,TimeUnit.HOURS)
                    .setConstraints(network).setInputData(input).build())
        }
        wm.enqueueUniqueWork("sync/$owner",ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<DiaryWorker>().setConstraints(network).setInputData(input)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS).build())
    }

    fun stop(context: Context, owner: String) {
        WorkManager.getInstance(context).apply {
            cancelUniqueWork("period/$owner")
            cancelUniqueWork("sync/$owner")
        }
    }

    suspend fun erase(repo: Repository, guest: Repository) {
        val owner = checkNotNull(repo.uid)
        checkUser(owner)
        val user = checkNotNull(auth?.currentUser)
        user.getIdToken(true).await()
        val guard = closed(owner)
        if (!guard.get(Source.SERVER).await().exists()) {
            store.runTransaction { tx ->
                checkUser(owner)
                if (!tx.get(guard).exists()) tx.set(guard,mapOf("closed" to true))
            }.await()
        }
        repo.sync.put("frozen","deleting")
        while (true) {
            checkUser(owner)
            val page = expenses(owner).limit(100).get(Source.SERVER).await()
            if (page.isEmpty) break
            store.runBatch { batch -> page.documents.forEach { batch.delete(it.reference) } }.await()
        }
        checkUser(owner)
        guest.db.ledger().forgetClaims(owner)
        repo.sync.wipe()
        user.delete().await()
    }
}

private fun DocumentSnapshot.remote(): Remote {
    fun text(k: String) = checkNotNull(getString(k))
    fun number(k: String) = checkNotNull(getLong(k))
    val key = text("id")
    check(id=="e_$key")
    val row = if (getBoolean("deleted")==true) null else Expense(key,text("date"),
        text("category"),text("type"),number("paise"),text("payment"),text("note"),
        number("created"),number("updated")).checked()
    return Remote(key,number("rev"),text("op"),row)
}

private fun Replica.fields(): Map<String,Any> {
    val data = mutableMapOf<String,Any>("id" to id,"rev" to revision+1,"op" to op,
        "deleted" to (payload==null),"changed" to FieldValue.serverTimestamp())
    payload?.checked()?.let { e ->
        data.putAll(mapOf("date" to e.date,"created" to e.created,"updated" to e.updated,
            "paise" to e.paise,"category" to e.category,"payment" to e.payment,
            "type" to e.type,"note" to e.note))
    }
    return data
}

class DiaryWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context,params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val owner = inputData.getString("owner") ?: return@withContext Result.failure()
        if (Cloud.uid!=owner) return@withContext Result.success()
        val app = applicationContext as DiaryApp
        val repo = app.diary(owner)
        val dao = repo.db.ledger()
        val log = repo.sync
        val collection = Cloud.expenses(owner)
        fun active() { check(!isStopped); Cloud.checkUser(owner) }
        suspend fun upload(batch: List<Replica>) {
            val results = Cloud.store.runTransaction { tx ->
                active()
                val docs = batch.map { tx.get(collection.document("e_"+it.id)) }
                batch.zip(docs).map { (op,doc) ->
                    val prior = if (doc.exists()) doc.remote() else null
                    when {
                        prior != null && prior.revision != op.revision -> prior
                        else -> {
                            check((prior?.revision ?: 0L)==op.revision && (prior==null || prior.row!=null))
                            active()
                            tx.set(doc.reference,op.fields())
                            Remote(op.id,op.revision+1,op.op,op.payload)
                        }
                    }
                }
            }.await()
            active()
            log.applyPage(results)
        }
        suspend fun pull() {
            // First paint today's month. The full ordered catch-up includes
            // those records again to cover edits made during this first query.
            if (dao.value("warm")==null) {
                val month = YearMonth.now().toString()
                val page = collection.whereGreaterThanOrEqualTo("date","$month-01")
                    .whereLessThanOrEqualTo("date","$month-31").limit(128).get(Source.SERVER).await()
                active()
                log.applyPage(page.documents.map { it.remote() })
                log.put("warm","1")
            }
            while (true) {
                active()
                var query = collection.orderBy("changed").orderBy(FieldPath.documentId()).limit(128)
                dao.value("cursor")?.split("/")?.let {
                    query = query.startAfter(Timestamp(it[0].toLong(),it[1].toInt()),it[2])
                }
                val docs = query.get(Source.SERVER).await().documents
                active()
                if (docs.isEmpty()) break
                val end = docs.last()
                val stamp = checkNotNull(end.getTimestamp("changed"))
                log.applyPage(docs.map { it.remote() },"${stamp.seconds}/${stamp.nanoseconds}/${end.id}")
                if (dao.value("complete")==null) log.put("status","Restore in progress · ${dao.count()} loaded")
                if (docs.size<128) break
            }
        }
        try {
            if (dao.value("frozen")!=null) return@withContext Result.success()
            log.put("status",if (dao.value("complete")==null) "Restore in progress" else "Syncing")
            if (Cloud.closed(owner).get(Source.SERVER).await().exists()) {
                active()
                log.put("frozen","closed")
                return@withContext Result.success()
            }
            // Serialize periodic and immediate sync with account deletion.
            // The worker rechecks the session at each network boundary.
            Cloud.gate.withLock {
                active()
                pull()
                log.put("complete","1")
            }
            var sent = false
            while (true) {
                val empty = Cloud.gate.withLock {
                    active()
                    val batch = dao.pending()
                    if (batch.isNotEmpty()) upload(batch)
                    batch.isEmpty()
                }
                if (empty) break
                sent = true
            }
            if (sent) Cloud.gate.withLock { active(); pull() }
            repo.db.runInTransaction {
                if (dao.remaining()==0) {
                    log.put("last",System.currentTimeMillis().toString())
                    log.put("status","All changes synced")
                } else log.put("status","Saved on this device")
            }
            Result.success()
        } catch (e: CancellationException) { throw e }
        catch (error: FirebaseFirestoreException) {
            if (owner!=Cloud.uid || isStopped) return@withContext Result.success()
            // Preserve the Room queue. Only transient transport errors should trigger rapid retries.
            val reason = when (error.code) {
                FirebaseFirestoreException.Code.UNAUTHENTICATED -> "Verify your Google account"
                FirebaseFirestoreException.Code.PERMISSION_DENIED -> "Access denied. Check your account and sync permissions."
                FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED -> "Cloud limit reached. Try again later."
                FirebaseFirestoreException.Code.FAILED_PRECONDITION -> "Check the cloud configuration"
                else -> null
            }
            log.put("status","Sync failed · Local changes kept. " + (reason ?: "Retry later."))
            if (reason == null && runAttemptCount < 6) Result.retry() else Result.success()
        }
        catch (_: Exception) {
            if (owner!=Cloud.uid || isStopped) Result.success()
            else {
                log.put("status","Sync failed · Local changes kept. Retry later.")
                if (runAttemptCount<6) Result.retry() else Result.success()
            }
        }
    }
}
