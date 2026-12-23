package com.ivy.data.db

import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.ivy.data.db.migration.Migration130to131_DailyStatementRuns
import io.kotest.matchers.shouldBe
import org.junit.Test

class Migration130to131DailyStatementRunsTest {

    @Test
    fun createsCompositeKeyTableAndPreservesExistingLedgerData() {
        IvyRoomDatabase.migrations().any {
            it.startVersion == 130 && it.endVersion == 131
        } shouldBe true

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbName = "migration-130-131-test.db"
        context.deleteDatabase(dbName)

        val configuration = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(130) {
                override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE transactions (id TEXT NOT NULL PRIMARY KEY, amount REAL NOT NULL)"
                    )
                    db.execSQL("INSERT INTO transactions (id, amount) VALUES ('existing', 12.5)")
                }

                override fun onUpgrade(
                    db: androidx.sqlite.db.SupportSQLiteDatabase,
                    oldVersion: Int,
                    newVersion: Int,
                ) = Unit
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(configuration)
        try {
            val db = helper.writableDatabase
            Migration130to131_DailyStatementRuns().migrate(db)

            db.query("PRAGMA table_info(daily_statement_runs)").use { cursor ->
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

            db.query("SELECT id, amount FROM transactions WHERE id = 'existing'").use { cursor ->
                cursor.moveToFirst() shouldBe true
                cursor.getString(0) shouldBe "existing"
                cursor.getDouble(1) shouldBe 12.5
            }
        } finally {
            helper.close()
            context.deleteDatabase(dbName)
        }
    }
}
