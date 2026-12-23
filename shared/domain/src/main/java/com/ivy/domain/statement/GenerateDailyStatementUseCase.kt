package com.ivy.domain.statement

import com.ivy.data.repository.TransactionRepository
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/**
 * Generates a reproducible statement from Ivy's authoritative transaction ledger.
 *
 * The current AccountEntity schema has no opening-balance field. Therefore the
 * opening position is reconstructed from all prior settled transactions,
 * consistent with Ivy's existing ledger-derived account balance behaviour.
 */
class GenerateDailyStatementUseCase @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val calculator: DailyStatementCalculator = DailyStatementCalculator(),
) {
    suspend operator fun invoke(
        date: LocalDate,
        zoneId: ZoneId,
        generatedAt: Instant,
    ): DailyStatement {
        val ledger = transactionRepository.findAll().map(Transaction::toStatementTransaction)
        val opening = calculator.calculateOpeningBalances(date, zoneId, ledger)
        return calculator.calculate(
            date = date,
            zoneId = zoneId,
            generatedAt = generatedAt,
            transactions = ledger,
            openingBalances = opening,
        )
    }
}
