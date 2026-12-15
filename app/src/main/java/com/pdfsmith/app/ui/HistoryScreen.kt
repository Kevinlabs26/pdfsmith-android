package com.pdfsmith.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pdfsmith.app.PdfSmithApp
import com.pdfsmith.app.R
import com.pdfsmith.app.data.TaskEntity
import com.pdfsmith.app.data.TaskStatus
import com.pdfsmith.app.engine.OutputStore
import com.pdfsmith.app.engine.UriFiles
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen() {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as PdfSmithApp
    val scope = rememberCoroutineScope()
    val tasks by remember { app.db.tasks().observeAll() }
        .collectAsState(initial = emptyList<TaskEntity>())

    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.nav_history)) }) }) { pad ->
        if (tasks.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(pad).padding(24.dp)) {
                Text(stringResource(R.string.history_empty), style = MaterialTheme.typography.bodyMedium)
                Text(
                    stringResource(R.string.history_empty_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(pad),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(tasks, key = { it.id }) { t ->
                    Card(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = when {
                                t.interrupted || t.status == TaskStatus.FAILED ->
                                    MaterialTheme.colorScheme.errorContainer
                                t.metTarget == false ->
                                    MaterialTheme.colorScheme.surfaceVariant
                                else -> MaterialTheme.colorScheme.surface
                            }
                        )
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                t.displayName.ifBlank { t.type },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )

                            when {
                                t.interrupted || t.status == TaskStatus.INTERRUPTED -> {
                                    Text(
                                        stringResource(R.string.history_interrupted),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    Text(
                                        stringResource(R.string.history_interrupted_body),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                t.status == TaskStatus.FAILED -> {
                                    Text(
                                        t.note.ifBlank { stringResource(R.string.error_body) },
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                else -> {
                                    // 压缩率 + 是否达标，都从落库字段读，不现算
                                    Text(
                                        "${UriFiles.humanBytes(t.inputBytes)} → " +
                                            UriFiles.humanBytes(t.outputBytes) +
                                            " (−${t.savedPercent}%) · ${t.pageCount}p",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    t.requestedTargetBytes?.let { limit ->
                                        Text(
                                            if (t.metTarget == true)
                                                "Met ${UriFiles.humanBytes(limit)} limit"
                                            else
                                                "Over ${UriFiles.humanBytes(limit)} limit",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (t.metTarget == true)
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            else
                                                MaterialTheme.colorScheme.error
                                        )
                                    }
                                    t.note.takeIf { it.isNotBlank() }?.let {
                                        Text(
                                            it,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            if (t.outputUri.isNotBlank()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(onClick = {
                                        runCatching {
                                            ctx.startActivity(
                                                OutputStore.shareIntent(
                                                    android.net.Uri.parse(t.outputUri), t.displayName
                                                )
                                            )
                                        }
                                    }) { Text(stringResource(R.string.action_share),
                                        style = MaterialTheme.typography.labelSmall) }

                                    TextButton(onClick = {
                                        runCatching {
                                            ctx.startActivity(
                                                OutputStore.openIntent(android.net.Uri.parse(t.outputUri))
                                            )
                                        }
                                    }) { Text(stringResource(R.string.action_open),
                                        style = MaterialTheme.typography.labelSmall) }
                                }
                            }

                            TextButton(onClick = {
                                scope.launch { app.db.tasks().delete(t.id) }
                            }) { Text(stringResource(R.string.action_remove),
                                style = MaterialTheme.typography.labelSmall) }
                        }
                    }
                }
            }
        }
    }
}
