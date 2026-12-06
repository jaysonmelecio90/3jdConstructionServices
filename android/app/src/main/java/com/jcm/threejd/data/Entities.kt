package com.jcm.threejd.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * The phone's copy of the website's tables. Each row is keyed by the website's sync uuid; links to
 * other records are uuids too (projectUuid, workerUuid, ...). serverId is the website's integer id
 * (null for a record made on the phone that has not been uploaded yet).
 * Money is centavos (Long). Dates are "yyyy-MM-dd" strings exactly as the website stores them.
 * updatedAt is the website's millisecond timestamp, kept for "newest edit wins".
 */

@Entity(tableName = "clients")
data class ClientEntity(
    @PrimaryKey val uuid: String,
    val serverId: Long?,
    val name: String,
    val company: String?,
    val phone: String?,
    val email: String?,
    val address: String?,
    val notes: String?,
    val status: String,
    val updatedAt: String,
)

@Entity(tableName = "projects", indices = [Index("clientUuid")])
data class ProjectEntity(
    @PrimaryKey val uuid: String,
    val serverId: Long?,
    val name: String,
    val slug: String,
    val clientUuid: String?,
    val location: String?,
    val owner: String?,
    val contractPrice: Long?,
    val createdAt: String?,
    val updatedAt: String,
)

@Entity(tableName = "workers")
data class WorkerEntity(
    @PrimaryKey val uuid: String,
    val serverId: Long?,
    val name: String,
    val designation: String?,
    val type: String,
    val hourlyRate: Long?,
    val dailyRate: Long?,
    val phone: String?,
    val email: String?,
    val status: String,
    val updatedAt: String,
)

@Entity(tableName = "project_workers", indices = [Index("projectUuid"), Index("workerUuid")])
data class ProjectWorkerEntity(
    @PrimaryKey val uuid: String,
    val serverId: Long?,
    val projectUuid: String,
    val workerUuid: String,
    val assignedAt: String?,
    val updatedAt: String,
)

@Entity(tableName = "expenses", indices = [Index("projectUuid"), Index("entryDate"), Index("category")])
data class ExpenseEntity(
    @PrimaryKey val uuid: String,
    val serverId: Long?,
    val projectUuid: String,
    val category: String,
    val entryDate: String?,
    val entryDateRaw: String?,
    val itemName: String?,
    val payee: String?,
    val quantity: String?,
    val unitPrice: Long?,
    val amount: Long,
    val note: String?,
    val sourceSheet: String?,
    val createdAt: String?,
    val updatedAt: String,
)

@Entity(tableName = "material_items", indices = [Index("projectUuid")])
data class MaterialEntity(
    @PrimaryKey val uuid: String,
    val serverId: Long?,
    val projectUuid: String,
    val hardware: String,
    val price: Long,
    val location: String?,
    val itemDate: String?,
    val status: String,
    val updatedAt: String,
)

@Entity(tableName = "incomes", indices = [Index("projectUuid"), Index("incomeDate")])
data class IncomeEntity(
    @PrimaryKey val uuid: String,
    val serverId: Long?,
    val projectUuid: String?,
    val incomeDate: String?,
    val amount: Long,
    val payer: String?,
    val method: String?,
    val reference: String?,
    val note: String?,
    val updatedAt: String,
)

@Entity(tableName = "payroll_entries", indices = [Index("projectUuid"), Index("workerUuid"), Index("periodStart")])
data class PayrollEntity(
    @PrimaryKey val uuid: String,
    val serverId: Long?,
    val projectUuid: String?,       // null = admin / overhead payroll
    val workerUuid: String,
    val periodStart: String?,
    val periodEnd: String?,
    val rateType: String,           // "hourly" | "daily"
    val regularUnits: String,
    val regularRate: Long,
    val regularAmount: Long,
    val overtimeUnits: String,
    val overtimeRate: Long,
    val overtimeAmount: Long,
    val amount: Long,
    val note: String?,
    val updatedAt: String,
)

@Entity(tableName = "cash_advances", indices = [Index("projectUuid"), Index("workerUuid")])
data class AdvanceEntity(
    @PrimaryKey val uuid: String,
    val serverId: Long?,
    val projectUuid: String,
    val workerUuid: String?,
    val periodStart: String?,
    val periodEnd: String?,
    val amount: Long,
    val note: String?,
    val updatedAt: String,
)

@Entity(tableName = "worker_loans", indices = [Index("workerUuid"), Index("projectUuid")])
data class LoanEntity(
    @PrimaryKey val uuid: String,
    val serverId: Long?,
    val workerUuid: String,
    val projectUuid: String?,
    val loanDate: String?,
    val amount: Long,
    val note: String?,
    val updatedAt: String,
)

@Entity(tableName = "loan_payments", indices = [Index("loanUuid")])
data class LoanPaymentEntity(
    @PrimaryKey val uuid: String,
    val serverId: Long?,
    val loanUuid: String,
    val paymentDate: String?,
    val amount: Long,
    val note: String?,
    val updatedAt: String,
)

/** Single row: the company profile from the website's Settings. */
@Entity(tableName = "company")
data class CompanyEntity(
    @PrimaryKey val key: Int = 1,
    val companyName: String,
    val legalName: String?,
    val address: String?,
    val phone: String?,
    val email: String?,
    val currency: String,
    val tagline: String?,
)

/**
 * Records made on the phone, waiting to upload (used from Phase 3). A synced row whose uuid is
 * waiting here is never removed by a pull, so nothing typed offline can disappear.
 */
@Entity(tableName = "outbox", indices = [Index("entityUuid")])
data class OutboxEntity(
    @PrimaryKey(autoGenerate = true) val seq: Long = 0,
    val entityType: String,
    val entityUuid: String,
    val payload: String,
    val state: String = "PENDING",   // PENDING | NEEDS_ATTENTION
    val message: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
)
