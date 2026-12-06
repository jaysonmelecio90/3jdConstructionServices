package com.jcm.threejd.sync

import com.jcm.threejd.data.AdvanceEntity
import com.jcm.threejd.data.ClientEntity
import com.jcm.threejd.data.CompanyEntity
import com.jcm.threejd.data.ExpenseEntity
import com.jcm.threejd.data.IncomeEntity
import com.jcm.threejd.data.LoanEntity
import com.jcm.threejd.data.LoanPaymentEntity
import com.jcm.threejd.data.MaterialEntity
import com.jcm.threejd.data.PayrollEntity
import com.jcm.threejd.data.ProjectEntity
import com.jcm.threejd.data.ProjectWorkerEntity
import com.jcm.threejd.data.WorkerEntity
import com.jcm.threejd.domain.Money
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Turns one pull answer (api/v1/sync.php?action=pull) into phone rows. Pure functions, so they are
 * unit-tested against a real answer from the website (see PullMappingTest).
 * A row missing a required link (e.g. an expense whose project is gone) is skipped, never invented.
 */
class PullBatch(private val tables: JsonObject, company: JsonObject?) {
    private fun rows(t: String) = ((tables[t] as? JsonObject)?.get("rows") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }

    /** uuids that still exist on the website, per table; null when the table is missing from the answer. */
    fun live(t: String): Set<String>? =
        ((tables[t] as? JsonObject)?.get("live") as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }?.toSet()

    val clients = rows("clients").map { r ->
        ClientEntity(r.uuid(), r.long("id"), r.text("name") ?: "", r.text("company"), r.text("phone"), r.text("email"),
            r.text("address"), r.text("notes"), r.text("status") ?: "active", r.updated())
    }
    val projects = rows("projects").map { r ->
        ProjectEntity(r.uuid(), r.long("id"), r.text("name") ?: "", r.text("slug") ?: "", r.text("client_uuid"),
            r.text("location"), r.text("owner"), r.money("contract_price"), r.text("created_at"), r.updated())
    }
    val workers = rows("workers").map { r ->
        WorkerEntity(r.uuid(), r.long("id"), r.text("name") ?: "", r.text("designation"), r.text("type") ?: "field",
            r.money("hourly_rate"), r.money("daily_rate"), r.text("phone"), r.text("email"), r.text("status") ?: "active", r.updated())
    }
    val projectWorkers = rows("project_workers").mapNotNull { r ->
        val p = r.text("project_uuid") ?: return@mapNotNull null
        val w = r.text("worker_uuid") ?: return@mapNotNull null
        ProjectWorkerEntity(r.uuid(), r.long("id"), p, w, r.text("assigned_at"), r.updated())
    }
    val expenses = rows("expenses").mapNotNull { r ->
        val p = r.text("project_uuid") ?: return@mapNotNull null
        ExpenseEntity(r.uuid(), r.long("id"), p, r.text("category") ?: "other", r.text("entry_date"), r.text("entry_date_raw"),
            r.text("item_name"), r.text("payee"), r.text("quantity"), r.money("unit_price"), r.money("amount") ?: 0,
            r.text("note"), r.text("source_sheet"), r.text("created_at"), r.updated())
    }
    val materials = rows("material_items").mapNotNull { r ->
        val p = r.text("project_uuid") ?: return@mapNotNull null
        MaterialEntity(r.uuid(), r.long("id"), p, r.text("hardware") ?: "", r.money("price") ?: 0, r.text("location"),
            r.text("item_date"), r.text("status") ?: "active", r.updated())
    }
    val incomes = rows("incomes").map { r ->
        IncomeEntity(r.uuid(), r.long("id"), r.text("project_uuid"), r.text("income_date"), r.money("amount") ?: 0,
            r.text("payer"), r.text("method"), r.text("reference"), r.text("note"), r.updated())
    }
    val payroll = rows("payroll_entries").mapNotNull { r ->
        val w = r.text("worker_uuid") ?: return@mapNotNull null
        PayrollEntity(r.uuid(), r.long("id"), r.text("project_uuid"), w, r.text("period_start"), r.text("period_end"),
            r.text("rate_type") ?: "daily", r.text("regular_units") ?: "0", r.money("regular_rate") ?: 0, r.money("regular_amount") ?: 0,
            r.text("overtime_units") ?: "0", r.money("overtime_rate") ?: 0, r.money("overtime_amount") ?: 0,
            r.money("amount") ?: 0, r.text("note"), r.updated())
    }
    val advances = rows("cash_advances").mapNotNull { r ->
        val p = r.text("project_uuid") ?: return@mapNotNull null
        AdvanceEntity(r.uuid(), r.long("id"), p, r.text("worker_uuid"), r.text("period_start"), r.text("period_end"),
            r.money("amount") ?: 0, r.text("note"), r.updated())
    }
    val loans = rows("worker_loans").mapNotNull { r ->
        val w = r.text("worker_uuid") ?: return@mapNotNull null
        LoanEntity(r.uuid(), r.long("id"), w, r.text("project_uuid"), r.text("loan_date"), r.money("amount") ?: 0, r.text("note"), r.updated())
    }
    val loanPayments = rows("loan_payments").mapNotNull { r ->
        val l = r.text("loan_uuid") ?: return@mapNotNull null
        LoanPaymentEntity(r.uuid(), r.long("id"), l, r.text("payment_date"), r.money("amount") ?: 0, r.text("note"), r.updated())
    }
    val company: CompanyEntity? = company?.let { c ->
        CompanyEntity(1, c.text("company_name") ?: "3J & D Construction", c.text("legal_name"), c.text("address"),
            c.text("phone"), c.text("email"), c.text("currency") ?: "PHP", c.text("tagline"))
    }
}

// The website sends strings, numbers or null.
internal fun JsonObject.text(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
internal fun JsonObject.long(k: String): Long? = text(k)?.toLongOrNull()
internal fun JsonObject.money(k: String): Long? = Money.parse(text(k))
private fun JsonObject.uuid(): String = text("uuid") ?: error("row without uuid")
private fun JsonObject.updated(): String = text("updated_at") ?: ""
