package com.logcatjsonreader

data class LogLine(val time: String, val pid: Int, val tag: String, val message: String)

object LogLineParser {
    // `adb logcat -v threadtime`: "12-11 17:08:01.123  1234  1234 D Tag: message"
    private val regex = Regex("""^(\d\d-\d\d \d\d:\d\d:\d\d\.\d+)\s+(\d+)\s+\d+\s+[VDIWEFA]\s+(.*?)\s*:\s?(.*)$""")

    fun parse(line: String): LogLine? {
        val m = regex.find(line) ?: return null
        return LogLine(m.groupValues[1].substringAfter(' '), m.groupValues[2].toInt(), m.groupValues[3], m.groupValues[4])
    }

    /** Parses `ps -A -o PID,NAME` output into pid -> process name. */
    fun parsePs(lines: List<String>): Map<Int, String> =
        lines.mapNotNull { l ->
            val parts = l.trim().split(Regex("\\s+"), limit = 2)
            val pid = parts.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
            parts.getOrNull(1)?.let { pid to it }
        }.toMap()
}
