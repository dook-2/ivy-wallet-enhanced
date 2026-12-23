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
 * recalculate the statement from the current ledger (so corrected transactions are
 * reflected) while preserving the original generation timestamp.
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
        val existingRun = statementRunDao.findByDateAndZone(dateKey, zoneKey)
        val effectiveGeneratedAt = existingRun
            ?.let { Instant.ofEpochMilli(it.generatedAtEpochMillis) }
            ?: generatedAt

        val ledger = transactionRepository.findAll().map(Transaction::toStatementTransaction)
        val ledgerOpening = calculator.calculateOpeningBalances(date, zoneId, ledger)
        val opening = accountRepository.findAll().associate { account ->
            account.id.value to (ledgerOpening[account.id.value]
                ?: mapOf(account.asset.code to java.math.BigDecimal.ZERO))
        }
        val statement = calculator.calculate(
            date = date,
            zoneId = zoneId,
            generatedAt = effectiveGeneratedAt,
            transactions = ledger,
            openingBalances = opening,
        )

        if (existingRun == null) {
            writeStatementRunDao.save(
                DailyStatementRunEntity(
                    statementDate = dateKey,
                    zoneId = zoneKey,
                    generatedAtEpochMillis = generatedAt.toEpochMilli(),
                )
            )
        }
        return statement
    }
}
