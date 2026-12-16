package com.pdfsmith.app.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.pdfsmith.app.PdfSmithApp
import com.pdfsmith.app.R
import com.pdfsmith.app.ui.components.ToolTopBar
import com.pdfsmith.app.data.TaskEntity
import com.pdfsmith.app.data.TaskStatus
import com.pdfsmith.app.data.TaskType
import com.pdfsmith.app.engine.OutputStore
import com.pdfsmith.app.engine.PdfCompressor
import com.pdfsmith.app.engine.PdfThumbs
import com.pdfsmith.app.engine.RedactEngine
import com.pdfsmith.app.engine.RedactRegion
import com.pdfsmith.app.engine.UriFiles
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RedactScreen() {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as PdfSmithApp
    val scope = rememberCoroutineScope()

    var uri by remember { mutableStateOf<Uri?>(null) }
    var name by remember { mutableStateOf("") }
    var pageCount by remember { mutableStateOf(0) }
    var pageIndex by remember { mutableStateOf(0) }

    var bySearch by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var caseSensitive by remember { mutableStateOf(false) }

    val regions = remember { mutableStateListOf<RedactRegion>() }
    var flattenAll by remember { mutableStateOf(false) }

    var running by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    var savedUri by remember { mutableStateOf<String?>(null) }
    var doneCount by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }

    fun adopt(picked: Uri) {
        uri = picked
        name = UriFiles.displayName(ctx, picked)
        regions.clear()
        savedUri = null
        error = null
        doneCount = 0
        pageIndex = 0
        scope.launch {
            pageCount = withContext(Dispatchers.IO) { PdfCompressor.pageCount(ctx, picked) }
        }
    }

    LaunchedEffect(Unit) {
        IncomingShare.take().firstOrNull()?.let { adopt(it) }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked != null) adopt(picked)
    }

    val pageRegions = regions.filter { it.pageIndex == pageIndex }

    Scaffold(topBar = { ToolTopBar(stringResource(R.string.redact_title)) }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 文件
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    if (uri == null) Text(stringResource(R.string.pick_pdf))
                    else {
                        Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 2)
                        Text(
                            stringResource(
                                R.string.file_meta,
                                UriFiles.humanBytes(UriFiles.sizeOf(ctx, uri!!)),
                                pageCount
                            ),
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

            // 这条说明是整个功能的核心，不能省
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                )
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        stringResource(R.string.redact_explain_title),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        stringResource(R.string.redact_explain_body),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            // 模式
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !bySearch,
                    onClick = { bySearch = false },
                    enabled = !running,
                    label = { Text(stringResource(R.string.redact_mode_manual)) }
                )
                FilterChip(
                    selected = bySearch,
                    onClick = { bySearch = true },
                    enabled = !running,
                    label = { Text(stringResource(R.string.redact_mode_search)) }
                )
            }
            Text(
                stringResource(
                    if (bySearch) R.string.redact_mode_search_hint else R.string.redact_mode_manual_hint
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (bySearch) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.redact_search_label)) },
                    singleLine = true,
                    enabled = uri != null && !running,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = caseSensitive,
                        onCheckedChange = { caseSensitive = it },
                        enabled = !running
                    )
                    Text(stringResource(R.string.redact_search_case),
                        style = MaterialTheme.typography.bodyMedium)
                }
            }

            // 页面导航 + 画布
            if (uri != null && pageCount > 0) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        onClick = { pageIndex = (pageIndex - 1).coerceAtLeast(0) },
                        enabled = pageIndex > 0 && !running
                    ) { Text("←") }
                    Text(
                        stringResource(R.string.fill_page_of, pageIndex + 1, pageCount),
                        style = MaterialTheme.typography.bodySmall
                    )
                    TextButton(
                        onClick = { pageIndex = (pageIndex + 1).coerceAtMost(pageCount - 1) },
                        enabled = pageIndex < pageCount - 1 && !running
                    ) { Text("→") }
                }

                if (!bySearch) {
                    BoxDragSurface(
                        uri = uri!!,
                        pageIndex = pageIndex,
                        regions = pageRegions,
                        enabled = !running,
                        onDraw = { l, t, r, b ->
                            if (abs(r - l) > 0.008f && abs(b - t) > 0.005f) {
                                regions.add(
                                    RedactRegion(pageIndex, l, t, r, b)
                                )
                            }
                        }
                    )
                    Text(
                        if (pageRegions.isEmpty()) stringResource(R.string.redact_drag_hint)
                        else stringResource(R.string.redact_region_count, pageRegions.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = {
                                val idx = regions.indexOfLast { it.pageIndex == pageIndex }
                                if (idx >= 0) regions.removeAt(idx)
                            },
                            enabled = pageRegions.isNotEmpty() && !running
                        ) { Text(stringResource(R.string.redact_undo)) }
                        TextButton(
                            onClick = { regions.removeAll { it.pageIndex == pageIndex } },
                            enabled = pageRegions.isNotEmpty() && !running
                        ) { Text(stringResource(R.string.redact_clear_page)) }
                    }
                }

                HorizontalDivider()

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = flattenAll,
                        onCheckedChange = { flattenAll = it },
                        enabled = !running
                    )
                    Column {
                        Text(stringResource(R.string.redact_flatten_all),
                            style = MaterialTheme.typography.bodyMedium)
                        Text(
                            stringResource(R.string.redact_flatten_all_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 执行
            val canRun = uri != null && !running && (
                regions.isNotEmpty() || (bySearch && query.isNotBlank())
                )

            Button(
                onClick = {
                    val u = uri ?: return@Button
                    running = true
                    error = null
                    savedUri = null
                    progress = 0f

                    scope.launch {
                        try {
                            val outFile = File(ctx.cacheDir, "out").apply { mkdirs() }
                                .resolve("redacted_${System.currentTimeMillis()}.pdf")

                            val result = withContext(Dispatchers.IO) {
                                if (bySearch) {
                                    RedactEngine.redactByText(
                                        ctx, u, query, outFile, caseSensitive
                                    ) { p -> progress = p }
                                } else {
                                    RedactEngine.redact(
                                        ctx, u, regions.toList(), outFile, flattenAll
                                    ) { p -> progress = p }
                                }
                            }

                            if (result.regionCount == 0) {
                                error = ctx.getString(
                                    if (bySearch) R.string.redact_no_match else R.string.error_body
                                )
                                outFile.delete()
                            } else {
                                val displayName = OutputStore.uniqueName(name, "redacted")
                                val saved = withContext(Dispatchers.IO) {
                                    OutputStore.save(ctx, result.file, displayName)
                                }
                                savedUri = saved.uri.toString()
                                doneCount = result.regionCount
                                app.db.tasks().upsert(
                                    TaskEntity(
                                        id = UUID.randomUUID().toString(),
                                        type = TaskType.REDACT,
                                        outputUri = saved.uri.toString(),
                                        displayName = displayName,
                                        inputBytes = UriFiles.sizeOf(ctx, u).coerceAtLeast(0),
                                        outputBytes = result.file.length(),
                                        pageCount = result.redactedPages.size,
                                        status = TaskStatus.DONE,
                                        note = "${result.regionCount} areas",
                                        createdAt = System.currentTimeMillis(),
                                        finishedAt = System.currentTimeMillis()
                                    )
                                )
                                result.file.delete()
                            }
                        } catch (t: Throwable) {
                            error = t.message ?: t::class.java.simpleName
                        } finally {
                            running = false
                        }
                    }
                },
                enabled = canRun,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(if (running) R.string.redact_running else R.string.redact_action))
            }

            if (running) {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }

            savedUri?.let { s ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            stringResource(
                                R.string.result_saved_to
                            ),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            stringResource(R.string.redact_done, doneCount, pageCount),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                runCatching {
                                    ctx.startActivity(OutputStore.shareIntent(Uri.parse(s), name))
                                }
                            }) { Text(stringResource(R.string.action_share)) }
                            OutlinedButton(onClick = {
                                runCatching { ctx.startActivity(OutputStore.openIntent(Uri.parse(s))) }
                            }) { Text(stringResource(R.string.action_open)) }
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

/**
 * 拖拽画框的页面。
 *
 * 拖的过程要实时显示一个"正在画的框"，否则用户不知道自己在画什么。
 * 用 Compose 的 offset + size 画矩形，而不是自绘 Canvas —— 这样能直接复用
 * 已放置区域的黑块样式，视觉一致。
 */
@Composable
private fun BoxDragSurface(
    uri: Uri,
    pageIndex: Int,
    regions: List<RedactRegion>,
    enabled: Boolean,
    onDraw: (Float, Float, Float, Float) -> Unit
) {
    val ctx = LocalContext.current
    var bmp by remember(uri, pageIndex) { mutableStateOf<Bitmap?>(null) }
    var dragStart by remember { mutableStateOf<Offset?>(null) }
    var dragEnd by remember { mutableStateOf<Offset?>(null) }
    var boxSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }

    LaunchedEffect(uri, pageIndex) {
        bmp = PdfThumbs.render(ctx, uri, pageIndex, 1000)
    }

    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(0.72f)
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
            .pointerInput(enabled, pageIndex) {
                if (!enabled) return@pointerInput
                boxSize = size
                detectDragGestures(
                    onDragStart = { off ->
                        dragStart = off
                        dragEnd = off
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        dragEnd = change.position
                    },
                    onDragEnd = {
                        val s = dragStart
                        val e = dragEnd
                        if (s != null && e != null && size.width > 0 && size.height > 0) {
                            val l = min(s.x, e.x) / size.width
                            val t = min(s.y, e.y) / size.height
                            val r = max(s.x, e.x) / size.width
                            val b = max(s.y, e.y) / size.height
                            onDraw(
                                l.coerceIn(0f, 1f), t.coerceIn(0f, 1f),
                                r.coerceIn(0f, 1f), b.coerceIn(0f, 1f)
                            )
                        }
                        dragStart = null
                        dragEnd = null
                    },
                    onDragCancel = {
                        dragStart = null
                        dragEnd = null
                    }
                )
            }
    ) {
        bmp?.let {
            Image(
                it.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }

        with(LocalDensity.current) {
            // 已放置的黑块
            regions.forEach { r ->
                Box(
                    Modifier
                        .offset {
                            IntOffset(
                                (r.left * boxSize.width).roundToInt(),
                                (r.top * boxSize.height).roundToInt()
                            )
                        }
                        .size(
                            ((r.right - r.left) * boxSize.width).toDp(),
                            ((r.bottom - r.top) * boxSize.height).toDp()
                        )
                        .background(Color.Black)
                )
            }

            // 正在拖的框
            val s = dragStart
            val e = dragEnd
            if (s != null && e != null) {
                Box(
                    Modifier
                        .offset {
                            IntOffset(
                                min(s.x, e.x).roundToInt(),
                                min(s.y, e.y).roundToInt()
                            )
                        }
                        .size(
                            abs(e.x - s.x).toDp(),
                            abs(e.y - s.y).toDp()
                        )
                        .background(Color(0xAA000000), RoundedCornerShape(1.dp))
                )
            }
        }
    }
}

