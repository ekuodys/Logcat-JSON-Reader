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
import com.intellij.openapi.ui.ComboBox
import javax.swing.DefaultComboBoxModel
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
    private val all = mutableListOf<CapturedJson>()
    private val model = DefaultListModel<CapturedJson>()
    private val list = JBList(model).apply { selectionMode = ListSelectionModel.MULTIPLE_INTERVAL_SELECTION }
    private val preview = JTextArea().apply { isEditable = false; font = Font(Font.MONOSPACED, Font.PLAIN, 12) }
    private val filter = SearchTextField()
    private val deviceModel = DefaultComboBoxModel<AdbDevice>()
    private val deviceBox = ComboBox(deviceModel)
    private val allApps = "All applications"
    private val appModel = DefaultComboBoxModel<String>().apply { addElement(allApps) }
    private val appBox = ComboBox(appModel)
    private val capture = LogcatCapture(
        onJson = { item -> ApplicationManager.getApplication().invokeLater { add(item) } },
        onError = { msg -> ApplicationManager.getApplication().invokeLater { Messages.showErrorDialog(project, msg, "Logcat JSON Reader") } },
    )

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
        deviceBox.addActionListener {
            val selected = deviceBox.selectedItem as? AdbDevice
            if (selected?.serial != capture.serial) {
                val wasRunning = capture.isRunning()
                capture.stop()
                capture.serial = selected?.serial
                if (wasRunning) capture.start()
            }
        }
        appBox.addActionListener { refilter() }
        refreshDevices()
        add(splitter, BorderLayout.CENTER)

        list.addListSelectionListener {
            val sel = list.selectedValuesList
            if (sel.size == 1) preview.text = JsonExtractor.beautify(sel[0].json)
        }
        filter.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent) = refilter()
            override fun removeUpdate(e: DocumentEvent) = refilter()
            override fun changedUpdate(e: DocumentEvent) = refilter()
        })

        val group = DefaultActionGroup().apply {
            add(action("Refresh devices", AllIcons.Actions.Refresh) { refreshDevices() })
            add(action("Start capture", AllIcons.Actions.Execute) { if (!capture.isRunning()) capture.start() })
            add(action("Stop capture", AllIcons.Actions.Suspend) { capture.stop() })
            add(action("Clear", AllIcons.Actions.GC) {
                all.clear(); model.clear(); preview.text = ""
                appModel.removeAllElements(); appModel.addElement(allApps)
            })
            add(action("Copy JSON", AllIcons.Actions.Copy) { CopyPasteManagerCopy(preview.text) })
            add(action("Compare selected (2)", AllIcons.Actions.Diff) { compareSelected() })
        }
        val toolbar = ActionManager.getInstance().createActionToolbar("LogcatJsonReader", group, true)
        toolbar.targetComponent = this
        top.add(toolbar.component, BorderLayout.WEST)
    }

    private fun refreshDevices() {
        ApplicationManager.getApplication().executeOnPooledThread {
            val devices = LogcatCapture.listDevices()
            ApplicationManager.getApplication().invokeLater {
                val previous = (deviceBox.selectedItem as? AdbDevice)?.serial
                deviceModel.removeAllElements()
                devices.forEach(deviceModel::addElement)
                deviceModel.selectedItem = devices.firstOrNull { it.serial == previous } ?: devices.firstOrNull()
            }
        }
    }

    private fun add(item: CapturedJson) {
        all += item
        if (AppNames.isApplication(item.app) && appModel.getIndexOf(item.app) < 0) appModel.addElement(item.app)
        if (matches(item)) model.addElement(item)
    }

    private fun matches(item: CapturedJson): Boolean {
        val app = appBox.selectedItem as? String ?: allApps
        if (app != allApps && item.app != app) return false
        val q = filter.text.trim()
        return q.isEmpty() || item.app.contains(q, true) || item.endpoint.contains(q, true) || item.tag.contains(q, true) || item.time.contains(q) || item.json.contains(q, true)
    }

    private fun refilter() {
        model.clear()
        all.filter(::matches).forEach(model::addElement)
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

    fun dispose() = capture.stop()

    private fun action(text: String, icon: javax.swing.Icon, run: () -> Unit) = object : AnAction(text, text, icon), DumbAware {
        override fun actionPerformed(e: AnActionEvent) = run()
        override fun getActionUpdateThread() = ActionUpdateThread.BGT
    }

    @Suppress("FunctionName")
    private fun CopyPasteManagerCopy(text: String) =
        com.intellij.openapi.ide.CopyPasteManager.getInstance().setContents(StringSelection(text))
}
