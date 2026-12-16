package com.pdfsmith.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.pdfsmith.app.PdfSmithApp
import com.pdfsmith.app.R
import com.pdfsmith.app.data.TaskEntity
import com.pdfsmith.app.data.TaskStatus
import com.pdfsmith.app.data.TaskType
import com.pdfsmith.app.engine.OcrEngine
import com.pdfsmith.app.engine.OutputStore
import com.pdfsmith.app.engine.UriFiles
import com.pdfsmith.app.ui.components.AppCard
import com.pdfsmith.app.ui.components.IconBadge
import com.pdfsmith.app.ui.components.FilePickCard
import com.pdfsmith.app.ui.components.NoticeCard
import com.pdfsmith.app.ui.components.NoticeTone
import com.pdfsmith.app.ui.components.ResultCard
import com.pdfsmith.app.ui.components.SectionHeader
import com.pdfsmith.app.ui.components.ToolTopBar
import com.pdfsmith.app.ui.theme.Radii
import com.pdfsmith.app.ui.theme.Space
import com.pdfsmith.app.ui.theme.ToolAccent
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    var result by remember { mutableStateOf<OcrEngine.Result?>(null) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }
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
            pages = withContext(Dispatchers.IO) { com.pdfsmith.app.engine.PdfCompressor.pageCount(ctx, picked) }
        }
    }

    LaunchedEffect(Unit) { IncomingShare.take().firstOrNull()?.let { adopt(it) } }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { picked ->
        if (picked != null) adopt(picked)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { ToolTopBar(stringResource(R.string.ocr_title)) }
    ) { pad ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Space.md),
            verticalArrangement = Arrangement.spacedBy(Space.sm)
        ) {
            FilePickCard(
                uri = uri,
                name = name,
                meta = if (uri != null)
                    stringResource(
                        R.string.file_meta,
                        UriFiles.humanBytes(UriFiles.sizeOf(ctx, uri!!)),
                        pages
                    ) else null,
                enabled = !running,
                pickLabel = stringResource(R.string.pick_pdf),
                changeLabel = stringResource(R.string.pick_another)
            ) { picker.launch(arrayOf("application/pdf")) }

            NoticeCard(
                title = stringResource(R.string.ocr_mode_searchable),
                body = stringResource(R.string.ocr_explain),
                tone = NoticeTone.Info
            )

            SectionHeader("Mode")
            ModeOption(
                title = stringResource(R.string.ocr_mode_searchable),
                hint = stringResource(R.string.ocr_mode_searchable_hint),
                selected = searchable,
                enabled = !running,
                icon = Icons.Outlined.TextFields,
                accent = ToolAccent.Teal
            ) { searchable = true }

            ModeOption(
                title = stringResource(R.string.ocr_mode_text),
                hint = stringResource(R.string.ocr_mode_text_hint),
                selected = !searchable,
                enabled = !running,
                icon = Icons.Outlined.ContentCopy,
                accent = ToolAccent.Blue
            ) { searchable = false }

            Text(
                stringResource(R.string.ocr_language_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Button(
                onClick = {
                    val u = uri ?: return@Button
                    running = true; error = null; result = null; savedUri = null; progress = 0f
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
                                savedUri = saved.uri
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
                shape = RoundedCornerShape(Radii.sm),
                contentPadding = PaddingValues(vertical = 14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    stringResource(if (running) R.string.action_save else R.string.ocr_action),
                    style = MaterialTheme.typography.titleMedium
                )
            }

            if (running) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(3.dp))
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp)
                    Spacer(Modifier.width(6.dp))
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
            }

            result?.let { r ->
                ResultCard(
                    uri = savedUri,
                    name = name,
                    error = null,
                    summary = stringResource(R.string.ocr_done, r.totalWords, r.pages.size)
                )

                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Outlined.TextFields, ToolAccent.Teal, size = 30)
                        Spacer(Modifier.width(Space.xs))
                        Text(
                            stringResource(R.string.ocr_preview),
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    Spacer(Modifier.height(Space.xs))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(Space.xs))
                    Text(
                        r.plainText.take(1400).ifBlank {
                            stringResource(R.string.ocr_empty_page)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp)
                    )
                    Spacer(Modifier.height(Space.xs))
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(r.plainText))
                            copied = true
                        },
                        shape = RoundedCornerShape(Radii.sm),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.ContentCopy, null, Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(
                                if (copied) R.string.ocr_copied else R.string.ocr_copy
                            )
                        )
                    }
                }
            }

            error?.let {
                NoticeCard(
                    stringResource(R.string.error_title), it, NoticeTone.Danger
                )
            }
            Spacer(Modifier.height(Space.xl))
        }
    }
}

@Composable
private fun ModeOption(
    title: String,
    hint: String,
    selected: Boolean,
    enabled: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radii.sm))
            .background(if (selected) scheme.primaryContainer else scheme.surface)
            .border(
                1.dp,
                if (selected) scheme.primary else scheme.outlineVariant,
                RoundedCornerShape(Radii.sm)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(Space.sm)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            IconBadge(icon, accent, size = 34)
            Spacer(Modifier.width(Space.sm))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(2.dp))
                Text(
                    hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }
            // 选中指示
            Box(
                Modifier
                    .size(18.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .border(
                        2.dp,
                        if (selected) scheme.primary else scheme.outline,
                        RoundedCornerShape(9.dp)
                    )
                    .background(if (selected) scheme.primary else scheme.surface)
            )
        }
    }
}


