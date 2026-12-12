package com.logcatjsonreader

import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.google.gson.JsonParser

object JsonExtractor {
    private val pretty = GsonBuilder().setPrettyPrinting().serializeNulls().create()

    /** Finds all valid top-level JSON objects/arrays embedded in a single log line. */
    fun extract(line: String): List<String> {
        val result = mutableListOf<String>()
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (c == '{' || c == '[') {
                val end = findMatching(line, i)
                if (end > 0) {
                    val candidate = line.substring(i, end + 1)
                    if (parse(candidate) != null) {
                        result += candidate
                        i = end + 1
                        continue
                    }
                }
            }
            i++
        }
        return result
    }

    /** Index of the bracket closing the one at [start], or -1. Respects strings and escapes. */
    private fun findMatching(s: String, start: Int): Int {
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until s.length) {
            val c = s[i]
            if (inString) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
                continue
            }
            when (c) {
                '"' -> inString = true
                '{', '[' -> depth++
                '}', ']' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
        }
        return -1
    }

    fun parse(text: String): JsonElement? = try {
        val e = JsonParser.parseString(text)
        if (e.isJsonObject || e.isJsonArray) e else null
    } catch (_: Exception) {
        null
    }

    fun beautify(json: String): String = parse(json)?.let { pretty.toJson(it) } ?: json
}

/** Beautified JSON with object keys sorted, so the diff viewer ignores key order. */
fun JsonExtractor.canonical(json: String): String {
    fun sort(e: JsonElement): JsonElement = when {
        e.isJsonObject -> com.google.gson.JsonObject().also { o ->
            e.asJsonObject.keySet().sorted().forEach { k -> o.add(k, sort(e.asJsonObject.get(k))) }
        }
        e.isJsonArray -> com.google.gson.JsonArray().also { a -> e.asJsonArray.forEach { a.add(sort(it)) } }
        else -> e
    }
    val parsed = parse(json) ?: return json
    return beautify(sort(parsed).toString())
}
