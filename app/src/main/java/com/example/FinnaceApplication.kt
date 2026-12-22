package com.example

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.Build
import android.os.Process
import android.util.Log
import com.example.telemetry.AppTelemetry
import io.appmetrica.analytics.AppMetrica
import io.appmetrica.analytics.AppMetricaConfig
import java.io.File

class FinnaceApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        if (!isMainProcess(this)) {
            return
        }
        initAppMetrica()
        installCrashHook()
    }

    private fun initAppMetrica() {
        val isRobolectric = Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
        val rawKey = runCatching { BuildConfig.APPMETRICA_API_KEY }.getOrDefault("").trim()
        val hasValidKey = rawKey.isNotEmpty() &&
            rawKey != "YOUR_APPMETRICA_API_KEY" &&
            !rawKey.contains("PLACEHOLDER", ignoreCase = true)

        if (isRobolectric || !hasValidKey) {
            AppTelemetry.markSdkActivated(false)
            AppTelemetry.logEvent(
                name = "app_launch",
                params = mapOf(
                    "appmetrica_active" to false,
                    "reason" to if (isRobolectric) "robolectric_test" else "missing_api_key",
                    "version_name" to BuildConfig.VERSION_NAME,
                    "version_code" to BuildConfig.VERSION_CODE,
                    "debug_build" to BuildConfig.DEBUG,
                    "sdk_int" to Build.VERSION.SDK_INT
                )
            )
            return
        }

        runCatching {
            repairBrokenAppMetricaDatabases(this)

            val builder = AppMetricaConfig.newConfigBuilder(rawKey)
                .withAppVersion(BuildConfig.VERSION_NAME)
                .withCrashReporting(true)
                .withNativeCrashReporting(true)
                .withAnrMonitoring(true)
                .withSessionTimeout(30)
                .withDispatchPeriodSeconds(15)
                .withMaxReportsCount(10)
                .withLocationTracking(false)
                .withRevenueAutoTrackingEnabled(false)
                .withAdvIdentifiersTracking(false)
                .withAppOpenTrackingEnabled(false)
                .withErrorEnvironmentValue("version_name", BuildConfig.VERSION_NAME)
                .withErrorEnvironmentValue("version_code", BuildConfig.VERSION_CODE.toString())
                .withErrorEnvironmentValue("debug_build", BuildConfig.DEBUG.toString())
                .withErrorEnvironmentValue("device_model", "${Build.MANUFACTURER} ${Build.MODEL}")
                .withErrorEnvironmentValue("android_sdk", Build.VERSION.SDK_INT.toString())

            if (BuildConfig.DEBUG) {
                builder.withLogs()
            }

            val config = builder.build()
            AppMetrica.activate(this, config)
            AppMetrica.enableActivityAutoTracking(this)
            AppTelemetry.markSdkActivated(true)
            AppTelemetry.logEvent(
                name = "app_launch",
                params = mapOf(
                    "appmetrica_active" to true,
                    "version_name" to BuildConfig.VERSION_NAME,
                    "version_code" to BuildConfig.VERSION_CODE,
                    "debug_build" to BuildConfig.DEBUG,
                    "sdk_int" to Build.VERSION.SDK_INT,
                    "device" to "${Build.MANUFACTURER} ${Build.MODEL}"
                ),
                flushImmediately = false
            )
        }.onFailure { err ->
            AppTelemetry.markSdkActivated(false)
            AppTelemetry.logError("appmetrica_init", "Failed to activate AppMetrica SDK", err)
        }
    }

    private fun installCrashHook() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                AppTelemetry.updateEnvironment(mapOf("crash_thread" to thread.name))
                AppTelemetry.logUnhandledException(throwable)
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    companion object {
        private const val TAG = "FinnaceApplication"
        private const val USER_ROOM_DB_PREFIX = "balance_finance.db"

        internal fun isMainProcess(context: Context): Boolean {
            val processName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching { getProcessName() }.getOrNull()
            } else {
                val pid = Process.myPid()
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                am?.runningAppProcesses?.firstOrNull { it.pid == pid }?.processName
            }
            return processName.isNullOrBlank() || processName == context.packageName
        }

        /**
         * Inspects ONLY Yandex AppMetrica's internal SQLite files (never touching the user's
         * Room database `balance_finance.db`). If an AppMetrica SQLite file was left empty,
         * corrupt, or missing its required `binary_data` table (for example after an interrupted
         * install or legacy auto-backup), removes that broken SDK cache file before activation
         * so AppMetrica cleanly recreates its schema.
         */
        internal fun repairBrokenAppMetricaDatabases(context: Context): Int {
            val candidateFiles = linkedSetOf<File>()

            val noBackupAppMetricaDir = File(context.noBackupFilesDir, "appmetrica")
            collectCandidateDbFiles(noBackupAppMetricaDir, includeAllDbFiles = true, out = candidateFiles)

            val databasesDir = context.getDatabasePath(USER_ROOM_DB_PREFIX).parentFile
            collectCandidateDbFiles(databasesDir, includeAllDbFiles = false, out = candidateFiles)

            var repairedCount = 0
            for (dbFile in candidateFiles) {
                if (dbFile.name.startsWith(USER_ROOM_DB_PREFIX)) continue
                if (!dbFile.isFile) continue
                if (isAppMetricaDbBroken(dbFile)) {
                    if (deleteSqliteFileWithSidecars(dbFile)) {
                        repairedCount++
                        if (BuildConfig.DEBUG) {
                            Log.w(TAG, "Removed broken AppMetrica cache DB before activation: ${dbFile.name}")
                        }
                    }
                }
            }
            return repairedCount
        }

        private fun collectCandidateDbFiles(
            root: File?,
            includeAllDbFiles: Boolean,
            out: MutableSet<File>
        ) {
            if (root == null || !root.exists()) return
            root.walkTopDown().maxDepth(4).forEach { file ->
                if (!file.isFile) return@forEach
                val lower = file.name.lowercase()
                if (lower.startsWith(USER_ROOM_DB_PREFIX)) return@forEach
                if (lower.endsWith("-wal") || lower.endsWith("-shm") || lower.endsWith("-journal")) {
                    return@forEach
                }
                val looksLikeDb = lower.endsWith(".db") ||
                    lower.startsWith("db_metrica") ||
                    lower.startsWith("appmetrica_") ||
                    lower.startsWith("metrica_")
                if (!looksLikeDb) return@forEach
                if (includeAllDbFiles || isAppMetricaDbName(lower)) {
                    out.add(file)
                }
            }
        }

        private fun isAppMetricaDbName(lowerName: String): Boolean {
            return lowerName.contains("metrica") ||
                lowerName == "service_main.db" ||
                lowerName == "client.db" ||
                lowerName == "auto_inapp.db" ||
                lowerName.startsWith("component_")
        }

        private fun isAppMetricaDbBroken(dbFile: File): Boolean {
            if (dbFile.length() == 0L) return true
            var db: SQLiteDatabase? = null
            return try {
                db = SQLiteDatabase.openDatabase(
                    dbFile.absolutePath,
                    null,
                    SQLiteDatabase.OPEN_READONLY
                )
                val tables = mutableSetOf<String>()
                db.rawQuery(
                    "SELECT name FROM sqlite_master WHERE type = 'table'",
                    null
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        tables.add(cursor.getString(0))
                    }
                }
                val userTables = tables.filterNot {
                    it == "android_metadata" || it == "sqlite_sequence"
                }
                if (userTables.isEmpty()) {
                    true
                } else {
                    val lower = dbFile.name.lowercase()
                    val requiresBinaryData = lower == "service_main.db" ||
                        lower == "auto_inapp.db" ||
                        lower == "client.db" ||
                        lower.contains("metrica")
                    requiresBinaryData && "binary_data" !in tables && "preferences" !in tables && "events" !in tables
                }
            } catch (_: Throwable) {
                true
            } finally {
                runCatching { db?.close() }
            }
        }

        private fun deleteSqliteFileWithSidecars(dbFile: File): Boolean {
            val deletedMain = runCatching { dbFile.delete() }.getOrDefault(false)
            listOf("-wal", "-shm", "-journal").forEach { suffix ->
                runCatching { File(dbFile.absolutePath + suffix).delete() }
            }
            return deletedMain
        }
    }
}

