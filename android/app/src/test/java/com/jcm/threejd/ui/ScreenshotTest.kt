package com.jcm.threejd.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.jcm.threejd.ThreeJdApp
import com.jcm.threejd.sync.PullBatch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the real screens to PNG files in app/build/screens/ so the design can be checked without
 * a phone. Only runs when asked:  gradlew testDebugUnitTest -Pscreens=1 --tests "*ScreenshotTest"
 * Data: the anonymised pull answer in src/test/resources.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h2400dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var app: ThreeJdApp
    private lateinit var busiestProject: String

    @Before fun setUp() {
        assumeTrue("screenshots only with -Pscreens=1", System.getProperty("screens") == "1")
        app = ApplicationProvider.getApplicationContext()
        app.prefs.accountName = "Jayson Melecio"
        val pull = Json.parseToJsonElement(javaClass.classLoader!!.getResource("pull-sample.json")!!.readText()).jsonObject
        val b = PullBatch(pull["tables"] as JsonObject, pull["company"] as? JsonObject)
        busiestProject = b.expenses.groupingBy { it.projectUuid }.eachCount().maxBy { it.value }.key
        runBlocking {
            val d = app.db.sync()
            d.clients(b.clients); d.projects(b.projects); d.workers(b.workers); d.projectWorkers(b.projectWorkers)
            d.expenses(b.expenses); d.materials(b.materials); d.incomes(b.incomes); d.payroll(b.payroll)
            d.advances(b.advances); d.loans(b.loans); d.loanPayments(b.loanPayments)
            b.company?.let { d.company(it.copy(companyName = "3J & D Construction Services")) }
        }
    }

    private fun shot(name: String, dark: Boolean = false, screen: @androidx.compose.runtime.Composable (Nav) -> Unit) {
        val nav = Nav()
        compose.setContent {
            ThreeJdTheme(dark = dark) { CompositionLocalProvider(LocalApp provides app) { androidx.compose.material3.Surface { screen(nav) } } }
        }
        compose.waitForIdle()
        Thread.sleep(400) // let Room deliver the first results
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screens/$name.png")
    }

    @Test fun dashboard() = shot("1-dashboard") { DashboardScreen(it) }
    @Test fun dashboardDark() = shot("1-dashboard-dark", dark = true) { DashboardScreen(it) }
    @Test fun projects() = shot("2-projects") { ProjectsScreen(it) }
    @Test fun projectDetail() = shot("3-project-detail") { ProjectDetailScreen(it, busiestProject) }
    @Test fun expenses() = shot("4-expenses") { ExpensesScreen(it, null) }
    @Test fun income() = shot("5-income") { IncomeScreen(it) }
    @Test fun addExpense() = shot("6-add-expense") { ExpenseFormScreen(it, null, busiestProject) }
    @Test fun editExpense() {
        // An expense typed on the phone and not yet uploaded: the form, and its mark on the list.
        val e = runBlocking {
            val first = app.db.query().expenses(busiestProject, "material", "", 1).first().first().e
            val mine = first.copy(uuid = "00000000-0000-4000-8000-000000000001", serverId = null, entryDate = "2026-12-07", note = "Delivered to site")
            com.jcm.threejd.data.Entries.saveExpense(app.db, mine); mine
        }
        shot("7-edit-expense") { ExpenseFormScreen(it, e.uuid, null) }
    }
    @Test fun expensesWithPending() {
        runBlocking {
            val first = app.db.query().expenses(busiestProject, "material", "", 1).first().first().e
            com.jcm.threejd.data.Entries.saveExpense(app.db, first.copy(uuid = "00000000-0000-4000-8000-000000000002", serverId = null, entryDate = "2099-01-01"))
        }
        shot("8-expenses-pending") { ExpensesScreen(it, null) }
    }
    @Test fun addIncome() = shot("9-add-income") { IncomeFormScreen(it, null, busiestProject) }
    @Test fun incomeWithPending() {
        runBlocking {
            com.jcm.threejd.data.Entries.saveIncome(app.db, com.jcm.threejd.data.IncomeEntity(
                "00000000-0000-4000-8000-000000000003", null, busiestProject, "2099-01-01", 150_000_00, "Client payment", "GCash", "TX-0001", null, ""))
        }
        shot("10-income-pending") { IncomeScreen(it) }
    }
}
