@file:Suppress("ArgumentListWrapping", "Wrapping")

package com.ivy.domain.statement

import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

class DailyStatementCalculatorTest {
    private val calculator = DailyStatementCalculator()
    private val date = LocalDate.parse("2026-12-23")
    private val zone = ZoneId.of("Africa/Accra")
    private val generatedAt = Instant.parse("2026-12-24T00:05:00Z")
    private val accountA = UUID.fromString("00000000-0000-0000-0000-000000000001")
    private val accountB = UUID.fromString("00000000-0000-0000-0000-000000000002")
    private val foodCategory = UUID.fromString("00000000-0000-0000-0000-000000000010")
    private fun money(value: String, asset: String = "GHS") = StatementMoney(asset, BigDecimal(value))

    @Test
    fun incomeExpenseAndTransferReconcileWithoutCountingTransferAsExpenditure() {
        val transactions = listOf(
            StatementTransaction(UUID.randomUUID(), StatementTransactionType.INCOME,
                Instant.parse("2026-12-23T08:00:00Z"), true, accountA, money("100.00")),
            StatementTransaction(UUID.randomUUID(), StatementTransactionType.EXPENSE,
                Instant.parse("2026-12-23T10:00:00Z"), true, accountA, money("25.50"),
                categoryId = foodCategory),
            StatementTransaction(UUID.randomUUID(), StatementTransactionType.TRANSFER,
                Instant.parse("2026-12-23T12:00:00Z"), true, accountA, money("20.00"),
                accountB, money("20.00")),
        )
        val result = calculator.calculate(date, zone, generatedAt, transactions,
            openingBalances = mapOf(accountA to mapOf("GHS" to BigDecimal("50.00"))))
        assertEquals(BigDecimal("100.00"), result.income["GHS"])
        assertEquals(BigDecimal("25.50"), result.expenditure["GHS"])
        assertEquals(BigDecimal("100.00"), result.accountIncome[accountA]?.get("GHS"))
        assertEquals(BigDecimal("25.50"), result.accountExpenditure[accountA]?.get("GHS"))
        assertEquals(BigDecimal("20.00"), result.transfersOut["GHS"])
        assertEquals(BigDecimal("20.00"), result.transfersIn["GHS"])
        assertEquals(1, result.transferDetails.size)
        assertEquals(accountA, result.transferDetails.single().sourceAccountId)
        assertEquals(accountB, result.transferDetails.single().destinationAccountId)
        assertEquals(3, result.transactionCount)
        // Account movement includes income, expenditure and the outgoing transfer:
        // 100.00 - 25.50 - 20.00 = 54.50.
        assertEquals(BigDecimal("54.50"), result.accountBalances[accountA]?.movement?.get("GHS"))
        assertEquals(BigDecimal("104.50"), result.accountBalances[accountA]?.closing?.get("GHS"))
        assertEquals(BigDecimal("20.00"), result.accountBalances[accountB]?.closing?.get("GHS"))
        assertEquals(BigDecimal("25.50"), result.categoryExpenditure[foodCategory]?.get("GHS"))
    }

    @Test
    fun excludesTransactionsOutsideLocalDayAndUnsettledTransactions() {
        val transactions = listOf(
            StatementTransaction(UUID.randomUUID(), StatementTransactionType.EXPENSE,
                Instant.parse("2026-12-23T23:59:59Z"), true, accountA, money("5.00")),
            StatementTransaction(UUID.randomUUID(), StatementTransactionType.EXPENSE,
                Instant.parse("2026-12-24T00:00:00Z"), true, accountA, money("7.00")),
            StatementTransaction(UUID.randomUUID(), StatementTransactionType.INCOME,
                Instant.parse("2026-12-23T11:00:00Z"), false, accountA, money("99.00")),
        )
        val result = calculator.calculate(date, zone, generatedAt, transactions)
        assertEquals(1, result.transactionCount)
        assertEquals(BigDecimal("5.00"), result.expenditure["GHS"])
    }

    @Test
    fun calculatesOutstandingBorrowedAndLentBalancesWithoutCountingInterestAsPrincipal() {
        val borrowedId = UUID.randomUUID()
        val lentId = UUID.randomUUID()
        val loans = listOf(
            StatementLoan(
                id = borrowedId,
                name = "Personal loan",
                direction = StatementDebtDirection.PAYABLE,
                assetCode = "GHS",
                principal = BigDecimal("100.00"),
                records = listOf(
                    StatementLoanRecord(
                        occurredAt = Instant.parse("2026-12-23T09:00:00Z"),
                        amount = BigDecimal("20.00"),
                        convertedAmount = BigDecimal("20.00"),
                        interest = false,
                        type = StatementLoanRecordType.DECREASE,
                    ),
                    StatementLoanRecord(
                        occurredAt = Instant.parse("2026-12-23T10:00:00Z"),
                        amount = BigDecimal("5.00"),
                        convertedAmount = BigDecimal("5.00"),
                        interest = true,
                        type = StatementLoanRecordType.DECREASE,
                    ),
                    StatementLoanRecord(
                        occurredAt = Instant.parse("2026-12-23T11:00:00Z"),
                        amount = BigDecimal("10.00"),
                        convertedAmount = BigDecimal("10.00"),
                        interest = false,
                        type = StatementLoanRecordType.INCREASE,
                    ),
                    StatementLoanRecord(
                        occurredAt = Instant.parse("2026-12-23T11:30:00Z"),
                        amount = BigDecimal("7.00"),
                        convertedAmount = BigDecimal("7.00"),
                        interest = true,
                        type = StatementLoanRecordType.INCREASE,
                    ),
                ),
            ),
            StatementLoan(
                id = lentId,
                name = "Money lent",
                direction = StatementDebtDirection.RECEIVABLE,
                assetCode = "USD",
                principal = BigDecimal("50.00"),
                records = emptyList(),
            ),
        )
        val result = calculator.calculate(date, zone, generatedAt, emptyList(), loans = loans)
        assertEquals(BigDecimal("90.00"), result.debtPayable["GHS"])
        assertEquals(BigDecimal("50.00"), result.debtReceivable["USD"])
        assertEquals(BigDecimal("110.00"), result.debtDetails.first { it.loanId == borrowedId }.principalAndIncreases)
        assertEquals(BigDecimal("20.00"), result.debtDetails.first { it.loanId == borrowedId }.principalRepaid)
    }

    @Test
    fun classifiesPlannedPaymentsAtTheEndOfTheReportingDay() {
        val payments = listOf(
            StatementPlannedPayment(
                UUID.randomUUID(), "Past due", StatementTransactionType.EXPENSE, accountA,
                money("10.00"), Instant.parse("2026-12-22T10:00:00Z"),
                StatementPlannedPaymentStatus.UPCOMING,
            ),
            StatementPlannedPayment(
                UUID.randomUUID(), "Due today", StatementTransactionType.EXPENSE, accountA,
                money("20.00"), Instant.parse("2026-12-23T10:00:00Z"),
                StatementPlannedPaymentStatus.UPCOMING,
            ),
            StatementPlannedPayment(
                UUID.randomUUID(), "Future", StatementTransactionType.EXPENSE, accountA,
                money("30.00"), Instant.parse("2026-12-24T10:00:00Z"),
                StatementPlannedPaymentStatus.UPCOMING,
            ),
            StatementPlannedPayment(
                UUID.randomUUID(), "Paid", StatementTransactionType.EXPENSE, accountA,
                money("40.00"), Instant.parse("2026-12-22T10:00:00Z"),
                StatementPlannedPaymentStatus.UPCOMING,
                completedAt = Instant.parse("2026-12-23T12:00:00Z"),
            ),
            StatementPlannedPayment(
                UUID.randomUUID(), "Paid after day", StatementTransactionType.EXPENSE, accountA,
                money("50.00"), Instant.parse("2026-12-23T08:00:00Z"),
                StatementPlannedPaymentStatus.UPCOMING,
                completedAt = Instant.parse("2026-12-24T01:00:00Z"),
            ),
        )
        val result = calculator.calculate(date, zone, generatedAt, emptyList(), plannedPayments = payments)
        val statuses = result.plannedPayments.associate { it.title to it.status }
        assertEquals(StatementPlannedPaymentStatus.OVERDUE, statuses["Past due"])
        assertEquals(StatementPlannedPaymentStatus.DUE, statuses["Due today"])
        assertEquals(StatementPlannedPaymentStatus.UPCOMING, statuses["Future"])
        assertEquals(StatementPlannedPaymentStatus.PAID, statuses["Paid"])
        assertEquals(StatementPlannedPaymentStatus.DUE, statuses["Paid after day"])
    }

    @Test
    fun excludesUnpaidPlannedTransactionsFromCashFlowAndAccountBalance() {
        val plannedId = UUID.randomUUID()
        val planned = StatementTransaction(
            id = plannedId,
            type = StatementTransactionType.EXPENSE,
            occurredAt = Instant.parse("2026-12-23T09:00:00Z"),
            settled = false,
            sourceAccountId = accountA,
            sourceAmount = money("75.00"),
            isPlannedPayment = true,
        )
        val ordinaryUnsettled = StatementTransaction(
            id = UUID.randomUUID(),
            type = StatementTransactionType.EXPENSE,
            occurredAt = Instant.parse("2026-12-23T10:00:00Z"),
            settled = false,
            sourceAccountId = accountA,
            sourceAmount = money("5.00"),
        )
        val result = calculator.calculate(
            date,
            zone,
            generatedAt,
            listOf(planned, ordinaryUnsettled),
            openingBalances = mapOf(accountA to mapOf("GHS" to BigDecimal("100.00"))),
        )
        assertEquals(null, result.expenditure["GHS"])
        assertEquals(BigDecimal("100.00"), result.accountBalances[accountA]?.closing?.get("GHS"))
    }

    @Test
    fun keepsDifferentCurrenciesSeparate() {
        val transactions = listOf(
            StatementTransaction(UUID.randomUUID(), StatementTransactionType.INCOME,
                Instant.parse("2026-12-23T08:00:00Z"), true, accountA, money("10.00", "GHS")),
            StatementTransaction(UUID.randomUUID(), StatementTransactionType.INCOME,
                Instant.parse("2026-12-23T09:00:00Z"), true, accountA, money("2.00", "USD")),
        )
        val result = calculator.calculate(date, zone, generatedAt, transactions)
        assertEquals(BigDecimal("10.00"), result.income["GHS"])
        assertEquals(BigDecimal("2.00"), result.income["USD"])
    }

    @Test
    fun derivesOpeningBalanceFromAllEarlierSettledEntries() {
        val transactions = listOf(
            StatementTransaction(UUID.randomUUID(), StatementTransactionType.INCOME,
                Instant.parse("2026-12-22T08:00:00Z"), true, accountA, money("80.00")),
            StatementTransaction(UUID.randomUUID(), StatementTransactionType.EXPENSE,
                Instant.parse("2026-12-22T09:00:00Z"), true, accountA, money("30.00")),
            StatementTransaction(UUID.randomUUID(), StatementTransactionType.INCOME,
                Instant.parse("2026-12-22T10:00:00Z"), false, accountA, money("10.00")),
            StatementTransaction(UUID.randomUUID(), StatementTransactionType.EXPENSE,
                Instant.parse("2026-12-23T09:00:00Z"), true, accountA, money("10.00")),
        )
        val opening = calculator.calculateOpeningBalances(date, zone, transactions)
        val result = calculator.calculate(date, zone, generatedAt, transactions, opening)

        assertEquals(BigDecimal("50.00"), result.accountBalances[accountA]?.opening?.get("GHS"))
        assertEquals(BigDecimal("-10.00"), result.accountBalances[accountA]?.movement?.get("GHS"))
        assertEquals(BigDecimal("40.00"), result.accountBalances[accountA]?.closing?.get("GHS"))
    }

    @Test
    fun respectsDaylightSavingTimeWhenCalculatingLocalCalendarDay() {
        val dstDate = LocalDate.parse("2026-03-08")
        val dstZone = ZoneId.of("America/New_York")
        val dstTransactions = listOf(
            StatementTransaction(
                UUID.randomUUID(),
                StatementTransactionType.EXPENSE,
                Instant.parse("2026-03-09T03:59:59Z"),
                true,
                accountA,
                money("4.00"),
            ),
            StatementTransaction(
                UUID.randomUUID(),
                StatementTransactionType.EXPENSE,
                Instant.parse("2026-03-09T04:00:00Z"),
                true,
                accountA,
                money("9.00"),
            ),
        )

        val result = calculator.calculate(dstDate, dstZone, generatedAt, dstTransactions)

        assertEquals(23L * 60L * 60L, result.periodEndExclusive.epochSecond - result.periodStart.epochSecond)
        assertEquals(1, result.transactionCount)
        assertEquals(BigDecimal("4.00"), result.expenditure["GHS"])
    }

    @Test
    fun skipsMalformedTransfersAndDropsPaymentsCompletedOnEarlierDays() {
        val currentDay = Instant.parse("2026-12-23T08:00:00Z")
        val previousDay = Instant.parse("2026-12-22T08:00:00Z")
        val brokenToday = StatementTransaction(
            UUID.randomUUID(), StatementTransactionType.TRANSFER, currentDay, true, accountA, money("5.00"),
            destinationAccountId = accountA, destinationAmount = money("5.00"),
        )
        val brokenEarlier = StatementTransaction(
            UUID.randomUUID(), StatementTransactionType.TRANSFER, previousDay, true, accountA, money("7.00"),
            destinationAccountId = accountA, destinationAmount = money("7.00"),
        )
        val oldPayment = StatementPlannedPayment(
            UUID.randomUUID(), "Old", StatementTransactionType.EXPENSE, accountA, money("1.00"), currentDay,
            StatementPlannedPaymentStatus.UPCOMING, completedAt = Instant.parse("2026-12-01T00:00:00Z"),
        )
        val result = calculator.calculate(
            date, zone, generatedAt, listOf(brokenToday, brokenEarlier), plannedPayments = listOf(oldPayment),
        )
        assertEquals(1, result.skippedCount)
        assertEquals(0, result.transactionCount)
        assertEquals(0, result.plannedPayments.size)
        assertEquals(
            emptyMap<UUID, Map<String, BigDecimal>>(),
            calculator.calculateOpeningBalances(date, zone, listOf(brokenEarlier)),
        )
    }

    @Test
    fun acceptsZeroValueTransactionsWithoutFailingGeneration() {
        val transaction = StatementTransaction(
            UUID.randomUUID(),
            StatementTransactionType.INCOME,
            Instant.parse("2026-12-23T08:00:00Z"),
            true,
            accountA,
            money("0.00"),
        )

        val result = calculator.calculate(date, zone, generatedAt, listOf(transaction))

        assertEquals(1, result.transactionCount)
        assertEquals(BigDecimal("0.00"), result.income["GHS"])
    }
}
