package com.logcatjsonreader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoiseAndHeadersTest {
    @Test fun emptyContainersAreNoise() {
        assertTrue(JsonExtractor.isNoise("{}"))
        assertTrue(JsonExtractor.isNoise("[]"))
        assertTrue(JsonExtractor.isNoise("[ ]"))
    }

    @Test fun singleScalarArraysAreNoise() {
        assertTrue(JsonExtractor.isNoise("[ 12345 ]"))
        assertTrue(JsonExtractor.isNoise("""["x"]"""))
        assertTrue(JsonExtractor.isNoise("[null]"))
        assertTrue(JsonExtractor.isNoise("[[]]"))
        assertTrue(JsonExtractor.isNoise("[{}]"))
    }

    @Test fun realPayloadsAreKept() {
        assertFalse(JsonExtractor.isNoise("""{"a":1}"""))
        assertFalse(JsonExtractor.isNoise("""[{"a":1}]"""))
        assertFalse(JsonExtractor.isNoise("[1,2]"))
        assertFalse(JsonExtractor.isNoise("""[[1]]"""))
    }

    @Test fun parsesHeaderLines() {
        assertEquals("Content-Type" to "application/json; charset=UTF-8", HttpMarker.header("Content-Type: application/json; charset=UTF-8"))
        assertEquals("Authorization" to "Bearer abc", HttpMarker.header("Authorization: Bearer abc"))
    }

    @Test fun rejectsNonHeaders() {
        assertNull(HttpMarker.header("http://host/path"))
        assertNull(HttpMarker.header("""{"a": 1}"""))
        assertNull(HttpMarker.header("""  "a": 1"""))
        assertNull(HttpMarker.header("--> POST https://h/sale"))
    }

    @Test fun previewPutsHeadersFirst() {
        val item = CapturedJson(1, "SN1", "10:00:00", "app", "OkHttp", "", listOf("Content-Type" to "application/json"), """{"a":1}""")
        assertEquals("Headers\n  Content-Type: application/json\n\nBody\n{\n  \"a\": 1\n}", item.previewText())
        assertEquals("{\n  \"a\": 1\n}", item.copy(headers = emptyList()).previewText())
    }
}
