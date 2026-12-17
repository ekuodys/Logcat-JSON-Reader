package com.logcatjsonreader

import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.ProjectActivity

/** Starts capturing for any connected device as soon as the IDE opens a project. */
class LogcatStartup : ProjectActivity {
    override suspend fun execute(project: Project) {
        service<LogcatHub>()
    }
}
