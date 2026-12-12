package com.logcatjsonreader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LogLineParserTest {
    @Test fun parsesThreadtimeLine() {
        val l = LogLineParser.parse("""12-11 17:08:01.123  1234  1250 D PaymentApi: Request {"id":1}""")!!
        assertEquals(LogLine("17:08:01", 1234, 1250, "PaymentApi", """Request {"id":1}"""), l)
    }

    @Test fun rejectsNonLogLines() {
        assertNull(LogLineParser.parse("--------- beginning of main"))
    }

    @Test fun parsesPsOutput() {
        val m = LogLineParser.parsePs(listOf("  PID NAME", "    1 init", " 4321 com.example.app"))
        assertEquals(mapOf(1 to "init", 4321 to "com.example.app"), m)
    }

    @Test fun onlyPackageNamesCountAsApplications() {
        assertEquals(true, AppNames.isApplication("com.example.app"))
        assertEquals(false, AppNames.isApplication("init"))
        assertEquals(false, AppNames.isApplication("surfaceflinger"))
        assertEquals(false, AppNames.isApplication(AppNames.UNKNOWN))
        assertEquals("com.example.app", AppNames.normalize("com.example.app:remote"))
    }

    @Test fun labelsOkHttpMarkers() {
        assertEquals("→ POST /sale", HttpMarker.label("--> POST https://api.example.com/sale http/1.1"))
        assertEquals("← 200 /transactions", HttpMarker.label("<-- 200 https://api.example.com/transactions (120ms)"))
        assertEquals("← 200 /transactions", HttpMarker.label("<-- 200 OK https://api.example.com/transactions (120ms, 5-byte body)"))
        assertNull(HttpMarker.label("--> END POST"))
        assertNull(HttpMarker.label("<-- END HTTP (12-byte body)"))
    }
}
