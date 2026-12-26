package com.ivy.domain.statement

import com.ivy.data.db.dao.read.DailyStatementRunDao
import com.ivy.data.db.dao.write.WriteDailyStatementRunDao
import com.ivy.data.db.entity.DailyStatementRunEntity
import com.ivy.data.repository.AccountRepository
import com.ivy.data.repository.TransactionRepository
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/**
 * Generates a reproducible statement from Ivy's authoritative transaction ledger.
 *
 * A generation marker is unique per local date and time zone. Repeated invocations
 * recalculate from the current ledger (so corrected transactions are reflected)
 * while preserving the first generation timestamp, including concurrent attempts.
 *
 * The current AccountEntity schema has no opening-balance field. Therefore the
 * opening position is reconstructed from prior settled transactions, consistent
 * with Ivy's existing ledger-derived account balance behaviour.
 */
class GenerateDailyStatementUseCase @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val accountRepository: AccountRepository,
    private val calculator: DailyStatementCalculator,
    private val statementRunDao: DailyStatementRunDao,
    private val writeStatementRunDao: WriteDailyStatementRunDao,
) {
    suspend operator fun invoke(
        date: LocalDate,
        zoneId: ZoneId,
        generatedAt: Instant,
    ): DailyStatement {
        val dateKey = date.toString()
        val zoneKey = zoneId.id
        val ledger = transactionRepository.findAll().map { it.toStatementTransaction() }
        val ledgerOpening = calculator.calculateOpeningBalances(date, zoneId, ledger)
        val accounts = accountRepository.findAll()
        val accountNames = accounts.associate { it.id.value to it.name.value }
        val opening = accounts.associate { account ->
            account.id.value to (
                ledgerOpening[account.id.value]
                    ?: mapOf(account.asset.code to java.math.BigDecimal.ZERO)
                )
        }

        // Calculate before inserting the marker: a failed calculation must not
        // leave a record that falsely indicates successful statement generation.
        val existingRun = statementRunDao.findByDateAndZone(dateKey, zoneKey)
        val initialGeneratedAt = existingRun
            ?.let { Instant.ofEpochMilli(it.generatedAtEpochMillis) }
            ?: generatedAt
        val initialStatement = calculator.calculate(
            date = date,
            zoneId = zoneId,
            generatedAt = initialGeneratedAt,
            transactions = ledger,
            openingBalances = opening,
        )

        if (existingRun != null) return initialStatement.copy(accountNames = accountNames)

        writeStatementRunDao.insertIfAbsent(
            DailyStatementRunEntity(
                statementDate = dateKey,
                zoneId = zoneKey,
                generatedAtEpochMillis = generatedAt.toEpochMilli(),
            )
        )

        // A concurrent caller may have inserted the marker first. Always return
        // the canonical first-generation timestamp stored under the unique key.
        val canonicalRun = statementRunDao.findByDateAndZone(dateKey, zoneKey)
            ?: error("Daily statement generation marker was not persisted")

        val canonicalGeneratedAt = Instant.ofEpochMilli(canonicalRun.generatedAtEpochMillis)

        return if (canonicalGeneratedAt == initialGeneratedAt) {
            initialStatement.copy(accountNames = accountNames)
        } else {
            calculator.calculate(
                date = date,
                zoneId = zoneId,
                generatedAt = canonicalGeneratedAt,
                transactions = ledger,
                openingBalances = opening,
            ).copy(accountNames = accountNames)
        }
    }
}
