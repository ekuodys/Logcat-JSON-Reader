package com.logcatjsonreader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonDiffTest {
    private fun p(s: String) = JsonExtractor.parse(s)!!

    @Test fun detectsChangedAddedRemoved() {
        val d = JsonDiff.compare(p("""{"id":"1","status":"APPROVED","x":1}"""), p("""{"id":"1","status":"DECLINED","y":2}"""))
        assertEquals(
            listOf(
                JsonChange("$.status", JsonChange.Kind.CHANGED, "\"APPROVED\"", "\"DECLINED\""),
                JsonChange("$.x", JsonChange.Kind.REMOVED, "1", null),
                JsonChange("$.y", JsonChange.Kind.ADDED, null, "2"),
            ), d)
    }

    @Test fun keyOrderIsIrrelevant() {
        assertTrue(JsonDiff.compare(p("""{"a":1,"b":2}"""), p("""{"b":2,"a":1}""")).isEmpty())
    }

    @Test fun ignoredPathsAreSkipped() {
        assertTrue(JsonDiff.compare(p("""{"ts":1}"""), p("""{"ts":2}"""), setOf("$.ts")).isEmpty())
    }
}
