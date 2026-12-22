package com.example.telemetry

import android.util.Log
import com.example.BuildConfig
import io.appmetrica.analytics.AppMetrica
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

data class TelemetryEventRecord(
    val name: String,
    val params: Map<String, Any>,
    val timestampMillis: Long = System.currentTimeMillis()
)

interface TelemetrySink {
    fun reportEvent(name: String, params: Map<String, Any>)
    fun reportError(groupId: String, message: String, throwable: Throwable? = null)
    fun reportUnhandledException(throwable: Throwable)
    fun putErrorEnvironmentValue(key: String, value: String?)
    fun flush()
}

class AppMetricaTelemetrySink(
    private val sdkActive: () -> Boolean
) : TelemetrySink {
    private val tag = "FinnaceTelemetry"

    override fun reportEvent(name: String, params: Map<String, Any>) {
        if (BuildConfig.DEBUG) {
            Log.d(tag, "EVENT [$name] $params")
        }
        if (!sdkActive()) return
        runCatching {
            if (params.isEmpty()) {
                AppMetrica.reportEvent(name)
            } else {
                AppMetrica.reportEvent(name, params)
            }
        }.onFailure { err ->
            if (BuildConfig.DEBUG) Log.w(tag, "AppMetrica reportEvent failed for $name", err)
        }
    }

    override fun reportError(groupId: String, message: String, throwable: Throwable?) {
        if (BuildConfig.DEBUG) {
            Log.e(tag, "ERROR [$groupId] $message", throwable)
        }
        if (!sdkActive()) return
        runCatching {
            if (throwable != null) {
                AppMetrica.reportError(groupId, message, throwable)
            } else {
                AppMetrica.reportError(groupId, message)
            }
            AppMetrica.sendEventsBuffer()
        }.onFailure { err ->
            if (BuildConfig.DEBUG) Log.w(tag, "AppMetrica reportError failed", err)
        }
    }

    override fun reportUnhandledException(throwable: Throwable) {
        if (BuildConfig.DEBUG) {
            Log.e(tag, "UNHANDLED EXCEPTION", throwable)
        }
        if (!sdkActive()) return
        runCatching {
            AppMetrica.reportUnhandledException(throwable)
            AppMetrica.sendEventsBuffer()
        }
    }

    override fun putErrorEnvironmentValue(key: String, value: String?) {
        if (!sdkActive()) return
        runCatching {
            AppMetrica.putErrorEnvironmentValue(key, value)
        }
    }

    override fun flush() {
        if (!sdkActive()) return
        runCatching {
            AppMetrica.sendEventsBuffer()
        }
    }
}

/**
 * In-memory recording sink used in JVM and Robolectric tests to verify telemetry payloads.
 */
class RecordingTelemetrySink : TelemetrySink {
    val events: MutableList<TelemetryEventRecord> = CopyOnWriteArrayList()
    val errors: MutableList<Triple<String, String, Throwable?>> = CopyOnWriteArrayList()
    val errorEnv: MutableMap<String, String?> = mutableMapOf()
    var flushCount: Int = 0
        private set

    override fun reportEvent(name: String, params: Map<String, Any>) {
        events.add(TelemetryEventRecord(name = name, params = params.toMap()))
    }

    override fun reportError(groupId: String, message: String, throwable: Throwable?) {
        errors.add(Triple(groupId, message, throwable))
    }

    override fun reportUnhandledException(throwable: Throwable) {
        errors.add(Triple("unhandled", throwable.message ?: throwable::class.java.simpleName, throwable))
    }

    override fun putErrorEnvironmentValue(key: String, value: String?) {
        errorEnv[key] = value
    }

    override fun flush() {
        flushCount++
    }

    fun clear() {
        events.clear()
        errors.clear()
        errorEnv.clear()
        flushCount = 0
    }
}

/**
 * Centralized background telemetry facade for Yandex AppMetrica.
 * Logs every user action, state mutation, calculation result, validation rejection,
 * alarm reschedule, and caught/uncaught error with full debugging context.
 */
object AppTelemetry {

    private val isSdkActivated = AtomicBoolean(false)

    @Volatile
    private var sink: TelemetrySink = AppMetricaTelemetrySink { isSdkActivated.get() }

    fun markSdkActivated(active: Boolean) {
        isSdkActivated.set(active)
    }

    fun isActivated(): Boolean = isSdkActivated.get()

    internal fun setSinkForTesting(testSink: TelemetrySink) {
        sink = testSink
    }

    internal fun resetSink() {
        sink = AppMetricaTelemetrySink { isSdkActivated.get() }
    }

    fun logEvent(
        name: String,
        params: Map<String, Any?> = emptyMap(),
        flushImmediately: Boolean = false
    ) {
        val sanitized = linkedMapOf<String, Any>()
        for ((k, v) in params) {
            if (v != null) {
                sanitized[k] = when (v) {
                    is Number, is Boolean, is String -> v
                    is Map<*, *>, is List<*> -> v
                    else -> v.toString()
                }
            }
        }
        sink.putErrorEnvironmentValue("last_event", name)
        sink.reportEvent(name, sanitized)
        if (flushImmediately) {
            sink.flush()
        }
    }

    fun logError(
        groupId: String,
        message: String,
        throwable: Throwable? = null,
        extraParams: Map<String, Any?> = emptyMap()
    ) {
        if (extraParams.isNotEmpty()) {
            logEvent(
                name = "debug_error_context",
                params = extraParams + mapOf("group_id" to groupId, "message" to message),
                flushImmediately = false
            )
        }
        sink.reportError(groupId, message, throwable)
    }

    fun logUnhandledException(throwable: Throwable) {
        sink.reportUnhandledException(throwable)
    }

    fun updateEnvironment(values: Map<String, String?>) {
        for ((k, v) in values) {
            sink.putErrorEnvironmentValue(k, v)
        }
    }

    fun flush() {
        sink.flush()
    }

    fun formatRubles(kopecks: Long): Double = kopecks.toDouble() / 100.0
}
