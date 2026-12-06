package com.sudiplun.notes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sudiplun.notes.resources.Res
import com.sudiplun.notes.resources.allLabel
import com.sudiplun.notes.resources.clearSelectionTooltip
import com.sudiplun.notes.resources.logTypeDebug
import com.sudiplun.notes.resources.logTypeError
import com.sudiplun.notes.resources.logTypeInfo
import com.sudiplun.notes.resources.logTypeWarning
import com.sudiplun.notes.resources.logsMenuItemLabel
import com.sudiplun.notes.resources.noLogsAvailable
import com.sudiplun.notes.resources.searchLogsHint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

expect class AppLogFile(dir: String) {
    fun appendLine(line: String)
    fun readLines(): List<String>
    fun clear()
}

private enum class LogFilter(val tag: String?) {
    ALL(null),
    INFO("INFO"),
    DEBUG("DEBUG"),
    WARNING("WARNING"),
    ERROR("ERROR"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogsDialog(
    logFile: AppLogFile,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var lines by remember { mutableStateOf<List<String>>(emptyList()) }
    var search by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(LogFilter.ALL) }
    var filterMenuOpen by remember { mutableStateOf(false) }

    fun reload() {
        scope.launch {
            lines = withContext(Dispatchers.IO) { logFile.readLines().reversed() }
        }
    }

    LaunchedEffect(logFile) { reload() }

    val filtered = remember(lines, search, filter) {
        val query = search.trim()
        lines.filter { line ->
            val typeOk = filter.tag == null || line.contains("[${filter.tag}]")
            val textOk = query.isEmpty() || line.contains(query, ignoreCase = true)
            typeOk && textOk
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(Res.string.logsMenuItemLabel)) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                        }
                    },
                    actions = {
                        Box {
                            OutlinedButton(onClick = { filterMenuOpen = true }) {
                                Text(filterLabel(filter))
                                Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                            }
                            DropdownMenu(
                                expanded = filterMenuOpen,
                                onDismissRequest = { filterMenuOpen = false },
                            ) {
                                LogFilter.entries.forEach { entry ->
                                    DropdownMenuItem(
                                        text = { Text(filterLabel(entry)) },
                                        onClick = {
                                            filter = entry
                                            filterMenuOpen = false
                                        },
                                    )
                                }
                            }
                        }
                        IconButton(onClick = ::reload) {
                            Icon(Icons.Filled.Refresh, contentDescription = null)
                        }
                        IconButton(
                            onClick = {
                                scope.launch {
                                    withContext(Dispatchers.IO) { logFile.clear() }
                                    lines = emptyList()
                                }
                            },
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null)
                        }
                    },
                )
            },
        ) { padding ->
            Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text(stringResource(Res.string.searchLogsHint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (filtered.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(stringResource(Res.string.noLogsAvailable))
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(filtered) { line ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            ) {
                                Text(
                                    text = line,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun filterLabel(filter: LogFilter): String = stringResource(
    when (filter) {
        LogFilter.ALL -> Res.string.allLabel
        LogFilter.INFO -> Res.string.logTypeInfo
        LogFilter.DEBUG -> Res.string.logTypeDebug
        LogFilter.WARNING -> Res.string.logTypeWarning
        LogFilter.ERROR -> Res.string.logTypeError
    },
)
