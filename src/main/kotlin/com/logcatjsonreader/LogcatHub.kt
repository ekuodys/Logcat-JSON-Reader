package com.logcatjsonreader

import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.Service
import com.intellij.openapi.util.Disposer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Owns the captured logs for the whole IDE session: polls `adb devices`, runs one logcat per connected device and
 * keeps every captured JSON tagged with its device serial. Panels are only views onto this store, so logs of
 * previously connected devices stay available and capture runs even when the tool window was never opened.
 * State (items, devices) is confined to the EDT.
 */
@Service(Service.Level.APP)
class LogcatHub : Disposable {
    interface Listener {
        fun itemAdded(item: CapturedJson) {}
        fun itemsRemoved() {}
        /** [focus]: serial the view should switch to (a newly connected device), or null to keep the selection. */
        fun devicesChanged(focus: String?) {}
        fun error(message: String) {}
    }

    val items = ArrayList<CapturedJson>()
    private val labels = LinkedHashMap<String, String>()
    private val connected = LinkedHashSet<String>()
    private var counter = 0
    private var firstPollDone = false
    private var errorReported = false
    private var pendingError: String? = null
    private val listeners = CopyOnWriteArrayList<Listener>()

    private val captures = ConcurrentHashMap<String, LogcatCapture>()
    @Volatile private var paused = false
    private val scheduler = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "logcat-json-reader-devices").apply { isDaemon = true }
    }

    init {
        scheduler.scheduleWithFixedDelay({ poll() }, 0, POLL_SECONDS, TimeUnit.SECONDS)
    }

    fun addListener(listener: Listener, parent: Disposable) {
        listeners += listener
        Disposer.register(parent) { listeners.remove(listener) }
    }

    /** Every device seen this session, connected or not. */
    fun knownDevices(): List<AdbDevice> =
        labels.map { (serial, label) -> AdbDevice(serial, if (serial in connected) label else "$label - disconnected") }

    fun connectedSerials(): List<String> = connected.toList()

    fun takePendingError(): String? = pendingError.also { pendingError = null }

    fun refresh() = scheduler.execute { poll() }

    fun pause() {
        paused = true
        captures.values.forEach { it.stop() }
    }

    fun resume() {
        paused = false
        refresh()
    }

    fun isPaused() = paused

    /** Removes the captured items of [serial], or of all devices when null. */
    fun clear(serial: String?) {
        items.removeAll { serial == null || it.serial == serial }
        listeners.forEach { it.itemsRemoved() }
    }

    private fun poll() {
        try {
            if (LogcatCapture.findAdb() == null) {
                reportError("adb not found. Set ANDROID_HOME or add adb to PATH.")
                return
            }
            val devices = LogcatCapture.listDevices()
            val serials = devices.map { it.serial }.toSet()
            captures.forEach { (serial, c) -> if (serial !in serials && c.isRunning()) c.stop() }
            if (!paused) {
                for (d in devices) {
                    val c = captures.computeIfAbsent(d.serial) { LogcatCapture(it, ::post, ::reportError) }
                    if (!c.isRunning()) c.start()
                }
            }
            ApplicationManager.getApplication().invokeLater { applyDevices(devices) }
        } catch (_: Throwable) {
            // keep the scheduler alive
        }
    }

    private fun applyDevices(devices: List<AdbDevice>) {
        val serials = devices.map { it.serial }
        val newly = serials.filter { it !in connected }
        val changed = !firstPollDone || newly.isNotEmpty() || connected.any { it !in serials }
        val focus = if (!firstPollDone) serials.singleOrNull() else newly.lastOrNull()
        firstPollDone = true
        devices.forEach { labels[it.serial] = it.label }
        connected.clear()
        connected.addAll(serials)
        if (changed) listeners.forEach { it.devicesChanged(focus) }
    }

    private fun post(item: CapturedJson) {
        ApplicationManager.getApplication().invokeLater { add(item) }
    }

    private fun add(item: CapturedJson) {
        val stored = item.copy(index = ++counter)
        items += stored
        listeners.forEach { it.itemAdded(stored) }
        if (items.size > MAX_ITEMS) {
            items.subList(0, TRIM).clear()
            listeners.forEach { it.itemsRemoved() }
        }
    }

    private fun reportError(message: String) {
        ApplicationManager.getApplication().invokeLater {
            if (errorReported) return@invokeLater
            errorReported = true
            if (listeners.isEmpty()) pendingError = message else listeners.forEach { it.error(message) }
        }
    }

    override fun dispose() {
        scheduler.shutdownNow()
        captures.values.forEach { it.stop() }
    }

    companion object {
        const val POLL_SECONDS = 3L
        /** Oldest items are dropped beyond this, since capture now runs unattended. */
        const val MAX_ITEMS = 20_000
        private const val TRIM = 2_000
    }
}
