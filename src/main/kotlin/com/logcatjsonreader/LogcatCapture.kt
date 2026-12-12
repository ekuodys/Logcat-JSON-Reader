package com.logcatjsonreader

import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

data class AdbDevice(val serial: String, val label: String) {
    override fun toString() = label
}

data class CapturedJson(
    val index: Int, val time: String, val app: String, val tag: String, val endpoint: String, val json: String,
) {
    override fun toString() = listOfNotNull(
        time.ifEmpty { null }, "[$app]", tag.ifEmpty { null }, endpoint.ifEmpty { null },
        json.take(60).replace('\n', ' '),
    ).joinToString("  ")
}

/** Streams `adb logcat` and reports every JSON object found. Local only; nothing is stored on disk. */
class LogcatCapture(private val onJson: (CapturedJson) -> Unit, private val onError: (String) -> Unit) {
    private var process: Process? = null
    private val running = AtomicBoolean(false)
    private var counter = 0

    /** Serial of the device to read from; null lets adb pick (fails if several are connected). */
    @Volatile var serial: String? = null

    private var assembler = JsonAssembler()
    private val contexts = java.util.concurrent.ConcurrentHashMap<String, String>()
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
                    serial?.let { add("-s"); add(it) }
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
        val adb = findAdb() ?: run {
            running.set(false)
            onError("adb not found. Set ANDROID_HOME or add adb to PATH.")
            return
        }
        Thread({
            try {
                process = ProcessBuilder(buildList {
                    add(adb)
                    serial?.let { add("-s"); add(it) }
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

    private fun handle(adb: String, line: String) {
        val parsed = LogLineParser.parse(line) ?: return
        val thread = "${parsed.pid}/${parsed.tid}"
        HttpMarker.label(parsed.message)?.let { contexts[thread] = it }
        val found = assembler.feed("$thread/${parsed.tag}", parsed.message)
        if (HttpMarker.isEnd(parsed.message)) contexts.remove(thread)
        if (found.isEmpty()) return
        val app = resolveApp(adb, parsed.pid)
        val endpoint = contexts[thread] ?: ""
        for (json in found) {
            onJson(CapturedJson(++counter, parsed.time, app, parsed.tag, endpoint, json))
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
