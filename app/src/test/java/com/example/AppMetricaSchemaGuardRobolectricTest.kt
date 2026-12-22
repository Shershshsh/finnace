package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppMetricaSchemaGuardRobolectricTest {

    private lateinit var context: Context
    private lateinit var autoInappFile: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val dbDir = File(context.noBackupFilesDir, FinnaceApplication.APPMETRICA_DB_RELATIVE_DIR)
        dbDir.deleteRecursively()
        autoInappFile = File(dbDir, FinnaceApplication.APPMETRICA_AUTO_INAPP_DB)
    }

    @Test
    fun `fresh install creates auto_inapp db with binary_data table and version`() {
        assertFalse(autoInappFile.exists())

        FinnaceApplication.ensureAppMetricaAutoInappSchema(context, targetVersion = 116)

        assertTrue(autoInappFile.exists())
        assertTrue(FinnaceApplication.hasSqlite3Header(autoInappFile))

        SQLiteDatabase.openDatabase(
            autoInappFile.path,
            null,
            SQLiteDatabase.OPEN_READONLY
        ).use { db ->
            assertEquals(116, db.version)
            db.query(
                "binary_data",
                null,
                "data_key = ?",
                arrayOf("auto_inapp_collecting_info_data"),
                null,
                null,
                null
            ).use { cursor ->
                assertEquals(0, cursor.count)
            }
        }
    }

    @Test
    fun `existing tableless auto_inapp db is repaired with binary_data table`() {
        autoInappFile.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(autoInappFile, null).use { db ->
            db.version = 116
        }
        assertTrue(FinnaceApplication.hasSqlite3Header(autoInappFile))

        FinnaceApplication.ensureAppMetricaAutoInappSchema(context, targetVersion = 116)

        SQLiteDatabase.openDatabase(
            autoInappFile.path,
            null,
            SQLiteDatabase.OPEN_READONLY
        ).use { db ->
            db.query(
                "binary_data",
                null,
                "data_key = ?",
                arrayOf("auto_inapp_collecting_info_data"),
                null,
                null,
                null
            ).use { cursor ->
                assertEquals(0, cursor.count)
            }
        }
    }

    @Test
    fun `corrupted non-sqlite auto_inapp file is replaced safely and unrelated files remain untouched`() {
        autoInappFile.parentFile?.mkdirs()
        autoInappFile.writeBytes("not-a-sqlite-file".toByteArray())
        val unrelatedLock = File(autoInappFile.parentFile, "metrica_lock.dat")
        unrelatedLock.writeText("lock-payload")

        assertFalse(FinnaceApplication.hasSqlite3Header(autoInappFile))

        FinnaceApplication.ensureAppMetricaAutoInappSchema(context, targetVersion = 116)

        assertTrue(FinnaceApplication.hasSqlite3Header(autoInappFile))
        assertEquals("lock-payload", unrelatedLock.readText())
        SQLiteDatabase.openDatabase(
            autoInappFile.path,
            null,
            SQLiteDatabase.OPEN_READONLY
        ).use { db ->
            db.query(
                "binary_data",
                null,
                "data_key = ?",
                arrayOf("auto_inapp_collecting_info_data"),
                null,
                null,
                null
            ).use { cursor ->
                assertEquals(0, cursor.count)
            }
        }
    }
}
