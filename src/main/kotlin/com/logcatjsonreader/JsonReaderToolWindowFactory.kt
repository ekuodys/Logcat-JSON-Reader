package com.logcatjsonreader

import com.intellij.icons.AllIcons
import com.intellij.diff.DiffContentFactory
import com.intellij.diff.DiffManager
import com.intellij.diff.requests.SimpleDiffRequest
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.fileTypes.FileTypeManager
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.JBSplitter
import com.intellij.ui.SearchTextField
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.content.ContentFactory
import java.awt.BorderLayout
import java.awt.Font
import java.awt.datatransfer.StringSelection
import com.intellij.openapi.components.service
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.util.Disposer
import java.awt.Component
import javax.swing.DefaultComboBoxModel
import javax.swing.DefaultListCellRenderer
import javax.swing.JList
import javax.swing.DefaultListModel
import javax.swing.JPanel
import javax.swing.JTextArea
import javax.swing.ListSelectionModel
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

class JsonReaderToolWindowFactory : ToolWindowFactory, DumbAware {
    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val panel = JsonReaderPanel(project)
        val content = ContentFactory.getInstance().createContent(panel, "", false)
        toolWindow.contentManager.addContent(content)
        content.setDisposer { panel.dispose() }
    }
}

class JsonReaderPanel(private val project: Project) : JPanel(BorderLayout()) {
    private val hub = service<LogcatHub>()
    private val disposable = Disposer.newDisposable("LogcatJsonReaderPanel")
    private val model = DefaultListModel<CapturedJson>()
    private val list = JBList(model).apply { selectionMode = ListSelectionModel.MULTIPLE_INTERVAL_SELECTION }
    private val preview = JTextArea().apply { isEditable = false; font = Font(Font.MONOSPACED, Font.PLAIN, 12) }
    private val filter = SearchTextField()
    private val allDevices = AdbDevice("", "All devices")
    private val deviceModel = DefaultComboBoxModel<AdbDevice>()
    private val deviceBox = ComboBox(deviceModel)
    private val allApps = "All applications"
    private val appModel = DefaultComboBoxModel<String>().apply { addElement(allApps) }
    private val appBox = ComboBox(appModel)
    private var updating = false

    /** Serial of the device being viewed; empty means all devices. */
    private fun selectedSerial() = (deviceBox.selectedItem as? AdbDevice)?.serial ?: ""

    init {
        val splitter = JBSplitter(false, 0.4f).apply {
            firstComponent = JBScrollPane(list)
            secondComponent = JBScrollPane(preview)
        }
        val top = JPanel(BorderLayout())
        val searchRow = JPanel(BorderLayout()).apply {
            add(JPanel(java.awt.GridLayout(1, 2, 4, 0)).apply { add(deviceBox); add(appBox) }, BorderLayout.WEST)
            add(filter, BorderLayout.CENTER)
        }
        top.add(searchRow, BorderLayout.CENTER)
        add(top, BorderLayout.NORTH)
        add(splitter, BorderLayout.CENTER)

        list.cellRenderer = object : DefaultListCellRenderer() {
            override fun getListCellRendererComponent(l: JList<*>?, value: Any?, index: Int, sel: Boolean, focus: Boolean): Component {
                val c = super.getListCellRendererComponent(l, value, index, sel, focus)
                if (value is CapturedJson && selectedSerial().isEmpty()) text = "[${value.serial}]  $value"
                return c
            }
        }
        deviceBox.addActionListener { if (!updating) { rebuildApps(); refilter() } }
        appBox.addActionListener { if (!updating) refilter() }
        list.addListSelectionListener {
            val sel = list.selectedValuesList
            if (sel.size == 1) {
                preview.text = sel[0].previewText()
                preview.caretPosition = 0
            }
        }
        filter.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent) = refilter()
            override fun removeUpdate(e: DocumentEvent) = refilter()
            override fun changedUpdate(e: DocumentEvent) = refilter()
        })

        val group = DefaultActionGroup().apply {
            add(action("Refresh devices", AllIcons.Actions.Refresh) { hub.refresh() })
            add(action("Resume capture", AllIcons.Actions.Execute) { hub.resume() })
            add(action("Pause capture (all devices)", AllIcons.Actions.Suspend) { hub.pause() })
            add(action("Clear (selected device, or all)", AllIcons.Actions.GC) {
                hub.clear(selectedSerial().ifEmpty { null }); preview.text = ""
            })
            add(action("Copy JSON", AllIcons.Actions.Copy) {
                list.selectedValuesList.singleOrNull()?.let { CopyPasteManagerCopy(JsonExtractor.beautify(it.json)) }
            })
            add(action("Compare selected (2)", AllIcons.Actions.Diff) { compareSelected() })
        }
        val toolbar = ActionManager.getInstance().createActionToolbar("LogcatJsonReader", group, true)
        toolbar.targetComponent = this
        top.add(toolbar.component, BorderLayout.WEST)

        hub.addListener(object : LogcatHub.Listener {
            override fun itemAdded(item: CapturedJson) {
                if (deviceMatches(item) && AppNames.isApplication(item.app) && appModel.getIndexOf(item.app) < 0) appModel.addElement(item.app)
                if (matches(item)) model.addElement(item)
            }
            override fun itemsRemoved() { rebuildApps(); refilter() }
            override fun devicesChanged(focus: String?) = refreshDeviceBox(focus)
            override fun error(message: String) { Messages.showErrorDialog(project, message, "Logcat JSON Reader") }
        }, disposable)
        refreshDeviceBox(hub.connectedSerials().singleOrNull(), initial = true)
        hub.takePendingError()?.let { msg ->
            ApplicationManager.getApplication().invokeLater { Messages.showErrorDialog(project, msg, "Logcat JSON Reader") }
        }
    }

    /** Rebuilds the device dropdown (All devices + every device seen), keeping the selection unless [focus] is given. */
    private fun refreshDeviceBox(focus: String?, initial: Boolean = false) {
        val target = focus ?: if (initial) "" else selectedSerial()
        updating = true
        deviceModel.removeAllElements()
        deviceModel.addElement(allDevices)
        hub.knownDevices().forEach(deviceModel::addElement)
        deviceModel.selectedItem = (0 until deviceModel.size).map(deviceModel::getElementAt).firstOrNull { it.serial == target } ?: allDevices
        updating = false
        rebuildApps()
        refilter()
    }

    private fun rebuildApps() {
        val previous = appBox.selectedItem as? String
        updating = true
        appModel.removeAllElements()
        appModel.addElement(allApps)
        hub.items.filter(::deviceMatches).map { it.app }.filter(AppNames::isApplication).distinct().sorted().forEach(appModel::addElement)
        appModel.selectedItem = previous?.takeIf { appModel.getIndexOf(it) >= 0 } ?: allApps
        updating = false
    }

    private fun deviceMatches(item: CapturedJson): Boolean {
        val serial = selectedSerial()
        return serial.isEmpty() || item.serial == serial
    }

    private fun matches(item: CapturedJson): Boolean {
        if (!deviceMatches(item)) return false
        val app = appBox.selectedItem as? String ?: allApps
        if (app != allApps && item.app != app) return false
        val q = filter.text.trim()
        return q.isEmpty() || item.app.contains(q, true) || item.endpoint.contains(q, true) || item.tag.contains(q, true) ||
            item.time.contains(q) || item.json.contains(q, true) ||
            item.headers.any { it.first.contains(q, true) || it.second.contains(q, true) }
    }

    private fun refilter() {
        model.clear()
        hub.items.filter(::matches).forEach(model::addElement)
    }

    private fun compareSelected() {
        val sel = list.selectedValuesList
        if (sel.size != 2) {
            Messages.showInfoMessage(project, "Select exactly two captured JSONs (Cmd/Ctrl+click).", "Logcat JSON Reader")
            return
        }
        val type = FileTypeManager.getInstance().getFileTypeByExtension("json")
        val factory = DiffContentFactory.getInstance()
        val request = SimpleDiffRequest(
            "JSON comparison: #${sel[0].index} vs #${sel[1].index}",
            factory.create(project, JsonExtractor.canonical(sel[0].json), type),
            factory.create(project, JsonExtractor.canonical(sel[1].json), type),
            "#${sel[0].index}", "#${sel[1].index}",
        )
        DiffManager.getInstance().showDiff(project, request)
    }

    fun dispose() = Disposer.dispose(disposable)

    private fun action(text: String, icon: javax.swing.Icon, run: () -> Unit) = object : AnAction(text, text, icon), DumbAware {
        override fun actionPerformed(e: AnActionEvent) = run()
        override fun getActionUpdateThread() = ActionUpdateThread.BGT
    }

    @Suppress("FunctionName")
    private fun CopyPasteManagerCopy(text: String) =
        com.intellij.openapi.ide.CopyPasteManager.getInstance().setContents(StringSelection(text))
}
