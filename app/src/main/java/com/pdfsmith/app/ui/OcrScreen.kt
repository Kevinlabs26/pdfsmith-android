package com.pdfsmith.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.pdfsmith.app.PdfSmithApp
import com.pdfsmith.app.R
import com.pdfsmith.app.ui.components.ToolTopBar
import com.pdfsmith.app.data.TaskEntity
import com.pdfsmith.app.data.TaskStatus
import com.pdfsmith.app.data.TaskType
import com.pdfsmith.app.engine.OcrEngine
import com.pdfsmith.app.engine.OutputStore
import com.pdfsmith.app.engine.UriFiles
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OcrScreen() {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as PdfSmithApp
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    var uri by remember { mutableStateOf<Uri?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var pages by rememberSaveable { mutableStateOf(0) }
    var searchable by rememberSaveable { mutableStateOf(true) }

    var running by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    var doneCount by remember { mutableStateOf(0) }
    var result by remember { mutableStateOf<OcrEngine.Result?>(null) }
    var savedUri by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var copied by remember { mutableStateOf(false) }

    fun adopt(picked: Uri) {
        uri = picked
        name = UriFiles.displayName(ctx, picked)
        result = null
        savedUri = null
        error = null
        copied = false
        scope.launch {
            pages = withContext(Dispatchers.IO) {
                com.pdfsmith.app.engine.PdfCompressor.pageCount(ctx, picked)
            }
        }
    }

    LaunchedEffect(Unit) {
        val shared = IncomingShare.take()
        shared.firstOrNull()?.let { adopt(it) }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked != null) adopt(picked)
    }

    Scaffold(topBar = { ToolTopBar(stringResource(R.string.ocr_title)) }) { pad ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    if (uri == null) {
                        Text(stringResource(R.string.pick_pdf))
                    } else {
                        Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 2)
                        Text(
                            stringResource(R.string.file_meta, UriFiles.humanBytes(UriFiles.sizeOf(ctx, uri!!)), pages),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = { picker.launch(arrayOf("application/pdf")) },
                        enabled = !running,
                        modifier = Modifier.padding(top = 10.dp)
                    ) {
                        Text(stringResource(if (uri == null) R.string.pick_pdf else R.string.pick_another))
                    }
                }
            }

            Text(stringResource(R.string.ocr_explain), style = MaterialTheme.typography.bodySmall)

            // 两种模式
            Card(
                onClick = { searchable = true },
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = if (searchable) MaterialTheme.colorScheme.surfaceVariant
                    else MaterialTheme.colorScheme.surface
                )
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(stringResource(R.string.ocr_mode_searchable), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.ocr_mode_searchable_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Card(
                onClick = { searchable = false },
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = if (!searchable) MaterialTheme.colorScheme.surfaceVariant
                    else MaterialTheme.colorScheme.surface
                )
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(stringResource(R.string.ocr_mode_text), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.ocr_mode_text_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                stringResource(R.string.ocr_language_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Button(
                onClick = {
                    val u = uri ?: return@Button
                    running = true
                    error = null
                    result = null
                    savedUri = null
                    progress = 0f
                    doneCount = 0

                    scope.launch {
                        try {
                            val mode = if (searchable) OcrEngine.Mode.SEARCHABLE
                            else OcrEngine.Mode.TEXT_ONLY
                            val outFile = if (mode == OcrEngine.Mode.SEARCHABLE)
                                File(ctx.cacheDir, "out").apply { mkdirs() }
                                    .resolve("ocr_${System.currentTimeMillis()}.pdf")
                            else null

                            val r = withContext(Dispatchers.IO) {
                                OcrEngine.run(ctx, u, mode, outFile) { p -> progress = p }
                            }
                            result = r

                            if (mode == OcrEngine.Mode.SEARCHABLE && r.file != null) {
                                val displayName = OutputStore.uniqueName(name, "searchable")
                                val saved = withContext(Dispatchers.IO) {
                                    OutputStore.save(ctx, r.file, displayName)
                                }
                                savedUri = saved.uri.toString()
                                app.db.tasks().upsert(
                                    TaskEntity(
                                        id = UUID.randomUUID().toString(),
                                        type = TaskType.OCR,
                                        outputUri = saved.uri.toString(),
                                        displayName = displayName,
                                        inputBytes = UriFiles.sizeOf(ctx, u).coerceAtLeast(0),
                                        outputBytes = r.file.length(),
                                        pageCount = r.pages.size,
                                        status = TaskStatus.DONE,
                                        note = "${r.totalWords} words",
                                        createdAt = System.currentTimeMillis(),
                                        finishedAt = System.currentTimeMillis()
                                    )
                                )
                                r.file.delete()
                            }
                        } catch (t: Throwable) {
                            error = t.message ?: t::class.java.simpleName
                        } finally {
                            running = false
                        }
                    }
                },
                enabled = uri != null && !running,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(if (running) R.string.action_save else R.string.ocr_action))
            }

            if (running) {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                Text(
                    stringResource(
                        R.string.ocr_progress,
                        (progress * pages).toInt().coerceIn(1, pages.coerceAtLeast(1)),
                        pages.coerceAtLeast(1)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            result?.let { r ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            stringResource(R.string.ocr_done, r.totalWords, r.pages.size),
                            style = MaterialTheme.typography.titleSmall
                        )

                        if (savedUri != null) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = {
                                    runCatching {
                                        ctx.startActivity(
                                            OutputStore.shareIntent(Uri.parse(savedUri), name)
                                        )
                                    }
                                }) { Text(stringResource(R.string.action_share)) }
                                OutlinedButton(onClick = {
                                    runCatching {
                                        ctx.startActivity(OutputStore.openIntent(Uri.parse(savedUri!!)))
                                    }
                                }) { Text(stringResource(R.string.action_open)) }
                            }
                        }

                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        Text(
                            stringResource(R.string.ocr_preview),
                            style = MaterialTheme.typography.labelMedium
                        )

                        Text(
                            r.plainText.take(1200).ifBlank { stringResource(R.string.ocr_empty_page) },
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp)
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                clipboard.setText(AnnotatedString(r.plainText))
                                copied = true
                            }) {
                                Text(
                                    stringResource(
                                        if (copied) R.string.ocr_copied else R.string.ocr_copy
                                    )
                                )
                            }
                        }
                    }
                }
            }

            error?.let {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            stringResource(R.string.error_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

