package jp.hotdrop.orion.data.incoming

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import jp.hotdrop.orion.data.local.MIGRATION_1_2
import jp.hotdrop.orion.data.local.MIGRATION_2_3
import jp.hotdrop.orion.data.local.MIGRATION_3_4
import jp.hotdrop.orion.data.local.OrionDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

class IncomingMigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        OrionDatabase::class.java,
    )

    @Test
    fun removesOnlyDriveDataFromEverySupportedVersion() {
        for (version in 1..3) {
            val name = "incoming-migration-$version"
            val before = helper.createDatabase(name, version).use { db ->
                db.execSQL("INSERT INTO settings VALUES (1, 'Reports', 'root')")
                db.execSQL("INSERT INTO incoming_intelligence_sync_state VALUES ('root', 1)")
                db.execSQL("INSERT INTO incoming_intelligence_documents VALUES ('root','doc','Title',1,'/','url',0)")
                if (version >= 2) {
                    db.execSQL("INSERT INTO incoming_personal_documents VALUES ('old','Old',2,'/','url',1,'note')")
                }
                if (version == 3) {
                    db.execSQL("INSERT INTO signals VALUES (1,'https://example.com',1,2), (2,'new',4,5)")
                    db.execSQL("INSERT INTO focuses VALUES (1,'analysis','note',3,4)")
                    db.execSQL("INSERT INTO signal_keywords VALUES (1,'ai','AI',0)")
                    db.execSQL("INSERT INTO focus_keywords VALUES (1,'ai','AI',0)")
                    db.execSQL("INSERT INTO focus_checkpoint VALUES (1,1,3)")
                    db.execSQL("INSERT INTO focus_draft VALUES (1,'token',6,2,1,'prompt','draft','note','AI',1)")
                    snapshot(db)
                } else {
                    null
                }
            }

            helper.runMigrationsAndValidate(name, 4, true, MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).use { db ->
                db.query("SELECT * FROM reports").use { assertFalse(it.moveToFirst()) }
                if (before != null) assertEquals(before, snapshot(db))
            }
        }
    }

    private fun snapshot(db: SupportSQLiteDatabase) = listOf(
        "signals", "focuses", "signal_keywords", "focus_keywords", "focus_checkpoint", "focus_draft",
    ).associateWith { table ->
        db.query("SELECT * FROM $table ORDER BY rowid").use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(cursor.columnNames.indices.map { cursor.getString(it) })
                }
            }
        }
    }
}
