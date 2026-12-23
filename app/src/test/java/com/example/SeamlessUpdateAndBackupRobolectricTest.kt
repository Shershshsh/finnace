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
import com.example.domain.DepositProductType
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
        repo.saveDeposit(
            DepositEntity(
                bankName = "Т-Банк",
                title = "Накопительный счёт",
                principalKopecks = 10_000_000L,
                annualRateBps = 1500,
                startEpochDay = today.toEpochDay(),
                endEpochDay = today.plusMonths(1).toEpochDay(),
                productType = DepositProductType.SAVINGS_DAILY.storageKey,
                payoutDay = 31,
                promoRateBps = 2100,
                promoEndEpochDay = today.plusDays(60).toEpochDay(),
                capitalizationEnabled = true,
                plannedEndEpochDay = today.plusDays(45).toEpochDay(),
                excludeFromLiquidityBuffer = true
            )
        )
        val savingsId = repo.deposits.first().first { it.productType == DepositProductType.SAVINGS_DAILY.storageKey }.id
        assertTrue(repo.addSavingsMovement(savingsId, 5_000_000L, today.toEpochDay(), "Зарплата"))
        repo.setCreditRemindersEnabled(false)

        // Export full JSON backup
        val json = repo.exportBackupJson()
        val decoded = BackupCodec.decode(json).getOrThrow()
        assertEquals(4, decoded.schemaVersion)
        assertEquals(2, decoded.accounts.size)
        assertEquals(1, decoded.creditCards.size)
        assertEquals(2, decoded.deposits.size)
        assertEquals(1, decoded.savingsMovements.size)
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

            val restoredDeposits = freshDb.depositDao().getAllDepositsOnce()
            assertEquals(2, restoredDeposits.size)
            val restoredSavings = restoredDeposits.first { it.productType == DepositProductType.SAVINGS_DAILY.storageKey }
            assertEquals(15_000_000L, restoredSavings.principalKopecks)
            assertEquals(2100, restoredSavings.promoRateBps)
            assertEquals(today.plusDays(45).toEpochDay(), restoredSavings.plannedEndEpochDay)
            assertTrue(restoredSavings.excludeFromLiquidityBuffer)
            assertEquals(1, freshDb.savingsMovementDao().getAllMovementsOnce().size)
            assertFalse(prefs.preferencesFlow.first().creditRemindersEnabled)

            // Verify deleting a savings movement rolls back the account balance atomically
            val mvId = freshDb.savingsMovementDao().getAllMovementsOnce().single().id
            assertTrue(freshRepo.deleteSavingsMovement(mvId))
            assertEquals(10_000_000L, freshDb.depositDao().getById(restoredSavings.id)?.principalKopecks)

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
    fun finnaceApplication_mainProcessAndApiKeyValidation() {
        assertTrue(FinnaceApplication.isMainProcess(context))
        assertFalse(FinnaceApplication.hasValidApiKey(""))
        assertFalse(FinnaceApplication.hasValidApiKey("YOUR_APPMETRICA_API_KEY"))
        assertFalse(FinnaceApplication.hasValidApiKey("placeholder_key"))
        assertTrue(FinnaceApplication.hasValidApiKey("12345678-1234-1234-1234-1234567890ab"))
    }

    @Test
    fun roomMigration2To3_preservesDepositsAndCreatesSavingsMovementsTable() {
        val dbName = "migration_2_3_test.db"
        context.deleteDatabase(dbName)
        val helper = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(2) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS deposits (
                                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                                bankName TEXT NOT NULL,
                                title TEXT NOT NULL,
                                ownerLabel TEXT NOT NULL,
                                principalKopecks INTEGER NOT NULL,
                                annualRateBps INTEGER NOT NULL,
                                startEpochDay INTEGER NOT NULL,
                                endEpochDay INTEGER NOT NULL,
                                payoutMode TEXT NOT NULL,
                                note TEXT NOT NULL,
                                notify7Days INTEGER NOT NULL,
                                notify3Days INTEGER NOT NULL,
                                notify1Day INTEGER NOT NULL,
                                notifyOnDay INTEGER NOT NULL,
                                isClosed INTEGER NOT NULL
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            INSERT INTO deposits (id, bankName, title, ownerLabel, principalKopecks, annualRateBps, startEpochDay, endEpochDay, payoutMode, note, notify7Days, notify3Days, notify1Day, notifyOnDay, isClosed)
                            VALUES (7, 'Сбер', 'Старый вклад', 'Я', 10000000, 1900, 20000, 20180, 'END_OF_TERM', '', 1, 1, 1, 1, 0)
                            """.trimIndent()
                        )
                    }

                    override fun onUpgrade(
                        db: androidx.sqlite.db.SupportSQLiteDatabase,
                        oldVersion: Int,
                        newVersion: Int
                    ) = Unit
                })
                .build()
        )
        try {
            val rawDb = helper.writableDatabase
            AppDatabase.MIGRATION_2_3.migrate(rawDb)

            rawDb.query("SELECT productType, payoutDay, promoRateBps, capitalizationEnabled FROM deposits WHERE id = 7").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("DEPOSIT", cursor.getString(0))
                assertEquals(1, cursor.getInt(1))
                assertTrue(cursor.isNull(2))
                assertEquals(1, cursor.getInt(3))
            }
            rawDb.execSQL(
                "INSERT INTO savings_movements (depositId, amountDeltaKopecks, epochDay, note, createdAt) VALUES (7, 500000, 20010, 'Тест', 123456)"
            )
            rawDb.query("SELECT COUNT(*) FROM savings_movements WHERE depositId = 7").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
            }

            // Continue chain: MIGRATION_3_4 preserves existing rows with safe nullable/default values
            AppDatabase.MIGRATION_3_4.migrate(rawDb)
            rawDb.query("SELECT plannedEndEpochDay, excludeFromLiquidityBuffer FROM deposits WHERE id = 7").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertTrue(cursor.isNull(0))
                assertEquals(0, cursor.getInt(1))
            }
        } finally {
            helper.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun backupCodec_decodesLegacyV3JsonWithDefaultsForNewSavingsFields() {
        val v3Json = """
            {
              "app": "finnace",
              "schemaVersion": 3,
              "exportedAtMillis": 1766318400000,
              "preferences": { "creditRemindersEnabled": true, "depositRemindersEnabled": true },
              "accounts": [],
              "categories": [],
              "creditCards": [],
              "deposits": [
                {
                  "id": 9,
                  "bankName": "Сбер",
                  "title": "Старый счёт",
                  "ownerLabel": "",
                  "principalKopecks": 5000000,
                  "annualRateBps": 1600,
                  "startEpochDay": 20000,
                  "endEpochDay": 20030,
                  "payoutMode": "MONTHLY_PAYOUT",
                  "note": "",
                  "notify7Days": true,
                  "notify3Days": true,
                  "notify1Day": true,
                  "notifyOnDay": true,
                  "isClosed": false,
                  "productType": "SAVINGS_DAILY",
                  "payoutDay": 31,
                  "capitalizationEnabled": false
                }
              ],
              "savingsMovements": [],
              "transactions": []
            }
        """.trimIndent()
        val decoded = BackupCodec.decode(v3Json).getOrThrow()
        assertEquals(3, decoded.schemaVersion)
        val dep = decoded.deposits.single()
        assertEquals(9L, dep.id)
        assertEquals(null, dep.plannedEndEpochDay)
        assertFalse(dep.excludeFromLiquidityBuffer)
    }
}

