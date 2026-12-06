package com.jcm.threejd.data

import androidx.room.withTransaction
import com.jcm.threejd.domain.Money
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Records typed on the phone. Each save changes the phone's copy right away (so it shows in every
 * list and total, even offline) and queues the same change in the outbox in one transaction; the
 * sync uploads the queue before it downloads. Only the newest queued change per record is kept.
 */
object Entries {
    const val EXPENSE = "expense"

    suspend fun saveExpense(db: AppDatabase, e: ExpenseEntity) = db.withTransaction {
        db.entries().expense(e)
        queue(db, EXPENSE, e.uuid, "upsert", expensePayload(e))
    }

    /** Always uploads the delete, even for a record never uploaded: the website ignores unknown ids. */
    suspend fun deleteExpense(db: AppDatabase, uuid: String) = db.withTransaction {
        db.entries().deleteExpense(uuid)
        queue(db, EXPENSE, uuid, "delete", null)
    }

    const val INCOME = "income"

    suspend fun saveIncome(db: AppDatabase, i: IncomeEntity) = db.withTransaction {
        db.entries().income(i)
        queue(db, INCOME, i.uuid, "upsert", incomePayload(i))
    }

    suspend fun deleteIncome(db: AppDatabase, uuid: String) = db.withTransaction {
        db.entries().deleteIncome(uuid)
        queue(db, INCOME, uuid, "delete", null)
    }

    fun incomePayload(i: IncomeEntity): JsonObject = buildJsonObject {
        put("project_uuid", i.projectUuid)
        put("income_date", i.incomeDate)
        put("amount", Money.toDecimal(i.amount))
        put("payer", i.payer)
        put("method", i.method)
        put("reference", i.reference)
        put("note", i.note)
    }

    private suspend fun queue(db: AppDatabase, type: String, uuid: String, op: String, data: JsonObject?) {
        db.outbox().deleteFor(uuid)
        val payload = buildJsonObject {
            put("op", op)
            if (data != null) put("data", data)
        }
        db.outbox().insert(OutboxEntity(entityType = type, entityUuid = uuid, payload = payload.toString()))
    }

    /** The website's field names and decimal strings (api/lib/sync_push.php). */
    fun expensePayload(e: ExpenseEntity): JsonObject = buildJsonObject {
        put("project_uuid", e.projectUuid)
        put("category", e.category)
        put("entry_date", e.entryDate)
        put("item_name", e.itemName)
        put("payee", e.payee)
        put("quantity", e.quantity)
        put("unit_price", e.unitPrice?.let { Money.toDecimal(it) })
        put("amount", Money.toDecimal(e.amount))
        put("note", e.note)
    }
}
