package com.logcatjsonreader

/**
 * Turns log messages into complete JSON values. A JSON value that starts on one log line and ends on a later one
 * (pretty-printed bodies, or long payloads split by logcat) is buffered per [key] and emitted once, whole.
 * A top-level array is therefore emitted as one array, never as separate items.
 */
class JsonAssembler(private val maxLines: Int = 5000, private val maxChars: Int = 2_000_000) {
    private class Buffer(val text: StringBuilder, var lines: Int, var lastLength: Int)

    private val buffers = HashMap<String, Buffer>()

    /** True while a JSON value started under [key] is still waiting for its closing bracket. */
    fun isBuffering(key: String) = buffers.containsKey(key)

    fun feed(key: String, message: String): List<String> {
        val buf = buffers[key]
        if (buf != null) {
            if (HttpMarker.isMarker(message)) buffers.remove(key) else return continueBuffer(key, buf, message)
        }
        return scan(key, message)
    }

    private fun continueBuffer(key: String, buf: Buffer, message: String): List<String> {
        // logcat splits very long lines mid-string; join those without a separator
        if (buf.lastLength < 3500) buf.text.append('\n')
        buf.text.append(message)
        buf.lines++
        buf.lastLength = message.length
        val s = buf.text.toString()
        val end = JsonExtractor.findMatching(s, 0)
        if (end > 0) {
            buffers.remove(key)
            val out = mutableListOf<String>()
            val candidate = s.substring(0, end + 1)
            if (JsonExtractor.parse(candidate) != null) out += candidate
            out += scan(key, s.substring(end + 1))
            return out
        }
        if (buf.lines > maxLines || buf.text.length > maxChars) buffers.remove(key)
        return emptyList()
    }

    private fun scan(key: String, message: String): List<String> {
        val out = mutableListOf<String>()
        var i = 0
        while (i < message.length) {
            val c = message[i]
            if (c == '{' || c == '[') {
                val end = JsonExtractor.findMatching(message, i)
                if (end > 0) {
                    val candidate = message.substring(i, end + 1)
                    if (JsonExtractor.parse(candidate) != null) {
                        out += candidate
                        i = end + 1
                        continue
                    }
                } else if (looksLikeStart(message, i)) {
                    buffers[key] = Buffer(StringBuilder(message.substring(i)), 1, message.length)
                    break
                }
            }
            i++
        }
        return out
    }

    private fun looksLikeStart(s: String, i: Int): Boolean {
        var j = i + 1
        while (j < s.length && s[j].isWhitespace()) j++
        if (j >= s.length) return true
        val n = s[j]
        return if (s[i] == '{') n == '"' else n == '{' || n == '[' || n == '"' || n.isDigit() || n == '-'
    }
}
