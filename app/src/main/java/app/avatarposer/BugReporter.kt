package app.avatarposer

import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * Hands-off bug reporting for Avatar Poser — same system as the rest of
 * Joe's apps (see bug-report-endpoint/WIRING.md in the family docs):
 *
 *  - capture() builds a BugReport schema-v1 JSON object, redacts it, and
 *    writes it to the on-disk queue FIRST. Nothing is ever only in memory.
 *  - flush() POSTs queued reports in the background to the public endpoint
 *    with the app key as a Bearer token. A report leaves the queue only on
 *    a 200 (a 200-duplicate also drops it — retries are idempotent).
 *    401 / 413 / 422 / network errors keep it queued for the next flush.
 *  - No UI, no mail composer, no tap-to-send, ever. Any failure here must
 *    never take the app down: every entry point swallows its own errors.
 *
 * The key arrives via BuildConfig.BUG_REPORT_KEY, which CI fills from the
 * GitHub Actions secret of the same name. It is a write-only ingest key:
 * it can only submit reports to this one endpoint. A blank key (local dev
 * builds) makes flush() a no-op while reports keep queueing on disk.
 *
 * This class is deliberately Android-free (files are passed in as a
 * java.io.File) so its queue / redact / JSON logic can be exercised on a
 * plain JVM in tests.
 */
class BugReporter(
    private val queueDir: File,
    private val appVersion: String,
    private val appKey: String,
    private val endpoint: String = DEFAULT_ENDPOINT,
) {
    private val counter = AtomicInteger(0)
    private val logLines = ArrayDeque<String>()

    @Synchronized
    fun addLog(line: String) {
        try {
            logLines.addLast(redact(line).take(MAX_LOG_LINE))
            while (logLines.size > MAX_LOG_LINES) logLines.removeFirst()
        } catch (t: Throwable) { /* never crash the caller */ }
    }

    @Synchronized
    private fun logSnapshot(): List<String> = logLines.toList()

    /** Build, redact, and persist a report. Returns its id, or null on failure. */
    fun capture(kind: String, title: String, detail: String): String? {
        return try {
            val epochMs = System.currentTimeMillis()
            val id = "$epochMs-android-${counter.incrementAndGet()}-" +
                UUID.randomUUID().toString().take(6)
            val json = buildJson(
                id = id,
                epochMs = epochMs,
                kind = kind,
                title = redact(title).take(MAX_TITLE),
                detail = redact(detail).take(MAX_DETAIL),
                logTail = logSnapshot(),
            )
            queueDir.mkdirs()
            File(queueDir, id + ".json").writeText(json, Charsets.UTF_8)
            id
        } catch (t: Throwable) {
            null
        }
    }

    fun captureThrowable(kind: String, title: String, t: Throwable): String? {
        val detail = buildString {
            append(t.toString())
            for (el in t.stackTrace.take(40)) append("\n  at ").append(el.toString())
            var cause = t.cause
            var depth = 0
            while (cause != null && depth < 3) {
                append("\nCaused by: ").append(cause.toString())
                cause = cause.cause
                depth++
            }
        }
        return capture(kind, title, detail)
    }

    /** Capture + kick a background flush. The normal entry point. */
    fun report(kind: String, title: String, detail: String) {
        capture(kind, title, detail)
        flushAsync()
    }

    /**
     * Install the crash hook: an uncaught exception is captured and
     * persisted synchronously, then the previous handler runs (the
     * process still dies the normal way). Never flush from the dying
     * thread — the queued report goes out on the next launch's flush.
     */
    fun installCrashHandler() {
        try {
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                try {
                    captureThrowable(
                        "CRASH",
                        "Uncaught: ${error.javaClass.simpleName} in ${thread.name}",
                        error,
                    )
                } catch (t: Throwable) { /* dying anyway */ }
                previous?.uncaughtException(thread, error)
            }
        } catch (t: Throwable) { /* never crash the caller */ }
    }

    fun queuedCount(): Int =
        try { queueDir.listFiles { f -> f.name.endsWith(".json") }?.size ?: 0 }
        catch (t: Throwable) { 0 }

    fun flushAsync() {
        if (appKey.isBlank() || endpoint.isBlank()) return
        thread(name = "bug-report-flush", isDaemon = true) {
            try { flush() } catch (t: Throwable) { /* queued for next time */ }
        }
    }

    /**
     * POST every queued report, oldest first. Deletes a file only on 200.
     * Returns how many were delivered. Safe to call from any background
     * thread; never throws.
     */
    fun flush(): Int {
        if (appKey.isBlank() || endpoint.isBlank()) return 0
        var delivered = 0
        val files = try {
            queueDir.listFiles { f -> f.name.endsWith(".json") }?.sortedBy { it.name }
        } catch (t: Throwable) { null } ?: return 0
        for (file in files) {
            val body = try { file.readBytes() } catch (t: Throwable) { continue }
            if (body.size > MAX_REPORT_BYTES) { file.delete(); continue }
            val code = try { post(body) } catch (t: Throwable) { -1 }
            if (code == 200) {
                try { file.delete() } catch (t: Throwable) { }
                delivered++
            }
            // 401 (bad key), 413, 422, 5xx, network: keep queued, no tight retry.
        }
        return delivered
    }

    private fun post(body: ByteArray): Int {
        val conn = URL(endpoint).openConnection() as HttpURLConnection
        return try {
            conn.requestMethod = "POST"
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Authorization", "Bearer $appKey")
            conn.outputStream.use { it.write(body) }
            conn.responseCode
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        const val DEFAULT_ENDPOINT = "https://bug-report-endpoint.kalaeon.workers.dev/report"
        private const val TIMEOUT_MS = 15_000
        private const val MAX_REPORT_BYTES = 256 * 1024
        private const val MAX_TITLE = 300
        private const val MAX_DETAIL = 60_000
        private const val MAX_LOG_LINES = 100
        private const val MAX_LOG_LINE = 500

        // Mirrors the server-side secret patterns (collector + Worker):
        // a report containing any of these is rejected with 422, so the
        // client redacts them at capture time instead.
        private val SECRET_PATTERNS = listOf(
            Regex("(?i)password\\s*[:=]\\s*\\S+"),
            Regex("(?i)bearer\\s+[A-Za-z0-9._-]{8,}"),
            Regex("\\b\\d{6,12}:[A-Za-z0-9_-]{30,}\\b"),
            Regex("(?i)(api[_-]?key|secret|session[_-]?key)\\s*[:=]\\s*\\S{4,}"),
        )

        fun redact(text: String): String {
            var out = text
            for (pattern in SECRET_PATTERNS) out = pattern.replace(out, "[redacted]")
            return out
        }

        fun escapeJson(s: String): String = buildString(s.length + 16) {
            for (c in s) when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c < ' ') append(String.format("\\u%04x", c.code)) else append(c)
            }
        }

        /** BugReport schema v1 — the exact shape the endpoint accepts. */
        fun buildJson(
            id: String,
            epochMs: Long,
            kind: String,
            title: String,
            detail: String,
            logTail: List<String>,
            appVersion: String = "",
        ): String {
            val tail = logTail.joinToString(",") { "\"${escapeJson(it)}\"" }
            return "{" +
                "\"schema\":1," +
                "\"id\":\"${escapeJson(id)}\"," +
                "\"epochMs\":$epochMs," +
                "\"platform\":\"android\"," +
                "\"appVersion\":\"${escapeJson(appVersion)}\"," +
                "\"kind\":\"${escapeJson(kind)}\"," +
                "\"title\":\"${escapeJson(title)}\"," +
                "\"detail\":\"${escapeJson(detail)}\"," +
                "\"logTail\":[$tail]," +
                "\"context\":{\"app\":\"AvatarPoser\"}" +
                "}"
        }
    }

    // buildJson needs the version; wrap the companion call with ours.
    private fun buildJson(
        id: String, epochMs: Long, kind: String,
        title: String, detail: String, logTail: List<String>,
    ): String = buildJson(id, epochMs, kind, title, detail, logTail, appVersion)
}
