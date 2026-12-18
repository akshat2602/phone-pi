/*
 * Adapted from OpenCode Mobile's Android DraftProjects.kt.
 * Copyright (c) 2026 Anomaly. MIT; see ../../LICENSE.OpenCode and origins.md.
 */
package dev.remotepi.ocpreview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private data class Project(val name: String, val directory: String)
private val projects = listOf(
    Project("Notebook", "/work/Notebook"),
    Project("Fieldnotes", "/work/Fieldnotes"),
    Project("Workshop", "/work/Workshop"),
)

@Composable
internal fun OcProjectPicker(modifier: Modifier, height: Dp, onClose: () -> Unit) {
    var project by remember { mutableStateOf(projects.first()) }
    var filter by remember { mutableStateOf("") }
    Surface(
        modifier.fillMaxWidth().height(height).panelSurface().semantics { isTraversalGroup = true },
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp),
    ) {
        Column {
            Box(Modifier.fillMaxWidth().height(24.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(40.dp, 4.dp).background(MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp)))
            }
            ProjectList(projects, project, filter, { filter = it }, { project = it }, onClose)
        }
    }
}

@Composable
private fun ProjectList(
    projects: List<Project>,
    draftProject: Project,
    projectFilter: String,
    onProjectFilterChange: (String) -> Unit,
    onProjectPicked: (Project) -> Unit,
    onClose: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val needle = projectFilter.trim()
    val visibleProjects = projects.filter { it.name.contains(needle, ignoreCase = true) || it.directory.contains(needle, ignoreCase = true) }
    Column(Modifier.fillMaxWidth()) {
        SheetTitleBar("Project", onClose)
        PanelSearch("Search", projectFilter, onProjectFilterChange, Modifier.padding(horizontal = 16.dp))
        Box(Modifier.fillMaxWidth().weight(1f, fill = false)) {
            LazyColumn(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                item(key = "enter-pc-path") {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                            .background(colors.surfaceVariant, RoundedCornerShape(4.dp))
                            .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 10.dp)
                            .semantics(mergeDescendants = true) { role = Role.Button; disabled() },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Enter full PC path", style = OpenCodeTextStyles.body, modifier = Modifier.weight(1f))
                        Box(Modifier.width(20.dp), contentAlignment = Alignment.Center) { OcIcon("edit", size = 20.dp) }
                    }
                    Spacer(Modifier.size(12.dp))
                }
                items(visibleProjects, key = { it.directory }) { project ->
                    val chosen = project == draftProject
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                            .background(if (chosen) colors.secondaryContainer else colors.surface, RoundedCornerShape(4.dp))
                            .selectable(selected = chosen, role = Role.RadioButton) { onProjectPicked(project) }
                            .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(project.name, style = OpenCodeTextStyles.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(project.directory, style = OpenCodeTextStyles.footnote,
                                color = if (chosen) colors.onSurface else colors.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                        }
                        Box(Modifier.width(20.dp), contentAlignment = Alignment.Center) {
                            if (chosen) OcIcon("check", size = 18.dp)
                        }
                    }
                }
                if (needle.isNotEmpty() && visibleProjects.isEmpty()) {
                    item {
                        Text("No results for “$needle”", Modifier.padding(20.dp), style = OpenCodeTextStyles.title3, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetTitleBar(title: String, onClose: () -> Unit) {
    Box(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp)) {
        Box(Modifier.align(Alignment.Center).padding(horizontal = 72.dp)) {
            Row(
                Modifier.heightIn(min = 48.dp).padding(horizontal = 8.dp).semantics { heading() },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(title, style = OpenCodeTextStyles.headline, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        TextButton(onClick = onClose, modifier = Modifier.align(Alignment.CenterEnd).heightIn(min = 48.dp)) {
            Text("Close", style = MaterialTheme.typography.labelLarge)
        }
    }
}
