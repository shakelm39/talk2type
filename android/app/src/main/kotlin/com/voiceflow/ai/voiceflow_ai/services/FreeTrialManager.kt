package com.voiceflow.ai.voiceflow_ai.services

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

data class NativeFreeTrialStatus(
    val isScheduleActive: Boolean,
    val isExpired: Boolean,
    val isBeforeWindow: Boolean,
    val expiresAtMs: Long,
    val remainingMs: Long
) {
    val isLocked: Boolean get() = isScheduleActive && (isExpired || isBeforeWindow)
}

/**
 * Evaluates & caches the remote free-trial schedule set on license.ayyzan.com hub.
 * Pure Kotlin evaluation logic so JVM unit tests work without Android framework mocks.
 */
object FreeTrialManager {

    private const val PREFS_NAME = "FlutterSharedPreferences"
    private const val DOUBLE_PREFIX = "VGhpcyBpcyB0aGUgcHJlZml4IGZvciBEb3VibGUu"

    const val KEY_IS_PRO = "flutter.vf_is_pro"
    const val KEY_DEMO_ENABLED = "flutter.vf_demo_enabled"
    const val KEY_DEMO_DAYS = "flutter.vf_demo_days"
    const val KEY_DEMO_HOURS = "flutter.vf_demo_hours"
    const val KEY_DEMO_DAILY_LIMIT = "flutter.vf_demo_daily_limit"
    const val KEY_DEMO_START_AT_MS = "flutter.vf_demo_start_at_ms"
    const val KEY_DEMO_END_AT_MS = "flutter.vf_demo_end_at_ms"
    const val KEY_TRIAL_STARTED_AT_MS = "flutter.vf_trial_started_at_ms"
    const val KEY_SERVER_CLOCK_OFFSET_MS = "flutter.vf_server_clock_offset_ms"
    const val KEY_MAX_SEEN_TIME_MS = "flutter.vf_max_seen_time_ms"
    const val KEY_HUB_INFO_FETCHED_AT_MS = "flutter.vf_hub_info_fetched_at_ms"
    const val KEY_LICENSE_ENDPOINT = "flutter.vf_license_endpoint"
    const val KEY_LICENSE_APP_ID = "flutter.vf_license_app_id"

    const val DEFAULT_FREE_DAILY_LIMIT = 20
    private const val HUB_REFRESH_INTERVAL_MS = 6L * 3600L * 1000L // 6 hours
    private const val MS_PER_HOUR = 3600.0 * 1000.0
    private const val MS_PER_DAY = 24.0 * MS_PER_HOUR

    private val isRefreshing = AtomicBoolean(false)

    fun computeTrustedNowMs(
        deviceNowMs: Long,
        serverClockOffsetMs: Long,
        maxSeenTimeMs: Long
    ): Long {
        return max(deviceNowMs + serverClockOffsetMs, maxSeenTimeMs)
    }

    fun evaluate(
        isPro: Boolean,
        demoEnabled: Boolean,
        demoDays: Double,
        demoHours: Double = 0.0,
        demoStartAtMs: Long = 0L,
        demoEndAtMs: Long = 0L,
        trialStartedAtMs: Long = 0L,
        nowMs: Long
    ): NativeFreeTrialStatus {
        if (isPro || !demoEnabled) {
            return NativeFreeTrialStatus(
                isScheduleActive = false,
                isExpired = false,
                isBeforeWindow = false,
                expiresAtMs = 0L,
                remainingMs = -1L
            )
        }

        if (demoStartAtMs > 0L && nowMs < demoStartAtMs) {
            return NativeFreeTrialStatus(
                isScheduleActive = true,
                isExpired = false,
                isBeforeWindow = true,
                expiresAtMs = demoEndAtMs,
                remainingMs = 0L
            )
        }

        val durationMs: Long = when {
            demoHours > 0.0 -> (demoHours * MS_PER_HOUR).roundToLong()
            demoDays > 0.0 -> (demoDays * MS_PER_DAY).roundToLong()
            else -> 0L
        }

        val effectiveStart = when {
            trialStartedAtMs > 0L -> trialStartedAtMs
            demoStartAtMs > 0L -> demoStartAtMs
            else -> nowMs
        }

        val relativeEnd = when {
            durationMs > 0L -> effectiveStart + durationMs
            demoEndAtMs > 0L -> demoEndAtMs
            else -> effectiveStart
        }

        val expiresAtMs = when {
            demoEndAtMs > 0L && durationMs > 0L -> min(demoEndAtMs, relativeEnd)
            demoEndAtMs > 0L -> demoEndAtMs
            else -> relativeEnd
        }

        val isExpired = if (durationMs <= 0L && demoEndAtMs <= 0L) {
            true
        } else {
            expiresAtMs > 0L && nowMs >= expiresAtMs
        }
        val remainingMs = if (isExpired) 0L else max(0L, expiresAtMs - nowMs)

        return NativeFreeTrialStatus(
            isScheduleActive = true,
            isExpired = isExpired,
            isBeforeWindow = false,
            expiresAtMs = expiresAtMs,
            remainingMs = remainingMs
        )
    }

    fun getStatus(context: Context): NativeFreeTrialStatus {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val isPro = prefs.getBoolean(KEY_IS_PRO, false)
        val demoEnabled = prefs.getBoolean(KEY_DEMO_ENABLED, false)
        val demoDays = readDoublePref(prefs, KEY_DEMO_DAYS, 1.0)
        val demoHours = readDoublePref(prefs, KEY_DEMO_HOURS, 0.0)
        val demoStartAtMs = readLongPref(prefs, KEY_DEMO_START_AT_MS, 0L)
        val demoEndAtMs = readLongPref(prefs, KEY_DEMO_END_AT_MS, 0L)
        var trialStartedAtMs = readLongPref(prefs, KEY_TRIAL_STARTED_AT_MS, 0L)
        val offsetMs = readLongPref(prefs, KEY_SERVER_CLOCK_OFFSET_MS, 0L)
        val prevMaxSeen = readLongPref(prefs, KEY_MAX_SEEN_TIME_MS, 0L)

        val trustedNow = computeTrustedNowMs(System.currentTimeMillis(), offsetMs, prevMaxSeen)
        if (trustedNow > prevMaxSeen) {
            prefs.edit().putLong(KEY_MAX_SEEN_TIME_MS, trustedNow).apply()
        }
        if (!isPro && demoEnabled && trialStartedAtMs == 0L) {
            trialStartedAtMs = trustedNow
            prefs.edit().putLong(KEY_TRIAL_STARTED_AT_MS, trialStartedAtMs).apply()
        }

        return evaluate(
            isPro = isPro,
            demoEnabled = demoEnabled,
            demoDays = demoDays,
            demoHours = demoHours,
            demoStartAtMs = demoStartAtMs,
            demoEndAtMs = demoEndAtMs,
            trialStartedAtMs = trialStartedAtMs,
            nowMs = trustedNow
        )
    }

    fun isTrialLocked(context: Context): Boolean = getStatus(context).isLocked

    fun getEffectiveDailyLimit(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val demoEnabled = prefs.getBoolean(KEY_DEMO_ENABLED, false)
        if (!demoEnabled) return DEFAULT_FREE_DAILY_LIMIT
        val customLimit = readLongPref(prefs, KEY_DEMO_DAILY_LIMIT, 0L).toInt()
        return if (customLimit > 0) customLimit else DEFAULT_FREE_DAILY_LIMIT
    }

    /**
     * Background-only sync of /v1/apps/{appId}/info throttled at 6 hours so users who only
     * open the keyboard / floating mic still receive Hub schedule updates cleanly.
     */
    fun refreshAsyncIfStale(context: Context, executor: java.util.concurrent.Executor? = null) {
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_IS_PRO, false)) return

        val lastFetched = readLongPref(prefs, KEY_HUB_INFO_FETCHED_AT_MS, 0L)
        val deviceNow = System.currentTimeMillis()
        if (lastFetched > 0L && (deviceNow - lastFetched) < HUB_REFRESH_INTERVAL_MS) {
            return
        }
        if (!isRefreshing.compareAndSet(false, true)) return

        val task = Runnable {
            try {
                val baseUrl = (prefs.getString(KEY_LICENSE_ENDPOINT, null)?.takeIf { it.isNotBlank() }
                    ?: "https://license.ayyzan.com").trim().trimEnd('/')
                val appId = (prefs.getString(KEY_LICENSE_APP_ID, null)?.takeIf { it.isNotBlank() }
                    ?: "talk2type").trim()
                val conn = (URL("$baseUrl/v1/apps/$appId/info").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4500
                    readTimeout = 5000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14; Talk2Type)")
                }
                if (conn.responseCode == 200) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    applyHubJson(appCtx, body)
                }
                conn.disconnect()
            } catch (_: Exception) {
                // Keep cached schedule cleanly on offline errors
            } finally {
                isRefreshing.set(false)
            }
        }

        if (executor != null) {
            executor.execute(task)
        } else {
            Thread(task, "t2t-hub-sync").start()
        }
    }

    internal fun applyHubJson(context: Context, jsonBody: String) {
        val root = JSONObject(jsonBody)
        val demoObj = root.optJSONObject("demo")
            ?: root.optJSONObject("freeTrial")
            ?: root.optJSONObject("free_trial")
        if (demoObj == null && !root.has("demoEnabled") && !root.has("demo_enabled")) {
            return
        }

        val enabled = when {
            demoObj != null -> demoObj.optBoolean("enabled", false)
            root.has("demoEnabled") -> root.optBoolean("demoEnabled", false)
            else -> root.optBoolean("demo_enabled", false)
        }

        val days = when {
            demoObj?.has("days") == true -> demoObj.optDouble("days", 1.0)
            demoObj?.has("trialDays") == true -> demoObj.optDouble("trialDays", 1.0)
            demoObj?.has("trial_days") == true -> demoObj.optDouble("trial_days", 1.0)
            root.has("demoDays") -> root.optDouble("demoDays", 1.0)
            else -> 1.0
        }

        val hours = when {
            demoObj?.has("hours") == true -> demoObj.optDouble("hours", 0.0)
            demoObj?.has("trialHours") == true -> demoObj.optDouble("trialHours", 0.0)
            demoObj?.has("trial_hours") == true -> demoObj.optDouble("trial_hours", 0.0)
            root.has("demoHours") -> root.optDouble("demoHours", 0.0)
            else -> 0.0
        }

        val dailyLimit = when {
            demoObj?.has("dailyLimit") == true -> demoObj.optInt("dailyLimit", 0)
            demoObj?.has("daily_limit") == true -> demoObj.optInt("daily_limit", 0)
            root.has("freeDailyLimit") -> root.optInt("freeDailyLimit", 0)
            root.has("free_daily_limit") -> root.optInt("free_daily_limit", 0)
            else -> 0
        }

        val startAtMs = parseJsonEpochMs(demoObj, root, listOf("startAt", "start_at", "startsAt", "starts_at"))
        val endAtMs = parseJsonEpochMs(demoObj, root, listOf("endAt", "end_at", "endsAt", "ends_at", "until"))
        val serverTimeMs = parseAnyEpochMs(
            if (root.has("serverTime")) root.opt("serverTime") else root.opt("server_time")
        )

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val deviceNow = System.currentTimeMillis()
        val prevOffset = readLongPref(prefs, KEY_SERVER_CLOCK_OFFSET_MS, 0L)
        val newOffset = if (serverTimeMs > 0L) serverTimeMs - deviceNow else prevOffset
        val prevMax = readLongPref(prefs, KEY_MAX_SEEN_TIME_MS, 0L)
        val trustedNow = max(if (serverTimeMs > 0L) serverTimeMs else deviceNow + newOffset, prevMax)
        val prevTrialStart = readLongPref(prefs, KEY_TRIAL_STARTED_AT_MS, 0L)

        val edit = prefs.edit()
            .putLong(KEY_SERVER_CLOCK_OFFSET_MS, newOffset)
            .putLong(KEY_MAX_SEEN_TIME_MS, trustedNow)
            .putBoolean(KEY_DEMO_ENABLED, enabled)
            .putString(KEY_DEMO_DAYS, "$DOUBLE_PREFIX$days")
            .putString(KEY_DEMO_HOURS, "$DOUBLE_PREFIX$hours")
            .putLong(KEY_DEMO_DAILY_LIMIT, dailyLimit.toLong())
            .putLong(KEY_DEMO_START_AT_MS, startAtMs)
            .putLong(KEY_DEMO_END_AT_MS, endAtMs)
            .putLong(KEY_HUB_INFO_FETCHED_AT_MS, deviceNow)

        if (enabled && prevTrialStart == 0L) {
            edit.putLong(KEY_TRIAL_STARTED_AT_MS, trustedNow)
        }
        edit.apply()
    }

    private fun parseJsonEpochMs(demoObj: JSONObject?, root: JSONObject, keys: List<String>): Long {
        for (k in keys) {
            if (demoObj != null && demoObj.has(k) && !demoObj.isNull(k)) {
                val parsed = parseAnyEpochMs(demoObj.opt(k))
                if (parsed > 0L) return parsed
            }
            if (root.has(k) && !root.isNull(k)) {
                val parsed = parseAnyEpochMs(root.opt(k))
                if (parsed > 0L) return parsed
            }
        }
        return 0L
    }

    internal fun parseAnyEpochMs(raw: Any?): Long {
        return when (raw) {
            null -> 0L
            is Number -> {
                val v = raw.toLong()
                when {
                    v <= 0L -> 0L
                    v < 1_000_000_000_000L -> v * 1000L
                    else -> v
                }
            }
            is String -> {
                val s = raw.trim()
                if (s.isEmpty()) return 0L
                val n = s.toDoubleOrNull()
                if (n != null) {
                    val v = n.toLong()
                    return if (v <= 0L) 0L else if (v < 1_000_000_000_000L) v * 1000L else v
                }
                parseIsoToMs(s)
            }
            else -> 0L
        }
    }

    private fun parseIsoToMs(iso: String): Long {
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSX",
            "yyyy-MM-dd'T'HH:mm:ssX",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd"
        )
        for (p in patterns) {
            try {
                return SimpleDateFormat(p, Locale.US).parse(iso)?.time ?: continue
            } catch (_: Exception) {}
        }
        return 0L
    }

    private fun readLongPref(prefs: SharedPreferences, key: String, defaultVal: Long): Long {
        return try {
            when (val raw = prefs.all[key]) {
                is Long -> raw
                is Int -> raw.toLong()
                is Number -> raw.toLong()
                is String -> raw.toLongOrNull() ?: defaultVal
                else -> defaultVal
            }
        } catch (_: Exception) {
            defaultVal
        }
    }

    private fun readDoublePref(prefs: SharedPreferences, key: String, defaultVal: Double): Double {
        return try {
            when (val raw = prefs.all[key]) {
                is Double -> raw
                is Float -> raw.toDouble()
                is Number -> raw.toDouble()
                is String -> {
                    val s = if (raw.startsWith(DOUBLE_PREFIX)) raw.removePrefix(DOUBLE_PREFIX) else raw
                    s.toDoubleOrNull() ?: defaultVal
                }
                else -> defaultVal
            }
        } catch (_: Exception) {
            defaultVal
        }
    }
}
