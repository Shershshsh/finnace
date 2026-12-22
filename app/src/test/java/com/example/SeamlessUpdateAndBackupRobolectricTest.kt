package com.example

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.backup.BackupCodec
import com.example.data.local.AccountType
import com.example.data.local.AppDatabase
import com.example.data.local.DepositEntity
import com.example.data.local.PreferencesStore
import com.example.data.local.TransactionType
import com.example.data.repository.FinanceRepository
import com.example.domain.CalendarDate
import com.example.domain.DepositPayoutMode
import com.example.domain.GraceMode
import com.example.notifications.PackageUpdateAndBootReceiver
import com.example.telemetry.AppTelemetry
import com.example.telemetry.RecordingTelemetrySink
import com.example.updater.GitHubReleaseChecker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SeamlessUpdateAndBackupRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var prefs: PreferencesStore
    private lateinit var repo: FinanceRepository
    private lateinit var telemetrySink: RecordingTelemetrySink

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        telemetrySink = RecordingTelemetrySink()
        AppTelemetry.setSinkForTesting(telemetrySink)
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = PreferencesStore(context)
        repo = FinanceRepository(context, db, prefs)
    }

    @After
    fun tearDown() {
        db.close()
        AppTelemetry.resetSink()
    }

    @Test
    fun githubReleaseChecker_semverComparisonAndJsonParsing() {
        assertTrue(GitHubReleaseChecker.isNewerVersion("v1.2.0", "1.1.0"))
        assertTrue(GitHubReleaseChecker.isNewerVersion("v1.10.0", "1.2.0"))
        assertTrue(GitHubReleaseChecker.isNewerVersion("2.0.0", "1.9.9"))
        assertFalse(GitHubReleaseChecker.isNewerVersion("v1.1.0", "1.1.0"))
        assertFalse(GitHubReleaseChecker.isNewerVersion("v1.0.9", "1.1.0"))
        assertFalse(GitHubReleaseChecker.isNewerVersion("invalid", "1.1.0"))

        assertEquals(
            "danil/finnace",
            PreferencesStore.normalizeGithubRepoSlug("https://github.com/danil/finnace.git")
        )
        assertEquals(
            "danil/finnace",
            PreferencesStore.normalizeGithubRepoSlug("  danil/finnace/releases ")
        )
        assertEquals("", PreferencesStore.normalizeGithubRepoSlug("invalid"))

        val sampleJson = """
            {
              "tag_name": "v1.2.0",
              "name": "finnace v1.2.0",
              "body": "Новые пресеты и быстрый бэкап",
              "html_url": "https://github.com/danil/finnace/releases/tag/v1.2.0",
              "published_at": "2026-12-22T09:00:00Z",
              "assets": [
                {
                  "name": "checksums.txt",
                  "size": 120,
                  "browser_download_url": "https://example.com/checksums.txt"
                },
                {
                  "name": "finnace-v1.2.0.apk",
                  "size": 12345678,
                  "browser_download_url": "https://github.com/danil/finnace/releases/download/v1.2.0/finnace-v1.2.0.apk"
                }
              ]
            }
        """.trimIndent()

        val parsed = GitHubReleaseChecker.parseReleaseJson(sampleJson)
        assertNotNull(parsed)
        assertEquals("v1.2.0", parsed!!.tagName)
        assertEquals(
            "https://github.com/danil/finnace/releases/download/v1.2.0/finnace-v1.2.0.apk",
            parsed.apkDownloadUrl
        )
        assertEquals(12345678L, parsed.apkSizeBytes)
        assertEquals("2026-12-22", parsed.publishedAt)
    }

    @Test
    fun repositoryBackupExportAndAtomicRestore_preservesAllTablesAndTelemetry() = runBlocking {
        val today = CalendarDate.today()
        repo.ensureInitialized()

        val debitId = repo.addAccount("Сбер Овердрафт", "Сбер", AccountType.DEBIT, -50_050L, 0xFF16A34AL)
        val catId = repo.addCustomCategory("Путешествия", TransactionType.EXPENSE, "flight", 0xFF0EA5E9L)
        repo.saveCreditCard(
            existingCardId = null,
            bankName = "ОТП Банк",
            cardName = "120 дней",
            creditLimitKopecks = 10_000_000L,
            currentDebtKopecks = 2_000_000L,
            graceMode = GraceMode.STATEMENT_BASED,
            graceDays = 120,
            statementDay = 1,
            paymentPeriodDays = 20,
            graceStartEpochDay = today.toEpochDay(),
            minPaymentDay = 20,
            minPaymentPercentBps = 300,
            remindersEnabled = true,
            colorHex = 0xFF16A34AL,
            today = today
        )
        val card = repo.creditCards.first().single()
        repo.recordTransaction(
            type = TransactionType.TRANSFER,
            amountKopecks = 60_000L,
            accountId = debitId,
            targetAccountId = card.accountId,
            categoryId = null,
            timestampMillis = today.toLocalMillisAtHour(12),
            note = "Мин. платёж по ОТП"
        )
        repo.saveDeposit(
            DepositEntity(
                bankName = "ВТБ",
                title = "ВТБ Вклад",
                principalKopecks = 50_000_000L,
                annualRateBps = 2100,
                startEpochDay = today.toEpochDay(),
                endEpochDay = today.plusDays(90).toEpochDay(),
                payoutMode = DepositPayoutMode.MONTHLY_CAPITALIZATION.storageKey
            )
        )
        repo.setCreditRemindersEnabled(false)

        // Export full JSON backup
        val json = repo.exportBackupJson()
        val decoded = BackupCodec.decode(json).getOrThrow()
        assertEquals(2, decoded.schemaVersion)
        assertEquals(2, decoded.accounts.size)
        assertEquals(1, decoded.creditCards.size)
        assertEquals(1, decoded.deposits.size)
        assertEquals(1, decoded.transactions.size)
        assertFalse(decoded.creditRemindersEnabled)

        // Verify strict rejection of bad & future-schema files
        assertTrue(BackupCodec.decode("{}").isFailure)
        assertTrue(BackupCodec.decode("""{"app":"finnace","schemaVersion":99}""").isFailure)

        // Wipe DB completely and restore atomically into a fresh in-memory Room instance
        val freshDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val freshRepo = FinanceRepository(context, freshDb, prefs)
            freshRepo.restoreBackupSnapshot(decoded)

            val restoredAccounts = freshDb.accountDao().getAllAccountsOnce()
            val restoredDebit = restoredAccounts.first { it.id == debitId }
            assertEquals(-110_050L, restoredDebit.balanceKopecks) // -500.50 - 600.00 transfer
            assertEquals("Путешествия", freshDb.categoryDao().getById(catId)?.name)

            val restoredTx = freshDb.transactionDao().getAllTransactionsOnce().single()
            assertEquals("Мин. платёж по ОТП", restoredTx.note)
            assertEquals(card.accountId, restoredTx.prevCardAccountId)

            val restoredDeposit = freshDb.depositDao().getAllDepositsOnce().single()
            assertEquals("ВТБ Вклад", restoredDeposit.title)
            assertFalse(prefs.preferencesFlow.first().creditRemindersEnabled)

            assertTrue(telemetrySink.events.any { it.name == "backup_exported" })
            assertTrue(telemetrySink.events.any { it.name == "backup_restored" })
        } finally {
            freshDb.close()
        }
    }

    @Test
    fun packageUpdateAndBootReceiver_restoresAlarmsAndLogsTelemetry() = runBlocking {
        val today = CalendarDate.today()
        prefs.restorePreferences(creditEnabled = true, depositEnabled = true)
        db.depositDao().insert(
            DepositEntity(
                id = 15L,
                bankName = "Т-Банк",
                title = "Накопительный",
                principalKopecks = 25_000_000L,
                annualRateBps = 2000,
                startEpochDay = today.toEpochDay(),
                endEpochDay = today.plusDays(30).toEpochDay(),
                payoutMode = DepositPayoutMode.END_OF_TERM.storageKey,
                notify7Days = true,
                notify3Days = true,
                notify1Day = true,
                notifyOnDay = true,
                isClosed = false
            )
        )

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarmManager = Shadows.shadowOf(alarmManager)

        PackageUpdateAndBootReceiver.handleReschedule(
            context = context,
            action = Intent.ACTION_MY_PACKAGE_REPLACED,
            dbOverride = db,
            prefsOverride = prefs
        )

        assertTrue(
            "Expected alarms to be restored after MY_PACKAGE_REPLACED",
            shadowAlarmManager.scheduledAlarms.isNotEmpty()
        )
        assertTrue(
            telemetrySink.events.any {
                it.name == "app_updated_in_place" && it.params["active_deposits_count"] == 1
            }
        )
    }

    @Test
    fun finnaceApplication_repairsBrokenAppMetricaDbWithoutTouchingUserDb() {
        assertTrue(FinnaceApplication.isMainProcess(context))

        val userDbFile = context.getDatabasePath("balance_finance.db")
        userDbFile.parentFile?.mkdirs()
        userDbFile.writeText("user_db_placeholder")

        val metricaDir = java.io.File(context.noBackupFilesDir, "appmetrica/db")
        metricaDir.mkdirs()

        // 1. Empty 0-byte AppMetrica cache DB -> should be repaired (deleted)
        val emptyMetricaDb = java.io.File(metricaDir, "service_main.db")
        emptyMetricaDb.createNewFile()

        // 2. Corrupt AppMetrica DB -> should be repaired (deleted)
        val corruptMetricaDb = java.io.File(metricaDir, "auto_inapp.db")
        corruptMetricaDb.writeText("not_a_valid_sqlite_database")

        // 3. Valid AppMetrica DB containing binary_data -> must be preserved
        val validMetricaDb = java.io.File(metricaDir, "client.db")
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(validMetricaDb, null).use { sqlDb ->
            sqlDb.execSQL("CREATE TABLE IF NOT EXISTS binary_data (data_key TEXT PRIMARY KEY, value BLOB)")
        }

        val repaired = FinnaceApplication.repairBrokenAppMetricaDatabases(context)
        assertEquals(2, repaired)
        assertFalse(emptyMetricaDb.exists())
        assertFalse(corruptMetricaDb.exists())
        assertTrue("Valid AppMetrica DB must be preserved", validMetricaDb.exists())
        assertTrue("User Room DB must never be touched", userDbFile.exists())
        assertEquals("user_db_placeholder", userDbFile.readText())
    }
}

