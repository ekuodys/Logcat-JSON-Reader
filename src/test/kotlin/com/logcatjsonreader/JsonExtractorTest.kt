package com.logcatjsonreader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonExtractorTest {
    @Test fun extractsObjectFromLogLine() {
        val r = JsonExtractor.extract("""Request body: {"id":"TX-1","amount":25.0} sent""")
        assertEquals(listOf("""{"id":"TX-1","amount":25.0}"""), r)
    }

    @Test fun ignoresBracesInsideStrings() {
        val r = JsonExtractor.extract("""x {"a":"}{"} y""")
        assertEquals(listOf("""{"a":"}{"}"""), r)
    }

    @Test fun ignoresInvalidJson() {
        assertTrue(JsonExtractor.extract("value [not json] and {broken").isEmpty())
    }

    @Test fun beautifies() {
        assertEquals("{\n  \"a\": 1\n}", JsonExtractor.beautify("""{"a":1}"""))
    }

    @Test fun canonicalSortsKeys() {
        assertEquals(JsonExtractor.canonical("""{"b":1,"a":2}"""), JsonExtractor.canonical("""{"a":2,"b":1}"""))
    }
}
