package com.pdfsmith.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pdfsmith.app.PdfSmithApp
import com.pdfsmith.app.R
import com.pdfsmith.app.ui.components.ToolTopBar
import com.pdfsmith.app.data.TaskEntity
import com.pdfsmith.app.data.TaskStatus
import com.pdfsmith.app.data.TaskType
import com.pdfsmith.app.engine.OutputStore
import com.pdfsmith.app.engine.PdfOps
import com.pdfsmith.app.engine.UriFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MergeScreen() {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as PdfSmithApp
    val scope = rememberCoroutineScope()

    var files by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var running by remember { mutableStateOf(false) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }
    var outName by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val shared = IncomingShare.take()
        if (shared.isNotEmpty()) files = files + shared
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { picked ->
        if (picked.isNotEmpty()) {
            files = files + picked
            savedUri = null
            error = null
        }
    }

    Scaffold(topBar = { ToolTopBar(stringResource(R.string.tool_merge)) }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { picker.launch(arrayOf("application/pdf")) },
                    enabled = !running
                ) { Text(stringResource(R.string.pick_pdfs)) }

                if (files.isNotEmpty()) {
                    TextButton(onClick = { files = emptyList() }, enabled = !running) {
                        Text(stringResource(R.string.action_cancel), style = MaterialTheme.typography.labelSmall)
                    }
                    Text(
                        stringResource(R.string.merge_selected, files.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(files) { index, uri ->
                    Card(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${index + 1}",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(end = 12.dp)
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    UriFiles.displayName(ctx, uri),
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1
                                )
                                Text(
                                    UriFiles.humanBytes(UriFiles.sizeOf(ctx, uri)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(
                                onClick = {
                                    if (index > 0) {
                                        val m = files.toMutableList()
                                        val t = m[index]; m[index] = m[index - 1]; m[index - 1] = t
                                        files = m
                                    }
                                },
                                enabled = !running && index > 0,
                                contentPadding = PaddingValues(horizontal = 4.dp)
                            ) { Text("↑", style = MaterialTheme.typography.labelSmall) }

                            TextButton(
                                onClick = {
                                    if (index < files.lastIndex) {
                                        val m = files.toMutableList()
                                        val t = m[index]; m[index] = m[index + 1]; m[index + 1] = t
                                        files = m
                                    }
                                },
                                enabled = !running && index < files.lastIndex,
                                contentPadding = PaddingValues(horizontal = 4.dp)
                            ) { Text("↓", style = MaterialTheme.typography.labelSmall) }

                            TextButton(
                                onClick = { files = files.filterIndexed { i, _ -> i != index } },
                                enabled = !running,
                                contentPadding = PaddingValues(horizontal = 4.dp)
                            ) { Text("✕", style = MaterialTheme.typography.labelSmall) }
                        }
                    }
                }
            }

            if (files.size < 2) {
                Text(
                    stringResource(R.string.merge_need_two),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Button(
                onClick = {
                    running = true; error = null; savedUri = null
                    scope.launch {
                        try {
                            val outFile = File(ctx.cacheDir, "out").apply { mkdirs() }
                                .resolve("merge_${System.currentTimeMillis()}.pdf")
                            val pages = withContext(Dispatchers.IO) {
                                PdfOps.merge(files.map { u -> u to (null as IntRange?) }, ctx, outFile)
                            }
                            val displayName = OutputStore.uniqueName("merged", "merge")
                            val saved = withContext(Dispatchers.IO) {
                                OutputStore.save(ctx, outFile, displayName)
                            }
                            savedUri = saved.uri
                            outName = displayName
                            app.db.tasks().upsert(
                                TaskEntity(
                                    id = UUID.randomUUID().toString(),
                                    type = TaskType.MERGE,
                                    outputUri = saved.uri.toString(),
                                    displayName = displayName,
                                    inputBytes = files.sumOf { UriFiles.sizeOf(ctx, it).coerceAtLeast(0) },
                                    outputBytes = outFile.length(),
                                    pageCount = pages,
                                    status = TaskStatus.DONE,
                                    note = "${files.size} files",
                                    createdAt = System.currentTimeMillis(),
                                    finishedAt = System.currentTimeMillis()
                                )
                            )
                            outFile.delete()
                        } catch (t: Throwable) {
                            error = t.message ?: t::class.java.simpleName
                        } finally {
                            running = false
                        }
                    }
                },
                enabled = files.size >= 2 && !running,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    stringResource(
                        if (running) R.string.merge_running
                        else R.string.merge_action, files.size
                    )
                )
            }

            ResultCard(savedUri, outName, error)
        }
    }
}

