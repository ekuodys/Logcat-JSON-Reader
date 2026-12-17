package com.logcatjsonreader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureHeadersTest {
    private fun line(msg: String) = "12-11 17:08:01.123  100  200 D OkHttp: $msg"

    private fun run(vararg messages: String): List<CapturedJson> {
        val out = mutableListOf<CapturedJson>()
        val c = LogcatCapture("SN1", { out += it }, {})
        messages.forEach { c.handle("/nonexistent-adb", line(it)) }
        return out
    }

    @Test fun attachesRequestAndResponseHeaders() {
        val r = run(
            "--> POST https://h/sale", "Content-Type: application/json", "Content-Length: 9", "", """{"a":1}""", "--> END POST",
            "<-- 200 https://h/sale (12ms)", "Server: nginx", "", """{"ok":true}""", "<-- END HTTP",
        )
        assertEquals(2, r.size)
        assertEquals("SN1", r[0].serial)
        assertEquals(listOf("Content-Type" to "application/json", "Content-Length" to "9"), r[0].headers)
        assertEquals(listOf("Server" to "nginx"), r[1].headers)
    }

    @Test fun multiLineBodyLinesAreNotHeaders() {
        val r = run("--> POST https://h/x", "Content-Type: application/json", "{", """  "a": 1""", "}")
        assertEquals(1, r.size)
        assertEquals(listOf("Content-Type" to "application/json"), r[0].headers)
    }

    @Test fun noiseIsDropped() {
        assertTrue(run("[ 12345 ]", "[]", "{}").isEmpty())
    }

    @Test fun bodylessRequestShowsEmptyObjectWithHeaders() {
        val r = run(
            "--> GET https://h/api/v3/solo/terminal/settings", "x-access-key: abc", "x-currency: EUR", "--> END GET",
        )
        assertEquals(1, r.size)
        assertEquals("{}", r[0].json)
        assertEquals("→ GET /api/v3/solo/terminal/settings", r[0].endpoint)
        assertEquals(listOf("x-access-key" to "abc", "x-currency" to "EUR"), r[0].headers)
    }

    @Test fun bodylessResponseAfterGetIsAlsoShown() {
        val r = run(
            "--> GET https://h/x", "x-a: 1", "--> END GET",
            "<-- 204 https://h/x (5ms)", "Server: nginx", "<-- END HTTP",
        )
        assertEquals(2, r.size)
        assertEquals(listOf("Server" to "nginx"), r[1].headers)
        assertEquals("← 204 /x", r[1].endpoint)
    }

    @Test fun requestWithBodyDoesNotGetExtraEmptyEntry() {
        val r = run("--> POST https://h/x", "A: b", """{"a":1}""", "--> END POST", "<-- 200 https://h/x (1ms)", """{"ok":1}""", "<-- END HTTP")
        assertEquals(listOf("""{"a":1}""", """{"ok":1}"""), r.map { it.json })
    }
}
