package com.logcatjsonreader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonAssemblerTest {
    @Test fun listOnOneLineIsOneEntry() {
        val r = JsonAssembler().feed("k", """<- [{"a":1},{"b":2},{"c":3}]""")
        assertEquals(listOf("""[{"a":1},{"b":2},{"c":3}]"""), r)
    }

    @Test fun prettyPrintedListAcrossLinesIsOneEntry() {
        val a = JsonAssembler()
        val lines = listOf("[", "  {", "    \"a\": 1", "  },", "  {", "    \"b\": 2", "  }", "]")
        val out = lines.flatMap { a.feed("k", it) }
        assertEquals(1, out.size)
        assertEquals(2, JsonExtractor.parse(out[0])!!.asJsonArray.size())
    }

    @Test fun splitsLongPayloadChunksWithoutBreakingStrings() {
        val a = JsonAssembler()
        val long = "x".repeat(4000)
        val first = """{"id":"$long"""
        val out = a.feed("k", first) + a.feed("k", """tail","n":1}""")
        assertEquals(1, out.size)
        assertEquals(long + "tail", JsonExtractor.parse(out[0])!!.asJsonObject.get("id").asString)
    }

    @Test fun separateKeysDoNotMix() {
        val a = JsonAssembler()
        assertTrue(a.feed("t1", "{").isEmpty())
        assertEquals(listOf("""{"x":1}"""), a.feed("t2", """{"x":1}"""))
    }

    @Test fun lenientTextIsNotJson() {
        assertTrue(JsonAssembler().feed("k", "level [INFO] done").isEmpty())
    }
}
