@file:Suppress("DataClassDefaultValues", "DataClassTypedIDs")

package com.ivy.domain.statement

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject

enum class StatementTransactionType { INCOME, EXPENSE, TRANSFER }
enum class StatementDebtDirection { PAYABLE, RECEIVABLE }
enum class StatementLoanRecordType { INCREASE, DECREASE }
enum class StatementPlannedPaymentStatus { UPCOMING, DUE, OVERDUE, PAID }

data class StatementLoanRecord(
    val occurredAt: Instant,
    val amount: BigDecimal,
    val convertedAmount: BigDecimal?,
    val interest: Boolean,
    val type: StatementLoanRecordType,
)

data class StatementLoan(
    val id: UUID,
    val name: String,
    val direction: StatementDebtDirection,
    val assetCode: String,
    val principal: BigDecimal,
    val records: List<StatementLoanRecord>,
    val createdAt: Instant? = null,
)

data class StatementDebt(
    val loanId: UUID,
    val name: String,
    val direction: StatementDebtDirection,
    val assetCode: String,
    val principalAndIncreases: BigDecimal,
    val principalRepaid: BigDecimal,
    val outstanding: BigDecimal,
)

data class StatementPlannedPayment(
    val transactionId: UUID,
    val title: String?,
    val type: StatementTransactionType,
    val accountId: UUID,
    val amount: StatementMoney,
    val dueDate: Instant,
    val status: StatementPlannedPaymentStatus,
    val completedAt: Instant? = null,
)

data class StatementMoney(val assetCode: String, val amount: BigDecimal) {
    init {
        require(assetCode.isNotBlank()) { "Asset code must not be blank" }
        require(amount >= BigDecimal.ZERO) { "Statement amount must not be negative" }
    }
    val normalizedAssetCode: String get() = assetCode.trim().uppercase()
}

data class StatementTransaction(
    val id: UUID,
    val type: StatementTransactionType,
    val occurredAt: Instant,
    val settled: Boolean,
    val sourceAccountId: UUID,
    val sourceAmount: StatementMoney,
    val destinationAccountId: UUID? = null,
    val destinationAmount: StatementMoney? = null,
    val categoryId: UUID? = null,
    val isPlannedPayment: Boolean = false,
)

data class AccountStatementBalance(
    val opening: Map<String, BigDecimal>,
    val movement: Map<String, BigDecimal>,
    val closing: Map<String, BigDecimal>,
)

data class StatementTransfer(
    val occurredAt: Instant,
    val sourceAccountId: UUID,
    val destinationAccountId: UUID,
    val sourceAmount: StatementMoney,
    val destinationAmount: StatementMoney,
)

data class DailyStatement(
    val date: LocalDate,
    val zoneId: String,
    val periodStart: Instant,
    val periodEndExclusive: Instant,
    val generatedAt: Instant,
    val transactionCount: Int,
    val income: Map<String, BigDecimal>,
    val expenditure: Map<String, BigDecimal>,
    val accountIncome: Map<UUID, Map<String, BigDecimal>>,
    val accountExpenditure: Map<UUID, Map<String, BigDecimal>>,
    val transfersOut: Map<String, BigDecimal>,
    val transfersIn: Map<String, BigDecimal>,
    val transferDetails: List<StatementTransfer>,
    val categoryExpenditure: Map<UUID?, Map<String, BigDecimal>>,
    val accountBalances: Map<UUID, AccountStatementBalance>,
    /** Human-readable account labels for presentation; never expose UUIDs as names. */
    val accountNames: Map<UUID, String> = emptyMap(),
    val debtPayable: Map<String, BigDecimal> = emptyMap(),
    val debtReceivable: Map<String, BigDecimal> = emptyMap(),
    val debtDetails: List<StatementDebt> = emptyList(),
    val plannedPayments: List<StatementPlannedPayment> = emptyList(),
    /** Malformed transfers excluded from this statement day's totals. */
    val skippedCount: Int = 0,
    /** Accounts the user has left out of the total balance. */
    val excludedAccountIds: Set<UUID> = emptySet(),
)

private fun StatementTransaction.isBrokenTransfer(): Boolean =
    type == StatementTransactionType.TRANSFER &&
        (destinationAccountId == null || destinationAccountId == sourceAccountId || destinationAmount == null)

/**
 * Pure calculation. Opening balances must be supplied by the caller as at the
 * start of the period. Assets are kept separate and are never implicitly FX-converted.
 * Like Ivy's account balances, only settled (paid) transactions count.
 */
class DailyStatementCalculator @Inject constructor() {
    /**
     * Derives the ledger opening position from all transactions before
     * the requested local-day boundary. Ivy's current account schema has no
     * separate opening-balance field, so this follows the existing ledger model.
     */
    fun calculateOpeningBalances(
        date: LocalDate,
        zoneId: ZoneId,
        transactions: Iterable<StatementTransaction>,
    ): Map<UUID, Map<String, BigDecimal>> {
        val start = date.atStartOfDay(zoneId).toInstant()
        val balances = mutableMapOf<UUID, MutableMap<String, BigDecimal>>()

        fun apply(accountId: UUID, money: StatementMoney, positive: Boolean) {
            val asset = money.normalizedAssetCode
            val delta = if (positive) money.amount else money.amount.negate()
            val account = balances.getOrPut(accountId) { mutableMapOf() }
            account[asset] = (account[asset] ?: BigDecimal.ZERO).add(delta)
        }

        transactions.forEach { transaction ->
            if (!transaction.settled || transaction.isBrokenTransfer()) return@forEach
            if (transaction.occurredAt >= start) return@forEach
            when (transaction.type) {
                StatementTransactionType.INCOME ->
                    apply(transaction.sourceAccountId, transaction.sourceAmount, true)
                StatementTransactionType.EXPENSE ->
                    apply(transaction.sourceAccountId, transaction.sourceAmount, false)
                StatementTransactionType.TRANSFER -> {
                    val destinationId = requireNotNull(transaction.destinationAccountId) {
                        "Transfer ${transaction.id} has no destination account"
                    }
                    require(destinationId != transaction.sourceAccountId) {
                        "Transfer ${transaction.id} cannot transfer to the same account"
                    }
                    val destinationAmount = requireNotNull(transaction.destinationAmount) {
                        "Transfer ${transaction.id} has no destination amount"
                    }
                    apply(transaction.sourceAccountId, transaction.sourceAmount, false)
                    apply(destinationId, destinationAmount, true)
                }
            }
        }
        return balances.mapValues { (_, values) -> values.toMap() }
    }

    @Suppress("CyclomaticComplexMethod")
    fun calculate(
        date: LocalDate,
        zoneId: ZoneId,
        generatedAt: Instant,
        transactions: Iterable<StatementTransaction>,
        openingBalances: Map<UUID, Map<String, BigDecimal>> = emptyMap(),
        loans: List<StatementLoan> = emptyList(),
        plannedPayments: List<StatementPlannedPayment> = emptyList(),
    ): DailyStatement {
        val start = date.atStartOfDay(zoneId).toInstant()
        val endExclusive = date.plusDays(1).atStartOfDay(zoneId).toInstant()
        val income = mutableMapOf<String, BigDecimal>()
        val expenditure = mutableMapOf<String, BigDecimal>()
        val accountIncome = mutableMapOf<UUID, MutableMap<String, BigDecimal>>()
        val accountExpenditure = mutableMapOf<UUID, MutableMap<String, BigDecimal>>()
        val transfersOut = mutableMapOf<String, BigDecimal>()
        val transfersIn = mutableMapOf<String, BigDecimal>()
        val transferDetails = mutableListOf<StatementTransfer>()
        val categoryExpenditure = mutableMapOf<UUID?, MutableMap<String, BigDecimal>>()
        val movements = mutableMapOf<UUID, MutableMap<String, BigDecimal>>()
        var count = 0

        fun add(target: MutableMap<String, BigDecimal>, money: StatementMoney) {
            val asset = money.normalizedAssetCode
            target[asset] = (target[asset] ?: BigDecimal.ZERO).add(money.amount)
        }
        fun move(accountId: UUID, money: StatementMoney, positive: Boolean) {
            val asset = money.normalizedAssetCode
            val signed = if (positive) money.amount else money.amount.negate()
            val accountMovement = movements.getOrPut(accountId) { mutableMapOf() }
            accountMovement[asset] = (accountMovement[asset] ?: BigDecimal.ZERO).add(signed)
        }

        transactions.forEach { transaction ->
            if (!transaction.settled || transaction.isBrokenTransfer()) return@forEach
            if (transaction.occurredAt < start || transaction.occurredAt >= endExclusive) {
                return@forEach
            }

            count++
            when (transaction.type) {
                StatementTransactionType.INCOME -> {
                    add(income, transaction.sourceAmount)
                    val accountTotals = accountIncome.getOrPut(transaction.sourceAccountId) {
                        mutableMapOf()
                    }
                    add(accountTotals, transaction.sourceAmount)
                    move(transaction.sourceAccountId, transaction.sourceAmount, true)
                }
                StatementTransactionType.EXPENSE -> {
                    add(expenditure, transaction.sourceAmount)
                    val accountTotals = accountExpenditure.getOrPut(transaction.sourceAccountId) {
                        mutableMapOf()
                    }
                    add(accountTotals, transaction.sourceAmount)
                    val categoryTotals = categoryExpenditure.getOrPut(transaction.categoryId) {
                        mutableMapOf()
                    }
                    add(categoryTotals, transaction.sourceAmount)
                    move(transaction.sourceAccountId, transaction.sourceAmount, false)
                }
                StatementTransactionType.TRANSFER -> {
                    val destinationId = requireNotNull(transaction.destinationAccountId) {
                        "Transfer ${transaction.id} has no destination account"
                    }
                    require(destinationId != transaction.sourceAccountId) {
                        "Transfer ${transaction.id} cannot transfer to the same account"
                    }
                    val destinationAmount = requireNotNull(transaction.destinationAmount) {
                        "Transfer ${transaction.id} has no destination amount"
                    }
                    add(transfersOut, transaction.sourceAmount)
                    add(transfersIn, destinationAmount)
                    transferDetails += StatementTransfer(
                        occurredAt = transaction.occurredAt,
                        sourceAccountId = transaction.sourceAccountId,
                        destinationAccountId = destinationId,
                        sourceAmount = transaction.sourceAmount,
                        destinationAmount = destinationAmount,
                    )
                    move(transaction.sourceAccountId, transaction.sourceAmount, false)
                    move(destinationId, destinationAmount, true)
                }
            }
        }

        val debtPayable = mutableMapOf<String, BigDecimal>()
        val debtReceivable = mutableMapOf<String, BigDecimal>()
        val debtDetails = loans.mapNotNull { loan ->
            if (loan.createdAt != null && loan.createdAt >= endExclusive) return@mapNotNull null
            val asset = loan.assetCode.trim().uppercase()
            val records = loan.records.filter { it.occurredAt < endExclusive }
            val total = records.filter {
                it.type == StatementLoanRecordType.INCREASE && !it.interest
            }
                .fold(loan.principal) { sum, record ->
                    sum.add(record.convertedAmount ?: record.amount)
                }
            val repaid = records.filter {
                it.type == StatementLoanRecordType.DECREASE && !it.interest
            }.fold(BigDecimal.ZERO) { sum, record ->
                sum.add(record.convertedAmount ?: record.amount)
            }
            val outstanding = total.subtract(repaid).max(BigDecimal.ZERO)
            val target = if (loan.direction == StatementDebtDirection.PAYABLE) {
                debtPayable
            } else {
                debtReceivable
            }
            target[asset] = (target[asset] ?: BigDecimal.ZERO).add(outstanding)
            StatementDebt(
                loanId = loan.id,
                name = loan.name,
                direction = loan.direction,
                assetCode = asset,
                principalAndIncreases = total,
                principalRepaid = repaid,
                outstanding = outstanding,
            )
        }.filter { it.outstanding > BigDecimal.ZERO }

        val accountIds = openingBalances.keys + movements.keys
        val accountResults = accountIds.associateWith { accountId ->
            val opening = openingBalances[accountId].orEmpty().mapKeys { it.key.trim().uppercase() }
            val movement = movements[accountId].orEmpty().toMap()
            val closing = (opening.keys + movement.keys).associateWith { asset ->
                (opening[asset] ?: BigDecimal.ZERO).add(movement[asset] ?: BigDecimal.ZERO)
            }
            AccountStatementBalance(opening, movement, closing)
        }

        return DailyStatement(
            date = date,
            zoneId = zoneId.id,
            periodStart = start,
            periodEndExclusive = endExclusive,
            generatedAt = generatedAt,
            transactionCount = count,
            income = income.toMap(),
            expenditure = expenditure.toMap(),
            accountIncome = accountIncome.mapValues { it.value.toMap() },
            accountExpenditure = accountExpenditure.mapValues { it.value.toMap() },
            transfersOut = transfersOut.toMap(),
            transfersIn = transfersIn.toMap(),
            transferDetails = transferDetails.toList(),
            categoryExpenditure = categoryExpenditure.mapValues { it.value.toMap() },
            accountBalances = accountResults,
            debtPayable = debtPayable.toMap(),
            debtReceivable = debtReceivable.toMap(),
            debtDetails = debtDetails,
            skippedCount = transactions.count {
                it.settled && it.occurredAt >= start && it.occurredAt < endExclusive && it.isBrokenTransfer()
            },
            // Payments completed before this day belong to earlier statements.
            plannedPayments = plannedPayments.filter { it.completedAt?.let { done -> done >= start } ?: true }
                .map { payment ->
                val status = when {
                    payment.completedAt != null && payment.completedAt < endExclusive ->
                        StatementPlannedPaymentStatus.PAID
                    payment.dueDate < start -> StatementPlannedPaymentStatus.OVERDUE
                    payment.dueDate < endExclusive -> StatementPlannedPaymentStatus.DUE
                    else -> StatementPlannedPaymentStatus.UPCOMING
                }
                payment.copy(status = status)
            }.sortedWith(compareBy<StatementPlannedPayment> { it.dueDate }.thenBy { it.title.orEmpty() }),
        )
    }
}
