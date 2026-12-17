package com.logcatjsonreader

import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.google.gson.JsonParser
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.StringReader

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
    fun findMatching(s: String, start: Int): Int {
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

    /** Strict parse: rejects things like `[INFO]` that lenient parsing would accept as arrays. */
    fun parse(text: String): JsonElement? = try {
        val reader = JsonReader(StringReader(text))
        reader.setStrictness(Strictness.STRICT)
        val e = JsonParser.parseReader(reader)
        if (reader.peek() != JsonToken.END_DOCUMENT) null
        else if (e.isJsonObject || e.isJsonArray) e else null
    } catch (_: Exception) {
        null
    }

    /**
     * Log noise that parses as JSON but carries no information: `{}`, `[]`, and single-element arrays holding only
     * a scalar or an empty container (`[ 12345 ]`, `[null]`, `[[]]`).
     */
    fun isNoise(json: String): Boolean {
        val e = parse(json) ?: return false
        fun empty(x: JsonElement) = (x.isJsonObject && x.asJsonObject.size() == 0) || (x.isJsonArray && x.asJsonArray.size() == 0)
        return when {
            e.isJsonObject -> e.asJsonObject.size() == 0
            e.isJsonArray -> e.asJsonArray.let { a ->
                a.size() == 0 || (a.size() == 1 && (!(a[0].isJsonObject || a[0].isJsonArray) || empty(a[0])))
            }
            else -> false
        }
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
