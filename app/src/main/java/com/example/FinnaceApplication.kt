package com.example

import android.app.Application
import android.os.Build
import com.example.telemetry.AppTelemetry
import io.appmetrica.analytics.AppMetrica
import io.appmetrica.analytics.AppMetricaConfig

class FinnaceApplication : Application() {

    override fun onCreate() {
        super.onCreate()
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
            val builder = AppMetricaConfig.newConfigBuilder(rawKey)
                .withCrashReporting(true)
                .withNativeCrashReporting(true)
                .withAnrMonitoring(true)
                .withSessionTimeout(30)
                .withDispatchPeriodSeconds(15)
                .withMaxReportsCount(10)
                .withLocationTracking(false)
            if (BuildConfig.DEBUG) {
                builder.withLogs()
            }
            val config = builder.build()
            AppMetrica.activate(this, config)
            AppMetrica.enableActivityAutoTracking(this)
            AppTelemetry.markSdkActivated(true)
            AppTelemetry.updateEnvironment(
                mapOf(
                    "version_name" to BuildConfig.VERSION_NAME,
                    "version_code" to BuildConfig.VERSION_CODE.toString(),
                    "debug_build" to BuildConfig.DEBUG.toString(),
                    "device_model" to "${Build.MANUFACTURER} ${Build.MODEL}",
                    "android_sdk" to Build.VERSION.SDK_INT.toString()
                )
            )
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
                flushImmediately = true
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
}
