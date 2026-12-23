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
    fun createsStatementRunTableWithCompositeDateAndZoneKey() {
        helper.createDatabase(TEST_DB, 130).close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB,
            131,
            true,
            Migration130to131_DailyStatementRuns()
        )

        migrated.query(
            "PRAGMA table_info(daily_statement_runs)"
        ).use { cursor ->
            val columns = mutableListOf<String>()
            val primaryKeyPositions = mutableListOf<Int>()
            while (cursor.moveToNext()) {
                columns += cursor.getString(cursor.getColumnIndexOrThrow("name"))
                primaryKeyPositions += cursor.getInt(cursor.getColumnIndexOrThrow("pk"))
            }
            columns shouldBe listOf(
                "statementDate",
                "zoneId",
                "generatedAtEpochMillis"
            )
            primaryKeyPositions shouldBe listOf(1, 2, 0)
        }
        migrated.query("SELECT COUNT(*) FROM daily_statement_runs").use { cursor ->
            cursor.moveToFirst() shouldBe true
            cursor.getInt(0) shouldBe 0
        }
        migrated.close()
    }

    private companion object {
        const val TEST_DB = "migration-130-131-test"
    }
}
