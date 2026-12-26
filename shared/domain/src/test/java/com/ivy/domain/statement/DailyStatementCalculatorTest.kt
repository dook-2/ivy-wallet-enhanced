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
    fun excludesTransactionsOutsideLocalDayButIncludesUnsettledTransactionsLikeIvyBalances() {
        val transactions = listOf(
            StatementTransaction(UUID.randomUUID(), StatementTransactionType.EXPENSE,
                Instant.parse("2026-12-23T23:59:59Z"), true, accountA, money("5.00")),
            StatementTransaction(UUID.randomUUID(), StatementTransactionType.EXPENSE,
                Instant.parse("2026-12-24T00:00:00Z"), true, accountA, money("7.00")),
            StatementTransaction(UUID.randomUUID(), StatementTransactionType.INCOME,
                Instant.parse("2026-12-23T11:00:00Z"), false, accountA, money("99.00")),
        )
        val result = calculator.calculate(date, zone, generatedAt, transactions)
        assertEquals(2, result.transactionCount)
        assertEquals(BigDecimal("12.00"), result.expenditure["GHS"])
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
    fun derivesOpeningBalanceFromAllEarlierLedgerEntriesIncludingUnsettled() {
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

        assertEquals(BigDecimal("60.00"), result.accountBalances[accountA]?.opening?.get("GHS"))
        assertEquals(BigDecimal("-10.00"), result.accountBalances[accountA]?.movement?.get("GHS"))
        assertEquals(BigDecimal("50.00"), result.accountBalances[accountA]?.closing?.get("GHS"))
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
