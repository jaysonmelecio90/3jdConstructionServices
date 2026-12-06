package com.jcm.threejd.sync

import androidx.test.core.app.ApplicationProvider
import com.jcm.threejd.ThreeJdApp
import com.jcm.threejd.data.Entries
import com.jcm.threejd.data.ExpenseEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

/**
 * End to end against a TEST copy of the website (never the live one):
 *   gradlew testDebugUnitTest --tests "*LiveSyncTest" -Plive=http://10.0.2.2:8090 -PliveToken=tjd_...
 * Add an expense on the phone -> sync -> the website has it -> edit -> delete -> gone on the website.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LiveSyncTest {
    @Test fun addEditDeleteRoundTrip() = runBlocking {
        val server = System.getProperty("live").orEmpty()
        assumeTrue("live sync test only with -Plive=<test server>", server.isNotEmpty())
        val app = ApplicationProvider.getApplicationContext<ThreeJdApp>()
        app.prefs.serverUrl = server
        app.prefs.apiToken = System.getProperty("liveToken").orEmpty()
        app.prefs.accountEmail = "live-test@example.invalid"

        assertEquals(SyncScheduler.Outcome.DONE, app.sync.runFromWorker()) // first full download
        val project = app.db.query().projectSummaries().first().first().uuid

        val uuid = UUID.randomUUID().toString()
        val e = ExpenseEntity(uuid, null, project, "material", "2026-12-07", "2026-12-07", "ZZ phone test cement", "ZZ phone hardware",
            "10", 25_000, 250_000, "made by LiveSyncTest", "manual", null, "")
        Entries.saveExpense(app.db, e)
        assertEquals(1, app.db.outbox().pendingCount())

        assertEquals(SyncScheduler.Outcome.DONE, app.sync.runFromWorker())
        assertEquals("queue empties after upload", 0, app.db.outbox().pendingCount())
        val back = app.db.entries().expense(uuid)
        assertNotNull("website id arrives with the next download", back?.serverId)
        assertEquals(250_000L, back!!.amount)
        assertTrue("material joins the Material List",
            app.db.query().activeMaterials(project).first().any { it.hardware == "ZZ phone test cement" })

        Entries.saveExpense(app.db, back.copy(amount = 260_000, unitPrice = 26_000))
        assertEquals(SyncScheduler.Outcome.DONE, app.sync.runFromWorker())
        assertEquals(260_000L, app.db.entries().expense(uuid)!!.amount)
        assertEquals(back.serverId, app.db.entries().expense(uuid)!!.serverId)

        Entries.deleteExpense(app.db, uuid)
        assertEquals(SyncScheduler.Outcome.DONE, app.sync.runFromWorker())
        assertEquals(0, app.db.outbox().pendingCount())
        assertNull("stays deleted after the next download", app.db.entries().expense(uuid))
        println("LIVE_OK uuid=$uuid serverId=${back.serverId}")

        // Income: with a project, then moved to "no project", then deleted.
        val iu = UUID.randomUUID().toString()
        val inc = com.jcm.threejd.data.IncomeEntity(iu, null, project, "2026-12-07", 1_234_56, "ZZ phone test payer", "GCash", "ZZ-REF", null, "")
        Entries.saveIncome(app.db, inc)
        assertEquals(SyncScheduler.Outcome.DONE, app.sync.runFromWorker())
        assertEquals(0, app.db.outbox().pendingCount())
        val ib = app.db.entries().income(iu)
        assertNotNull("income gets its website id", ib?.serverId)
        assertEquals(1_234_56L, ib!!.amount)

        Entries.saveIncome(app.db, ib.copy(projectUuid = null, amount = 2_000_00))
        assertEquals(SyncScheduler.Outcome.DONE, app.sync.runFromWorker())
        assertNull(app.db.entries().income(iu)!!.projectUuid)
        assertEquals(2_000_00L, app.db.entries().income(iu)!!.amount)

        Entries.deleteIncome(app.db, iu)
        assertEquals(SyncScheduler.Outcome.DONE, app.sync.runFromWorker())
        assertNull(app.db.entries().income(iu))
        println("LIVE_INCOME_OK uuid=$iu serverId=${ib.serverId}")
    }
}
