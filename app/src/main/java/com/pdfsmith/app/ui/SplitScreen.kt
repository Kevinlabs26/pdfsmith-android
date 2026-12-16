package com.pdfsmith.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import com.pdfsmith.app.engine.PageRange
import com.pdfsmith.app.engine.PdfCompressor
import com.pdfsmith.app.engine.PdfOps
import com.pdfsmith.app.engine.UriFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SplitScreen() {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as PdfSmithApp
    val scope = rememberCoroutineScope()

    var uri by remember { mutableStateOf<Uri?>(null) }
    var name by remember { mutableStateOf("") }
    var total by remember { mutableStateOf(0) }
    var expr by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }
    var outName by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked != null) {
            uri = picked
            name = UriFiles.displayName(ctx, picked)
            savedUri = null
            error = null
            scope.launch {
                total = withContext(Dispatchers.IO) { PdfCompressor.pageCount(ctx, picked) }
                expr = if (total > 0) "1-${total.coerceAtMost(3)}" else ""
            }
        }
    }

    val parsed = remember(expr, total) { PageRange.parse(expr, total) }

    Scaffold(topBar = { ToolTopBar(stringResource(R.string.tool_split)) }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (uri == null) {
                        Text(stringResource(R.string.pick_pdf))
                    } else {
                        Text(name, maxLines = 1, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            stringResource(
                                R.string.file_meta,
                                UriFiles.humanBytes(UriFiles.sizeOf(ctx, uri!!)),
                                total
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = { picker.launch(arrayOf("application/pdf")) },
                        enabled = !running
                    ) {
                        Text(
                            stringResource(
                                if (uri == null) R.string.pick_pdf else R.string.pick_another
                            )
                        )
                    }
                }
            }

            OutlinedTextField(
                value = expr,
                onValueChange = { expr = it },
                label = { Text(stringResource(R.string.split_pages_label)) },
                singleLine = true,
                enabled = uri != null && !running,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                if (parsed.isEmpty()) stringResource(R.string.split_nothing_selected)
                else stringResource(R.string.split_selected_count, parsed.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Button(
                onClick = {
                    val u = uri ?: return@Button
                    running = true; error = null; savedUri = null
                    scope.launch {
                        try {
                            val outFile = File(ctx.cacheDir, "out").apply { mkdirs() }
                                .resolve("split_${System.currentTimeMillis()}.pdf")
                            val outPages = withContext(Dispatchers.IO) {
                                PdfOps.extractPages(ctx, u, parsed, outFile)
                            }
                            val displayName = OutputStore.uniqueName(name, "pages")
                            val saved = withContext(Dispatchers.IO) {
                                OutputStore.save(ctx, outFile, displayName)
                            }
                            savedUri = saved.uri
                            outName = displayName
                            app.db.tasks().upsert(
                                TaskEntity(
                                    id = UUID.randomUUID().toString(),
                                    type = TaskType.SPLIT,
                                    outputUri = saved.uri.toString(),
                                    displayName = displayName,
                                    inputBytes = UriFiles.sizeOf(ctx, u).coerceAtLeast(0),
                                    outputBytes = outFile.length(),
                                    pageCount = outPages,
                                    status = TaskStatus.DONE,
                                    note = PageRange.compress(expr, total),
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
                enabled = uri != null && parsed.isNotEmpty() && !running,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    stringResource(
                        if (running) R.string.split_running else R.string.split_action
                    )
                )
            }

            ResultCard(savedUri, outName, error)
        }
    }
}

