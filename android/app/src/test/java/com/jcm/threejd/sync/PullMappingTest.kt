package com.jcm.threejd.sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Maps a real answer from the website (captured from api/v1/sync.php?action=pull, see
 * src/test/resources) and checks every row arrives with the right money, compared with totals the
 * website computed straight from its database (pull-expected.json).
 */
class PullMappingTest {
    private fun resource(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()
    private val pull = Json.parseToJsonElement(resource("pull-sample.json")).jsonObject
    private val expected = Json.parseToJsonElement(resource("pull-expected.json")).jsonObject
    private val batch = PullBatch(pull["tables"] as JsonObject, pull["company"] as? JsonObject)

    private fun exp(table: String, key: String) = expected[table]!!.jsonObject[key]!!.jsonPrimitive.long

    @Test fun everyRowIsMapped() {
        mapOf(
            "clients" to batch.clients.size, "projects" to batch.projects.size, "workers" to batch.workers.size,
            "project_workers" to batch.projectWorkers.size, "expenses" to batch.expenses.size,
            "material_items" to batch.materials.size, "incomes" to batch.incomes.size, "payroll_entries" to batch.payroll.size,
            "cash_advances" to batch.advances.size, "worker_loans" to batch.loans.size, "loan_payments" to batch.loanPayments.size,
        ).forEach { (table, mapped) -> assertEquals("rows mapped for $table", exp(table, "rows"), mapped.toLong()) }
    }

    @Test fun moneyIsExact() {
        assertEquals(exp("projects", "cents"), batch.projects.sumOf { it.contractPrice ?: 0 })
        assertEquals(exp("expenses", "cents"), batch.expenses.sumOf { it.amount })
        assertEquals(exp("material_items", "cents"), batch.materials.sumOf { it.price })
        assertEquals(exp("incomes", "cents"), batch.incomes.sumOf { it.amount })
        assertEquals(exp("payroll_entries", "cents"), batch.payroll.sumOf { it.amount })
        assertEquals(exp("cash_advances", "cents"), batch.advances.sumOf { it.amount })
        assertEquals(exp("worker_loans", "cents"), batch.loans.sumOf { it.amount })
        assertEquals(exp("loan_payments", "cents"), batch.loanPayments.sumOf { it.amount })
    }

    @Test fun liveListsAreComplete() {
        listOf("clients", "projects", "workers", "expenses", "incomes", "payroll_entries", "worker_loans").forEach { t ->
            assertEquals("live uuids for $t", exp(t, "live"), (batch.live(t)?.size ?: -1).toLong())
        }
        assertEquals(null, batch.live("no_such_table"))
    }

    @Test fun linksPointAtRealRecords() {
        val projectIds = batch.live("projects")!!
        val workerIds = batch.live("workers")!!
        batch.expenses.forEach { assertTrue("expense ${it.uuid} -> project", it.projectUuid in projectIds) }
        batch.materials.forEach { assertTrue("material -> project", it.projectUuid in projectIds) }
        batch.payroll.forEach { p ->
            assertTrue("payroll -> worker", p.workerUuid in workerIds)
            p.projectUuid?.let { assertTrue("payroll -> project", it in projectIds) }
        }
        batch.loans.forEach { assertTrue("loan -> worker", it.workerUuid in workerIds) }
        // Payroll keeps its regular / overtime split.
        batch.payroll.forEach { assertEquals(it.amount, it.regularAmount + it.overtimeAmount) }
    }

    @Test fun companyAndUuidsLookRight() {
        assertNotNull(batch.company)
        batch.expenses.forEach { assertTrue(Regex("^[0-9a-f-]{36}$").matches(it.uuid)) }
        batch.expenses.forEach { assertTrue("updated_at present", it.updatedAt.isNotEmpty()) }
    }
}
