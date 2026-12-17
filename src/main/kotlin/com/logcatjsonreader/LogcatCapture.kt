package com.logcatjsonreader

import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

data class AdbDevice(val serial: String, val label: String) {
    override fun toString() = label
}

data class CapturedJson(
    val index: Int, val serial: String, val time: String, val app: String, val tag: String, val endpoint: String,
    val headers: List<Pair<String, String>>, val json: String,
) {
    override fun toString() = listOfNotNull(
        time.ifEmpty { null }, "[$app]", tag.ifEmpty { null }, endpoint.ifEmpty { null },
        json.take(60).replace('\n', ' '),
    ).joinToString("  ")

    /** Beautified JSON, preceded by the HTTP headers of its request/response when known. */
    fun previewText(): String {
        val body = JsonExtractor.beautify(json)
        if (headers.isEmpty()) return body
        return "Headers\n" + headers.joinToString("\n") { "  ${it.first}: ${it.second}" } + "\n\nBody\n" + body
    }
}

/** Streams `adb logcat` of one device and reports every JSON value found. Local only; nothing is stored on disk. */
class LogcatCapture(val serial: String, private val onJson: (CapturedJson) -> Unit, private val onError: (String) -> Unit) {
    private var process: Process? = null
    private val running = AtomicBoolean(false)

    private var assembler = JsonAssembler()
    private val contexts = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val headers = java.util.concurrent.ConcurrentHashMap<String, MutableList<Pair<String, String>>>()
    /** Per thread: whether the current request/response has already produced an entry. */
    private val bodySeen = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    private val pidNames = java.util.concurrent.ConcurrentHashMap<Int, String>()
    private var lastPsRefresh = 0L

    private fun resolveApp(adb: String, pid: Int): String {
        pidNames[pid]?.let { return it }
        val now = System.currentTimeMillis()
        if (now - lastPsRefresh > 1500) {
            lastPsRefresh = now
            try {
                val p = ProcessBuilder(buildList {
                    add(adb)
                    add("-s"); add(serial)
                    addAll(listOf("shell", "ps", "-A", "-o", "PID,NAME"))
                }).redirectErrorStream(true).start()
                pidNames.putAll(LogLineParser.parsePs(p.inputStream.bufferedReader().readLines()).mapValues { AppNames.normalize(it.value) })
                p.waitFor()
            } catch (_: Exception) {
            }
        }
        return pidNames[pid] ?: AppNames.UNKNOWN
    }

    fun start() {
        if (!running.compareAndSet(false, true)) return
        assembler = JsonAssembler()
        contexts.clear()
        headers.clear()
        bodySeen.clear()
        val adb = findAdb() ?: run {
            running.set(false)
            onError("adb not found. Set ANDROID_HOME or add adb to PATH.")
            return
        }
        Thread({
            try {
                process = ProcessBuilder(buildList {
                    add(adb)
                    add("-s"); add(serial)
                    addAll(listOf("logcat", "-v", "threadtime"))
                }).redirectErrorStream(true).start()
                process!!.inputStream.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        if (!running.get()) break
                        handle(adb, line)
                    }
                }
            } catch (e: Exception) {
                if (running.get()) onError("logcat stopped: ${e.message}")
            } finally {
                running.set(false)
            }
        }, "logcat-json-reader").apply { isDaemon = true }.start()
    }

    fun stop() {
        running.set(false)
        pidNames.clear()
        process?.destroy()
        process = null
    }

    fun isRunning() = running.get()

    internal fun handle(adb: String, line: String) {
        val parsed = LogLineParser.parse(line) ?: return
        val thread = "${parsed.pid}/${parsed.tid}"
        val label = HttpMarker.label(parsed.message)
        if (label != null) {
            contexts[thread] = label
            headers[thread] = mutableListOf()
            bodySeen[thread] = false
        }
        val key = "$thread/${parsed.tag}"
        val buffering = assembler.isBuffering(key)
        val found = assembler.feed(key, parsed.message)
        if (label == null && !buffering && found.isEmpty() && contexts.containsKey(thread)) {
            HttpMarker.header(parsed.message)?.let { headers[thread]?.add(it) }
        }
        val endpoint = contexts[thread] ?: ""
        val hdrs = headers[thread]?.toList().orEmpty()
        val real = found.filterNot(JsonExtractor::isNoise)
        val atEnd = HttpMarker.isEnd(parsed.message)
        // A request/response that ends without any body (e.g. GET) is still shown, as an empty object with its headers.
        val bodies = when {
            real.isNotEmpty() -> real
            (atEnd || HttpMarker.isRequestEnd(parsed.message)) && contexts.containsKey(thread) && bodySeen[thread] == false -> listOf("{}")
            else -> emptyList()
        }
        if (bodies.isNotEmpty()) bodySeen[thread] = true
        if (atEnd) {
            contexts.remove(thread)
            headers.remove(thread)
            bodySeen.remove(thread)
        }
        if (bodies.isEmpty()) return
        val app = resolveApp(adb, parsed.pid)
        for (json in bodies) {
            onJson(CapturedJson(0, serial, parsed.time, app, parsed.tag, endpoint, hdrs, json))
        }
    }

    companion object {
        /** Connected, authorized devices from `adb devices -l`. Blocking: call off the EDT. */
        fun listDevices(): List<AdbDevice> {
            val adb = findAdb() ?: return emptyList()
            return try {
                val p = ProcessBuilder(adb, "devices", "-l").redirectErrorStream(true).start()
                val out = p.inputStream.bufferedReader().readLines()
                p.waitFor()
                out.drop(1).mapNotNull { line ->
                    val parts = line.trim().split(Regex("\\s+"))
                    if (parts.size < 2 || parts[1] != "device") return@mapNotNull null
                    val model = parts.firstOrNull { it.startsWith("model:") }?.removePrefix("model:")
                    AdbDevice(parts[0], if (model != null) "$model (${parts[0]})" else parts[0])
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun findAdb(): String? {
            val sdk = listOf(System.getenv("ANDROID_HOME"), System.getenv("ANDROID_SDK_ROOT"),
                System.getProperty("user.home") + "/Library/Android/sdk",
                System.getProperty("user.home") + "/Android/Sdk",
                System.getenv("LOCALAPPDATA")?.let { "$it/Android/Sdk" })
            for (s in sdk.filterNotNull()) {
                File(s, "platform-tools/adb").takeIf { it.canExecute() }?.let { return it.path }
                File(s, "platform-tools/adb.exe").takeIf { it.canExecute() }?.let { return it.path }
            }
            return System.getenv("PATH")?.split(File.pathSeparator)
                ?.map { File(it, "adb") }?.firstOrNull { it.canExecute() }?.path
        }
    }
}
