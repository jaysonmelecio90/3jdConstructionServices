package com.jcm.threejd.sync

import android.content.Context
import androidx.room.withTransaction
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.jcm.threejd.ThreeJdApp
import com.jcm.threejd.data.AppDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Keeps the phone's copy of the website up to date.
 *  - right away inside the app (when it opens, when internet comes back, every few minutes);
 *  - a WorkManager job as the backup when the app is closed (Android may delay it).
 * A lock makes sure only one sync runs at a time.
 */
class SyncScheduler(private val context: Context) {
    private val connected = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    @Volatile private var again = false

    private val _runs = MutableStateFlow(0)
    /** Bumps after every sync attempt so screens can refresh "Last sync" / "Last error". */
    val runs: StateFlow<Int> = _runs

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    private val app get() = context.applicationContext as ThreeJdApp

    /** Sync now (in the app) and also queue the background job in case the app closes first. */
    fun requestSync() {
        syncNow()
        val req = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(connected)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(ONE_SHOT, ExistingWorkPolicy.KEEP, req)
    }

    /** Sync right away inside the app. If one is running, it runs once more after it. */
    fun syncNow() {
        scope.launch {
            if (!lock.tryLock()) { again = true; return@launch }
            try {
                do { again = false; run() } while (again)
            } finally { lock.unlock() }
        }
    }

    suspend fun runFromWorker(): Outcome = lock.withLock { run() }

    fun schedulePeriodic() {
        val req = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).setConstraints(connected).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    enum class Outcome { DONE, RETRY, SIGN_IN }

    private suspend fun run(): Outcome {
        val app = app
        val prefs = app.prefs
        if (!prefs.isSignedIn) return Outcome.DONE
        _busy.value = true
        var problem: String? = null
        val outcome = try {
            push(app)   // upload first, so the download already includes the phone's records
            pull(app)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SyncProblem) {
            problem = e.message; e.outcome
        } catch (e: Exception) {
            problem = "Cannot reach the website (${e.javaClass.simpleName}${e.message?.let { ": $it" } ?: ""})"
            Outcome.RETRY
        }
        if (outcome == Outcome.DONE) prefs.lastSyncAt = System.currentTimeMillis()
        prefs.lastSyncError = problem ?: ""
        _busy.value = false
        _runs.value++
        return outcome
    }

    private class SyncProblem(message: String, val outcome: Outcome) : Exception(message)

    /**
     * POST api/v1/sync.php?action=push with the queued records, oldest first, in batches.
     * Accepted -> removed from the queue. Refused by the website's rules -> kept, marked "needs
     * attention" with the website's reason (the person can edit or delete it). Any network or server
     * error stops here and the whole sync is retried later; nothing is lost.
     */
    private suspend fun push(app: ThreeJdApp) {
        val prefs = app.prefs
        val outbox = app.db.outbox()
        val sent = mutableSetOf<Long>()
        while (true) {
            val batch = outbox.pending(PUSH_BATCH).filter { it.seq !in sent }
            if (batch.isEmpty()) return
            val body = buildJsonObject {
                put("items", buildJsonArray {
                    batch.forEach { o ->
                        val p = runCatching { Json.parseToJsonElement(o.payload).jsonObject }.getOrDefault(JsonObject(emptyMap()))
                        add(buildJsonObject {
                            put("seq", o.seq); put("type", o.entityType); put("uuid", o.entityUuid)
                            put("op", p["op"] ?: JsonPrimitive("upsert"))
                            p["data"]?.let { put("data", it) }
                        })
                    }
                })
            }
            val req = Request.Builder().url(prefs.serverUrl + "/api/v1/sync.php?action=push")
                .header("Authorization", "Bearer ${prefs.apiToken}")
                .post(body.toString().toRequestBody(Api.JSON_TYPE)).build()
            val json = Api.client.newCall(req).execute().use { resp ->
                val text = resp.body.string()
                if (resp.code == 401) {
                    prefs.signInNeeded = true
                    throw SyncProblem("Your login has expired. Sign in again to upload your records.", Outcome.SIGN_IN)
                }
                if (!resp.isSuccessful) throw SyncProblem("Website error ${resp.code} while uploading", Outcome.RETRY)
                runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
                    ?: throw SyncProblem("The website gave an unexpected answer.", Outcome.RETRY)
            }
            val results = (json["results"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
            for (r in results) {
                val seq = r.long("seq") ?: continue
                if (batch.none { it.seq == seq }) continue
                sent += seq
                if (r.text("ok") == "true") outbox.delete(seq)
                else outbox.needsAttention(seq, r.text("error") ?: "Not accepted by the website.")
            }
            if (batch.all { it.seq in sent }.not()) throw SyncProblem("The website did not confirm every upload.", Outcome.RETRY)
        }
    }

    /** GET api/v1/sync.php?action=pull&since=<cursor>, then apply everything in one transaction. */
    private suspend fun pull(app: ThreeJdApp): Outcome {
        val prefs = app.prefs
        val cursor = prefs.syncCursor
        val url = prefs.serverUrl + "/api/v1/sync.php?action=pull" +
            (if (cursor.isNotEmpty()) "&since=" + URLEncoder.encode(cursor, "UTF-8") else "")
        val req = Request.Builder().url(url).header("Authorization", "Bearer ${prefs.apiToken}").get().build()
        val json = Api.client.newCall(req).execute().use { resp ->
            val text = resp.body.string()
            if (resp.code == 401) {
                prefs.signInNeeded = true
                throw SyncProblem("Your login has expired. Sign in again to keep the data up to date.", Outcome.SIGN_IN)
            }
            if (!resp.isSuccessful) throw SyncProblem("Website error ${resp.code}", Outcome.RETRY)
            runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
                ?: throw SyncProblem("The website gave an unexpected answer.", Outcome.RETRY)
        }
        prefs.signInNeeded = false

        val minVersion = json.long("min_app_version") ?: 0
        prefs.updateRequired = minVersion > AppUpdater.currentVersionCode(context)

        (json["user"] as? JsonObject)?.let { u ->
            u.text("role")?.let { prefs.accountRole = it }
            u.text("name")?.let { prefs.accountName = it }
        }

        val tables = json["tables"] as? JsonObject ?: throw SyncProblem("The website gave an unexpected answer.", Outcome.RETRY)
        apply(app.db, tables, json["company"] as? JsonObject)
        json.text("cursor")?.let { prefs.syncCursor = it }
        return Outcome.DONE
    }

    /** Upserts changed rows and removes rows the website no longer has (unless waiting to upload). */
    private suspend fun apply(db: AppDatabase, tables: JsonObject, company: JsonObject?) {
        val d = db.sync()
        val keep = db.outbox().pendingUuids().toSet()
        val b = PullBatch(tables, company)

        suspend fun prune(t: String, local: suspend () -> List<String>, delete: suspend (List<String>) -> Unit) {
            val alive = b.live(t) ?: return // table missing from the answer: never delete on a partial reply
            val gone = local().filter { it !in alive && it !in keep }
            gone.chunked(500).forEach { delete(it) }
        }

        db.withTransaction {
            d.clients(b.clients); d.projects(b.projects); d.workers(b.workers); d.projectWorkers(b.projectWorkers)
            // A record still waiting to upload keeps the phone's version until the website has it.
            d.expenses(b.expenses.filter { it.uuid !in keep }); d.materials(b.materials); d.incomes(b.incomes.filter { it.uuid !in keep }); d.payroll(b.payroll)
            d.advances(b.advances); d.loans(b.loans); d.loanPayments(b.loanPayments)
            b.company?.let { d.company(it) }

            prune("clients", d::clientUuids, d::deleteClients)
            prune("projects", d::projectUuids, d::deleteProjects)
            prune("workers", d::workerUuids, d::deleteWorkers)
            prune("project_workers", d::projectWorkerUuids, d::deleteProjectWorkers)
            prune("expenses", d::expenseUuids, d::deleteExpenses)
            prune("material_items", d::materialUuids, d::deleteMaterials)
            prune("incomes", d::incomeUuids, d::deleteIncomes)
            prune("payroll_entries", d::payrollUuids, d::deletePayroll)
            prune("cash_advances", d::advanceUuids, d::deleteAdvances)
            prune("worker_loans", d::loanUuids, d::deleteLoans)
            prune("loan_payments", d::loanPaymentUuids, d::deleteLoanPayments)
        }
    }

    companion object {
        const val ONE_SHOT = "sync-now"
        const val PERIODIC = "sync-periodic"
        const val PUSH_BATCH = 100
    }
}


/** Background backup: runs the same sync when Android allows it (app closed, after reboot, etc.). */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val app = context.applicationContext as ThreeJdApp

    override suspend fun doWork(): Result = when (app.sync.runFromWorker()) {
        SyncScheduler.Outcome.DONE -> Result.success()
        SyncScheduler.Outcome.RETRY -> Result.retry()
        SyncScheduler.Outcome.SIGN_IN -> Result.failure()
    }
}
