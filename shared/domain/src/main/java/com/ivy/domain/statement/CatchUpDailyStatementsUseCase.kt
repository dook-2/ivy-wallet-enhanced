package com.ivy.domain.statement

import com.ivy.data.db.dao.read.DailyStatementRunDao
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/**
 * Generates any missing completed local days when the app next starts.
 * Returns only statements generated during this invocation so callers can
 * notify once for a newly caught-up previous day without notifying on every
 * subsequent application launch.
 *
 * A fresh installation generates only yesterday rather than fabricating an
 * entire history before the user began using statement generation.
 */
class CatchUpDailyStatementsUseCase @Inject constructor(
    private val statementRunDao: DailyStatementRunDao,
    private val generateDailyStatement: GenerateDailyStatementUseCase,
) {
    suspend operator fun invoke(
        now: Instant = Instant.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<DailyStatement> {
        val yesterday = now.atZone(zoneId).toLocalDate().minusDays(1)
        val lastGeneratedDate = statementRunDao.findAll()
            .asSequence()
            .filter { it.zoneId == zoneId.id }
            .map { LocalDate.parse(it.statementDate) }
            .maxOrNull()

        val generatedStatements = mutableListOf<DailyStatement>()
        var date = lastGeneratedDate?.plusDays(1) ?: yesterday
        while (!date.isAfter(yesterday)) {
            generatedStatements += generateDailyStatement(
                date = date,
                zoneId = zoneId,
                generatedAt = now,
            )
            date = date.plusDays(1)
        }
        return generatedStatements
    }
}
