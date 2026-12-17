package com.logcatjsonreader

data class LogLine(val time: String, val pid: Int, val tid: Int, val tag: String, val message: String)

object LogLineParser {
    // `adb logcat -v threadtime`: "12-11 17:08:01.123  1234  1234 D Tag: message"
    private val regex = Regex("""^(\d\d-\d\d \d\d:\d\d:\d\d\.\d+)\s+(\d+)\s+(\d+)\s+[VDIWEFA]\s+(.*?)\s*:\s?(.*)$""")

    fun parse(line: String): LogLine? {
        val m = regex.find(line) ?: return null
        return LogLine(m.groupValues[1].substringAfter(' ').substringBefore('.'), m.groupValues[2].toInt(), m.groupValues[3].toInt(), m.groupValues[4], m.groupValues[5])
    }

    /** Parses `ps -A -o PID,NAME` output into pid -> process name. */
    fun parsePs(lines: List<String>): Map<Int, String> =
        lines.mapNotNull { l ->
            val parts = l.trim().split(Regex("\\s+"), limit = 2)
            val pid = parts.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
            parts.getOrNull(1)?.let { pid to it }
        }.toMap()
}

object AppNames {
    const val UNKNOWN = "unknown"
    private val packageRegex = Regex("""^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+$""")

    /** Groups secondary processes (`com.app:service`) under their app package. */
    fun normalize(processName: String) = processName.substringBefore(':')

    /** True for package-style names (`com.example.app`); false for native daemons, `init`, `pid 123`, etc. */
    fun isApplication(name: String) = packageRegex.matches(name)
}

/** Recognizes OkHttp logging-interceptor markers, e.g. `--> POST https://h/sale` or `<-- 200 https://h/transactions`. */
object HttpMarker {
    private val request = Regex("""^-->\s+(?!END)([A-Z]+)\s+(https?://\S+)""")
    private val response = Regex("""^<--\s+(\d{3})\s+(?:[A-Za-z ]*?\s)?(https?://\S+)""")

    /** Label like "→ POST /sale" or "← 200 /transactions", or null if not a marker. */
    fun label(message: String): String? {
        request.find(message)?.let { return "→ ${it.groupValues[1]} ${path(it.groupValues[2])}" }
        response.find(message)?.let { return "← ${it.groupValues[1]} ${path(it.groupValues[2])}" }
        return null
    }

    private val header = Regex("""^([A-Za-z][A-Za-z0-9-]*):\s+(.*)$""")

    /** An HTTP header line such as `Content-Type: application/json`, or null. */
    fun header(message: String): Pair<String, String>? =
        header.find(message)?.let { it.groupValues[1] to it.groupValues[2].trim() }

    /** `--> END GET` / `--> END POST (12-byte body)`: the request side of a call is finished. */
    fun isRequestEnd(message: String) = message.startsWith("--> END ")

    fun isEnd(message: String) = message.startsWith("<-- END HTTP")
    fun isMarker(message: String) = message.startsWith("-->") || message.startsWith("<--")

    private fun path(url: String): String = try {
        java.net.URI(url).rawPath?.ifEmpty { "/" } ?: "/"
    } catch (_: Exception) {
        url
    }
}
