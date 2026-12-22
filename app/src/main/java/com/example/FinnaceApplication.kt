package com.example

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.Build
import android.os.Process
import com.example.telemetry.AppTelemetry
import io.appmetrica.analytics.AppMetrica
import io.appmetrica.analytics.AppMetricaConfig
import java.io.File
import java.io.FileInputStream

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
        val hasValidKey = hasValidApiKey(rawKey)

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
            ensureAppMetricaAutoInappSchema(this)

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
        private val SQLITE3_HEADER = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
        internal const val APPMETRICA_DB_RELATIVE_DIR = "appmetrica/analytics/db"
        internal const val APPMETRICA_AUTO_INAPP_DB = "auto_inapp.db"

        internal fun hasValidApiKey(rawKey: String): Boolean {
            val trimmed = rawKey.trim()
            return trimmed.isNotEmpty() &&
                trimmed != "YOUR_APPMETRICA_API_KEY" &&
                !trimmed.contains("PLACEHOLDER", ignoreCase = true)
        }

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
         * Workaround for an internal AppMetrica 8.6.0 migration bug:
         * On first launch (last_migration_api_level < 116), AppMetrica's migration
         * opens `no_backup/appmetrica/analytics/db/auto_inapp.db` with a no-op onCreate script
         * and immediately executes `SELECT * FROM binary_data WHERE data_key = ?`, causing native
         * libsqlite to emit `E/SQLiteLog: (1) no such table: binary_data`.
         *
         * Only this exact database file is touched, and if an existing file does not begin with
         * the 16-byte SQLite 3 magic header, it is removed before opening so SQLite never logs
         * `file is not a database`.
         */
        internal fun ensureAppMetricaAutoInappSchema(
            context: Context,
            targetVersion: Int = runCatching { AppMetrica.getLibraryApiLevel() }
                .getOrDefault(116)
                .coerceAtLeast(1)
        ) {
            runCatching {
                val noBackupDir = context.noBackupFilesDir ?: return
                val dbDir = File(noBackupDir, APPMETRICA_DB_RELATIVE_DIR)
                if (!dbDir.exists() && !dbDir.mkdirs()) return
                val dbFile = File(dbDir, APPMETRICA_AUTO_INAPP_DB)

                if (dbFile.exists() && !hasSqlite3Header(dbFile)) {
                    deleteSqliteFileGroup(dbFile)
                }

                SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS binary_data (data_key TEXT PRIMARY KEY, value BLOB)"
                    )
                    if (db.version < targetVersion) {
                        db.version = targetVersion
                    }
                }
            }
        }

        internal fun hasSqlite3Header(file: File): Boolean {
            if (!file.isFile || file.length() < SQLITE3_HEADER.size) return false
            val header = ByteArray(SQLITE3_HEADER.size)
            val bytesRead = runCatching {
                FileInputStream(file).use { input -> input.read(header) }
            }.getOrDefault(-1)
            return bytesRead == SQLITE3_HEADER.size && header.contentEquals(SQLITE3_HEADER)
        }

        private fun deleteSqliteFileGroup(dbFile: File) {
            dbFile.delete()
            File("${dbFile.path}-journal").delete()
            File("${dbFile.path}-wal").delete()
            File("${dbFile.path}-shm").delete()
        }
    }
}


