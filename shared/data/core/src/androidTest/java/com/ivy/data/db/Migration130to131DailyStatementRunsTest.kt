package com.ivy.data.db

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ivy.data.db.migration.Migration130to131_DailyStatementRuns
import io.kotest.matchers.shouldBe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Migration130to131DailyStatementRunsTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        IvyRoomDatabase::class.java,
        listOf(IvyRoomDatabase.DeleteSEMigration()),
        FrameworkSQLiteOpenHelperFactory()
    )

    @Test
    fun createsIdempotentStatementRunTableWithoutChangingLedgerRows() {
        helper.createDatabase(TEST_DB, 130).apply {
            execSQL(
                """
                INSERT INTO daily_statement_runs
                    (statementDate, zoneId, generatedAtEpochMillis)
                VALUES ('2026-12-22', 'Africa/Accra', 1797984300000)
                """.trimIndent()
            )
            close()
        }

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB,
            131,
            true,
            Migration130to131_DailyStatementRuns()
        )

        migrated.query(
            "SELECT statementDate, zoneId, generatedAtEpochMillis FROM daily_statement_runs"
        ).use { cursor ->
            cursor.moveToFirst() shouldBe true
            cursor.getString(0) shouldBe "2026-12-22"
            cursor.getString(1) shouldBe "Africa/Accra"
            cursor.getLong(2) shouldBe 1797984300000L
        }
        migrated.close()
    }

    private companion object {
        const val TEST_DB = "migration-130-131-test"
    }
}
