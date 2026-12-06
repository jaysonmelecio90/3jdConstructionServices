package com.jcm.threejd.data

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Writes coming from the website's pull. */
@Dao
interface SyncDao {
    @Upsert suspend fun clients(rows: List<ClientEntity>)
    @Upsert suspend fun projects(rows: List<ProjectEntity>)
    @Upsert suspend fun workers(rows: List<WorkerEntity>)
    @Upsert suspend fun projectWorkers(rows: List<ProjectWorkerEntity>)
    @Upsert suspend fun expenses(rows: List<ExpenseEntity>)
    @Upsert suspend fun materials(rows: List<MaterialEntity>)
    @Upsert suspend fun incomes(rows: List<IncomeEntity>)
    @Upsert suspend fun payroll(rows: List<PayrollEntity>)
    @Upsert suspend fun advances(rows: List<AdvanceEntity>)
    @Upsert suspend fun loans(rows: List<LoanEntity>)
    @Upsert suspend fun loanPayments(rows: List<LoanPaymentEntity>)
    @Upsert suspend fun company(row: CompanyEntity)

    // Local uuids per table, to find rows the website no longer has.
    @Query("SELECT uuid FROM clients") suspend fun clientUuids(): List<String>
    @Query("SELECT uuid FROM projects") suspend fun projectUuids(): List<String>
    @Query("SELECT uuid FROM workers") suspend fun workerUuids(): List<String>
    @Query("SELECT uuid FROM project_workers") suspend fun projectWorkerUuids(): List<String>
    @Query("SELECT uuid FROM expenses") suspend fun expenseUuids(): List<String>
    @Query("SELECT uuid FROM material_items") suspend fun materialUuids(): List<String>
    @Query("SELECT uuid FROM incomes") suspend fun incomeUuids(): List<String>
    @Query("SELECT uuid FROM payroll_entries") suspend fun payrollUuids(): List<String>
    @Query("SELECT uuid FROM cash_advances") suspend fun advanceUuids(): List<String>
    @Query("SELECT uuid FROM worker_loans") suspend fun loanUuids(): List<String>
    @Query("SELECT uuid FROM loan_payments") suspend fun loanPaymentUuids(): List<String>

    @Query("DELETE FROM clients WHERE uuid IN (:ids)") suspend fun deleteClients(ids: List<String>)
    @Query("DELETE FROM projects WHERE uuid IN (:ids)") suspend fun deleteProjects(ids: List<String>)
    @Query("DELETE FROM workers WHERE uuid IN (:ids)") suspend fun deleteWorkers(ids: List<String>)
    @Query("DELETE FROM project_workers WHERE uuid IN (:ids)") suspend fun deleteProjectWorkers(ids: List<String>)
    @Query("DELETE FROM expenses WHERE uuid IN (:ids)") suspend fun deleteExpenses(ids: List<String>)
    @Query("DELETE FROM material_items WHERE uuid IN (:ids)") suspend fun deleteMaterials(ids: List<String>)
    @Query("DELETE FROM incomes WHERE uuid IN (:ids)") suspend fun deleteIncomes(ids: List<String>)
    @Query("DELETE FROM payroll_entries WHERE uuid IN (:ids)") suspend fun deletePayroll(ids: List<String>)
    @Query("DELETE FROM cash_advances WHERE uuid IN (:ids)") suspend fun deleteAdvances(ids: List<String>)
    @Query("DELETE FROM worker_loans WHERE uuid IN (:ids)") suspend fun deleteLoans(ids: List<String>)
    @Query("DELETE FROM loan_payments WHERE uuid IN (:ids)") suspend fun deleteLoanPayments(ids: List<String>)
}

@Dao
interface OutboxDao {
    @Query("SELECT entityUuid FROM outbox") suspend fun pendingUuids(): List<String>
    @Query("SELECT COUNT(*) FROM outbox") suspend fun pendingCount(): Int
    @Query("SELECT COUNT(*) FROM outbox") fun observeCount(): Flow<Int>

    @Insert suspend fun insert(row: OutboxEntity)
    @Query("DELETE FROM outbox WHERE entityUuid = :uuid") suspend fun deleteFor(uuid: String)
    @Query("DELETE FROM outbox WHERE seq = :seq") suspend fun delete(seq: Long)
    @Query("UPDATE outbox SET state = 'NEEDS_ATTENTION', message = :message WHERE seq = :seq")
    suspend fun needsAttention(seq: Long, message: String)

    /** Oldest first, so an add always uploads before a later delete of the same record. */
    @Query("SELECT * FROM outbox WHERE state = 'PENDING' ORDER BY seq LIMIT :limit")
    suspend fun pending(limit: Int): List<OutboxEntity>

    /** Upload state per record, for the "waiting to upload" / "not accepted" marks on the lists. */
    @Query("SELECT entityUuid, state, message FROM outbox")
    fun observeStates(): Flow<List<OutboxState>>
}

data class OutboxState(val entityUuid: String, val state: String, val message: String?)

/** Single-record writes made on the phone (see data/Entries.kt). */
@Dao
interface EntryDao {
    @Upsert suspend fun expense(row: ExpenseEntity)
    @Query("DELETE FROM expenses WHERE uuid = :uuid") suspend fun deleteExpense(uuid: String)
    @Query("SELECT * FROM expenses WHERE uuid = :uuid") suspend fun expense(uuid: String): ExpenseEntity?

    @Upsert suspend fun income(row: IncomeEntity)
    @Query("DELETE FROM incomes WHERE uuid = :uuid") suspend fun deleteIncome(uuid: String)
    @Query("SELECT * FROM incomes WHERE uuid = :uuid") suspend fun income(uuid: String): IncomeEntity?
}

// ---- read models for the screens -----------------------------------------------------------

data class Totals(
    val incomeTotal: Long,
    val expenseTotal: Long,
    val payrollTotal: Long,
    val loansNet: Long,
    val advancesTotal: Long,
)

data class CategoryTotal(val category: String, val total: Long)

data class ProjectSummary(
    val uuid: String,
    val name: String,
    val location: String?,
    val owner: String?,
    val contractPrice: Long?,
    val clientName: String?,
    val expenseCount: Int,
    val expenseTotal: Long,
    val materialTotal: Long,
    val laborTotal: Long,
    val otherTotal: Long,
    val payrollTotal: Long,
    val loansTotal: Long,
    val advancesTotal: Long,
    val incomeTotal: Long,
) {
    /** Same as the website: expenses + payroll + loans (net of repayments) + cash advances. */
    val projectTotal: Long get() = expenseTotal + payrollTotal + loansTotal + advancesTotal
    val remaining: Long? get() = contractPrice?.let { it - projectTotal }
}

data class ExpenseRow(@Embedded val e: ExpenseEntity, val projectName: String?)
data class IncomeRow(@Embedded val i: IncomeEntity, val projectName: String?)
data class MonthTotal(val month: String, val total: Long)
data class MonthCategoryTotal(val month: String, val category: String, val total: Long)

@Dao
interface QueryDao {
    /**
     * Dashboard money, the same formula as the website's summary.php:
     * bank balance = income − (expenses + payroll + loans net of repayments + cash advances),
     * where each loan counts max(principal − repaid, 0).
     */
    @Query(
        """
        SELECT
          (SELECT COALESCE(SUM(amount), 0) FROM incomes) AS incomeTotal,
          (SELECT COALESCE(SUM(amount), 0) FROM expenses) AS expenseTotal,
          (SELECT COALESCE(SUM(amount), 0) FROM payroll_entries) AS payrollTotal,
          (SELECT COALESCE(SUM(MAX(l.amount - COALESCE((SELECT SUM(p.amount) FROM loan_payments p WHERE p.loanUuid = l.uuid), 0), 0)), 0)
             FROM worker_loans l) AS loansNet,
          (SELECT COALESCE(SUM(amount), 0) FROM cash_advances) AS advancesTotal
        """,
    )
    fun totals(): Flow<Totals>

    @Query("SELECT category, COALESCE(SUM(amount), 0) AS total FROM expenses GROUP BY category ORDER BY total DESC")
    fun categoryTotals(): Flow<List<CategoryTotal>>

    @Query(
        """
        SELECT substr(entryDate, 1, 7) AS month, COALESCE(SUM(amount), 0) AS total
          FROM expenses WHERE entryDate IS NOT NULL
         GROUP BY substr(entryDate, 1, 7) ORDER BY month DESC LIMIT :months
        """,
    )
    fun monthlySpend(months: Int = 6): Flow<List<MonthTotal>>

    /** Dated expenses per month and category (charts). [project] null = all projects. */
    @Query(
        """
        SELECT substr(entryDate, 1, 7) AS month, category, COALESCE(SUM(amount), 0) AS total
          FROM expenses
         WHERE entryDate IS NOT NULL AND (:project IS NULL OR projectUuid = :project)
         GROUP BY substr(entryDate, 1, 7), category
        """,
    )
    fun monthlyByCategory(project: String?): Flow<List<MonthCategoryTotal>>

    /** Dated income per month (charts). */
    @Query(
        """
        SELECT substr(incomeDate, 1, 7) AS month, COALESCE(SUM(amount), 0) AS total
          FROM incomes
         WHERE incomeDate IS NOT NULL AND (:project IS NULL OR projectUuid = :project)
         GROUP BY substr(incomeDate, 1, 7)
        """,
    )
    fun monthlyIncome(project: String?): Flow<List<MonthTotal>>

    @Query("SELECT COUNT(*) FROM expenses WHERE entryDate IS NULL AND (:project IS NULL OR projectUuid = :project)")
    fun undatedExpenses(project: String?): Flow<Int>

    @Query(
        """
        SELECT p.uuid, p.name, p.location, p.owner, p.contractPrice, c.name AS clientName,
          (SELECT COUNT(*) FROM expenses e WHERE e.projectUuid = p.uuid) AS expenseCount,
          (SELECT COALESCE(SUM(amount), 0) FROM expenses e WHERE e.projectUuid = p.uuid) AS expenseTotal,
          (SELECT COALESCE(SUM(amount), 0) FROM expenses e WHERE e.projectUuid = p.uuid AND e.category = 'material') AS materialTotal,
          (SELECT COALESCE(SUM(amount), 0) FROM expenses e WHERE e.projectUuid = p.uuid AND e.category = 'labor') AS laborTotal,
          (SELECT COALESCE(SUM(amount), 0) FROM expenses e WHERE e.projectUuid = p.uuid AND e.category NOT IN ('material', 'labor')) AS otherTotal,
          (SELECT COALESCE(SUM(amount), 0) FROM payroll_entries x WHERE x.projectUuid = p.uuid) AS payrollTotal,
          (SELECT COALESCE(SUM(MAX(l.amount - COALESCE((SELECT SUM(lp.amount) FROM loan_payments lp WHERE lp.loanUuid = l.uuid), 0), 0)), 0)
             FROM worker_loans l WHERE l.projectUuid = p.uuid) AS loansTotal,
          (SELECT COALESCE(SUM(amount), 0) FROM cash_advances a WHERE a.projectUuid = p.uuid) AS advancesTotal,
          (SELECT COALESCE(SUM(amount), 0) FROM incomes i WHERE i.projectUuid = p.uuid) AS incomeTotal
        FROM projects p LEFT JOIN clients c ON c.uuid = p.clientUuid
        ORDER BY expenseTotal DESC, p.name COLLATE NOCASE
        """,
    )
    fun projectSummaries(): Flow<List<ProjectSummary>>

    @Query("SELECT uuid, name FROM projects ORDER BY name COLLATE NOCASE")
    fun projectNames(): Flow<List<ProjectName>>

    @Query(
        """
        SELECT e.*, p.name AS projectName FROM expenses e LEFT JOIN projects p ON p.uuid = e.projectUuid
        WHERE (:project IS NULL OR e.projectUuid = :project)
          AND (:category IS NULL OR e.category = :category)
          AND (:q = '' OR e.itemName LIKE '%' || :q || '%' OR e.payee LIKE '%' || :q || '%' OR e.note LIKE '%' || :q || '%')
        ORDER BY e.entryDate IS NULL, e.entryDate DESC, e.serverId IS NULL DESC, e.serverId DESC
        LIMIT :limit
        """,
    )
    fun expenses(project: String?, category: String?, q: String, limit: Int): Flow<List<ExpenseRow>>

    @Query(
        """
        SELECT COALESCE(SUM(e.amount), 0) FROM expenses e
        WHERE (:project IS NULL OR e.projectUuid = :project)
          AND (:category IS NULL OR e.category = :category)
          AND (:q = '' OR e.itemName LIKE '%' || :q || '%' OR e.payee LIKE '%' || :q || '%' OR e.note LIKE '%' || :q || '%')
        """,
    )
    fun expensesTotal(project: String?, category: String?, q: String): Flow<Long>

    @Query(
        """
        SELECT COUNT(*) FROM expenses e
        WHERE (:project IS NULL OR e.projectUuid = :project)
          AND (:category IS NULL OR e.category = :category)
          AND (:q = '' OR e.itemName LIKE '%' || :q || '%' OR e.payee LIKE '%' || :q || '%' OR e.note LIKE '%' || :q || '%')
        """,
    )
    fun expensesCount(project: String?, category: String?, q: String): Flow<Int>

    @Query(
        """
        SELECT i.*, p.name AS projectName FROM incomes i LEFT JOIN projects p ON p.uuid = i.projectUuid
        WHERE (:project IS NULL OR i.projectUuid = :project)
        ORDER BY i.incomeDate IS NULL, i.incomeDate DESC, i.serverId IS NULL DESC, i.serverId DESC
        LIMIT :limit
        """,
    )
    fun incomes(project: String?, limit: Int): Flow<List<IncomeRow>>

    @Query("SELECT * FROM projects WHERE uuid = :uuid")
    fun project(uuid: String): Flow<ProjectEntity?>

    @Query("SELECT * FROM material_items WHERE projectUuid = :project ORDER BY itemDate IS NULL, itemDate DESC, hardware COLLATE NOCASE")
    fun materials(project: String): Flow<List<MaterialEntity>>

    @Query(
        """
        SELECT w.* FROM project_workers pw JOIN workers w ON w.uuid = pw.workerUuid
        WHERE pw.projectUuid = :project ORDER BY w.name COLLATE NOCASE
        """,
    )
    fun projectWorkers(project: String): Flow<List<WorkerEntity>>

    @Query("SELECT * FROM company WHERE `key` = 1")
    fun company(): Flow<CompanyEntity?>

    /** The project's Material List, for picking an item on the expense form (fills price and supplier). */
    @Query("SELECT * FROM material_items WHERE projectUuid = :project AND status = 'active' ORDER BY hardware COLLATE NOCASE")
    fun activeMaterials(project: String): Flow<List<MaterialEntity>>

    /** Payees used before, most used first, for the expense form's suggestions. */
    @Query(
        """
        SELECT payee FROM expenses WHERE payee IS NOT NULL AND payee <> ''
        GROUP BY payee COLLATE NOCASE ORDER BY COUNT(*) DESC LIMIT 300
        """,
    )
    fun payees(): Flow<List<String>>

    /** Payers used before, most used first, for the income form's suggestions. */
    @Query(
        """
        SELECT payer FROM incomes WHERE payer IS NOT NULL AND payer <> ''
        GROUP BY payer COLLATE NOCASE ORDER BY COUNT(*) DESC LIMIT 300
        """,
    )
    fun payers(): Flow<List<String>>

    /** The client of a project, the likely payer (pre-filled on a new income). */
    @Query("SELECT c.name FROM projects p JOIN clients c ON c.uuid = p.clientUuid WHERE p.uuid = :project")
    suspend fun clientOf(project: String): String?
}

data class ProjectName(val uuid: String, val name: String)
