package com.example

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Process
import com.example.telemetry.AppTelemetry
import io.appmetrica.analytics.AppMetrica
import io.appmetrica.analytics.AppMetricaConfig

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
    }
}

