package com.logcatjsonreader

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject

data class JsonChange(val path: String, val kind: Kind, val before: String?, val after: String?) {
    enum class Kind { ADDED, REMOVED, CHANGED }
}

object JsonDiff {
    /** Semantic comparison: object key order is irrelevant; paths in [ignore] are skipped. */
    fun compare(a: JsonElement, b: JsonElement, ignore: Set<String> = emptySet()): List<JsonChange> {
        val out = mutableListOf<JsonChange>()
        walk("$", a, b, ignore, out)
        return out
    }

    private fun walk(path: String, a: JsonElement?, b: JsonElement?, ignore: Set<String>, out: MutableList<JsonChange>) {
        if (path in ignore) return
        when {
            a == null && b != null -> out += JsonChange(path, JsonChange.Kind.ADDED, null, b.toString())
            a != null && b == null -> out += JsonChange(path, JsonChange.Kind.REMOVED, a.toString(), null)
            a == null || b == null -> Unit
            a is JsonObject && b is JsonObject ->
                (a.keySet() + b.keySet()).sorted().forEach { k -> walk("$path.$k", a.get(k), b.get(k), ignore, out) }
            a is JsonArray && b is JsonArray ->
                for (i in 0 until maxOf(a.size(), b.size())) {
                    walk("$path[$i]", a.getOrNull(i), b.getOrNull(i), ignore, out)
                }
            a != b -> out += JsonChange(path, JsonChange.Kind.CHANGED, a.toString(), b.toString())
        }
    }

    private fun JsonArray.getOrNull(i: Int): JsonElement? = if (i < size()) get(i) else null
}
