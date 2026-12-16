package com.pdfsmith.app.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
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
import com.pdfsmith.app.data.TaskEntity
import com.pdfsmith.app.data.TaskStatus
import com.pdfsmith.app.data.TaskType
import com.pdfsmith.app.engine.OutputStore
import com.pdfsmith.app.engine.PdfCompressor
import com.pdfsmith.app.engine.PdfThumbs
import com.pdfsmith.app.engine.RedactEngine
import com.pdfsmith.app.engine.RedactRegion
import com.pdfsmith.app.engine.UriFiles
import com.pdfsmith.app.ui.components.AppCard
import com.pdfsmith.app.ui.components.IconBadge
import com.pdfsmith.app.ui.components.NoticeCard
import com.pdfsmith.app.ui.components.NoticeTone
import com.pdfsmith.app.ui.components.ResultCard
import com.pdfsmith.app.ui.components.SectionHeader
import com.pdfsmith.app.ui.components.ToolTopBar
import com.pdfsmith.app.ui.components.FilePickCard
import com.pdfsmith.app.ui.theme.Radii
import com.pdfsmith.app.ui.theme.Space
import com.pdfsmith.app.ui.theme.ToolAccent
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    var savedUri by remember { mutableStateOf<Uri?>(null) }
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

    LaunchedEffect(Unit) { IncomingShare.take().firstOrNull()?.let { adopt(it) } }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { picked ->
        if (picked != null) adopt(picked)
    }

    val pageRegions = regions.filter { it.pageIndex == pageIndex }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { ToolTopBar(stringResource(R.string.redact_title)) }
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
                        pageCount
                    ) else null,
                enabled = !running,
                pickLabel = stringResource(R.string.pick_pdf),
                changeLabel = stringResource(R.string.pick_another)
            ) { picker.launch(arrayOf("application/pdf")) }

            // 这是整个功能的核心说明，不能省
            NoticeCard(
                title = stringResource(R.string.redact_explain_title),
                body = stringResource(R.string.redact_explain_body),
                tone = NoticeTone.Danger,
                icon = Icons.Outlined.Shield
            )

            // 模式切换
            Row(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                RedactModeTab(
                    label = stringResource(R.string.redact_mode_manual),
                    selected = !bySearch,
                    enabled = !running,
                    modifier = Modifier.weight(1f)
                ) { bySearch = false }
                RedactModeTab(
                    label = stringResource(R.string.redact_mode_search),
                    selected = bySearch,
                    enabled = !running,
                    modifier = Modifier.weight(1f)
                ) { bySearch = true }
            }

            Text(
                stringResource(
                    if (bySearch) R.string.redact_mode_search_hint
                    else R.string.redact_mode_manual_hint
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
                    leadingIcon = {
                        Icon(Icons.Outlined.Search, null, Modifier.size(17.dp))
                    },
                    shape = RoundedCornerShape(Radii.sm),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = caseSensitive,
                        onCheckedChange = { caseSensitive = it },
                        enabled = !running
                    )
                    Text(
                        stringResource(R.string.redact_search_case),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            // 页面导航
            if (uri != null && pageCount > 0) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        stringResource(R.string.fill_page_of, pageIndex + 1, pageCount),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.weight(1f))
                    PagerNav(
                        canPrev = pageIndex > 0 && !running,
                        canNext = pageIndex < pageCount - 1 && !running,
                        onPrev = { pageIndex = (pageIndex - 1).coerceAtLeast(0) },
                        onNext = { pageIndex = (pageIndex + 1).coerceAtMost(pageCount - 1) }
                    )
                }

                if (!bySearch) {
                    RedactCanvas(
                        uri = uri!!,
                        pageIndex = pageIndex,
                        regions = pageRegions,
                        enabled = !running,
                        onDraw = { l, t, r, b ->
                            val reg = RedactRegion(pageIndex, l, t, r, b)
                            if (reg.isValid) regions.add(reg)
                        }
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (pageRegions.isEmpty()) stringResource(R.string.redact_drag_hint)
                            else stringResource(R.string.redact_region_count, pageRegions.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (pageRegions.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant
                            else ToolAccent.Rose
                        )
                        Spacer(Modifier.weight(1f))
                        if (pageRegions.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    val idx = regions.indexOfLast { it.pageIndex == pageIndex }
                                    if (idx >= 0) regions.removeAt(idx)
                                },
                                enabled = !running,
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.Undo, null,
                                    Modifier.size(15.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = {
                                regions.removeAll { it.pageIndex == pageIndex }
                            }, enabled = !running) {
                                Text(
                                    stringResource(R.string.redact_clear_page),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = flattenAll,
                        onCheckedChange = { flattenAll = it },
                        enabled = !running
                    )
                    Column {
                        Text(
                            stringResource(R.string.redact_flatten_all),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            stringResource(R.string.redact_flatten_all_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            val canRun = uri != null && !running &&
                (regions.isNotEmpty() || (bySearch && query.isNotBlank()))

            Button(
                onClick = {
                    val u = uri ?: return@Button
                    running = true; error = null; savedUri = null; progress = 0f
                    scope.launch {
                        try {
                            val outFile = File(ctx.cacheDir, "out").apply { mkdirs() }
                                .resolve("redacted_${System.currentTimeMillis()}.pdf")
                            val result = withContext(Dispatchers.IO) {
                                if (bySearch) RedactEngine.redactByText(
                                    ctx, u, query, outFile, caseSensitive
                                ) { p -> progress = p }
                                else RedactEngine.redact(
                                    ctx, u, regions.toList(), outFile, flattenAll
                                ) { p -> progress = p }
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
                                savedUri = saved.uri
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
                shape = RoundedCornerShape(Radii.sm),
                contentPadding = PaddingValues(vertical = 14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    stringResource(if (running) R.string.redact_running else R.string.redact_action),
                    style = MaterialTheme.typography.titleMedium
                )
            }

            if (running) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(3.dp))
                )
            }

            ResultCard(
                uri = savedUri,
                name = name,
                error = error,
                summary = if (savedUri != null)
                    stringResource(R.string.redact_done, doneCount, pageCount) else null
            )
            Spacer(Modifier.height(Space.xl))
        }
    }
}

@Composable
private fun RedactModeTab(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(Radii.sm))
            .background(if (selected) scheme.primary else scheme.surface)
            .border(
                1.dp,
                if (selected) scheme.primary else scheme.outlineVariant,
                RoundedCornerShape(Radii.sm)
            )
            .then(Modifier)
            .padding(vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) scheme.onPrimary else scheme.onSurface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
        )
    }
}

@Composable
private fun PagerNav(
    canPrev: Boolean,
    canNext: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit
) {
    Row(
        Modifier
            .clip(RoundedCornerShape(Radii.xs))
            .background(MaterialTheme.colorScheme.surface)
    ) {
        IconButton(onClick = onPrev, enabled = canPrev, modifier = Modifier.size(32.dp)) {
            Text("‹", style = MaterialTheme.typography.titleLarge,
                color = if (canPrev) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outline)
        }
        IconButton(onClick = onNext, enabled = canNext, modifier = Modifier.size(32.dp)) {
            Text("›", style = MaterialTheme.typography.titleLarge,
                color = if (canNext) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outline)
        }
    }
}

@Composable
private fun RedactCanvas(
    uri: Uri,
    pageIndex: Int,
    regions: List<RedactRegion>,
    enabled: Boolean,
    onDraw: (Float, Float, Float, Float) -> Unit
) {
    val ctx = LocalContext.current
    var bmp by remember(uri, pageIndex) { mutableStateOf<Bitmap?>(null) }
    var dragStart by remember { mutableStateOf<androidx.compose.ui.geometry.Offset?>(null) }
    var dragEnd by remember { mutableStateOf<androidx.compose.ui.geometry.Offset?>(null) }
    // 归一化后的拖动框（0..1），供预览绘制使用。
    // 不能在 BoxWithConstraints 里用 size.width —— 那个 size 只在
    // PointerInputScope 里存在，这里换成预先算好的归一化值。
    var dragNorm by remember {
        mutableStateOf<Quad?>(null)
    }

    LaunchedEffect(uri, pageIndex) {
        bmp = PdfThumbs.render(ctx, uri, pageIndex, 1000)
    }

    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .aspectRatio(0.72f)
            .clip(RoundedCornerShape(Radii.sm))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant,
                RoundedCornerShape(Radii.sm)
            )
            .pointerInput(enabled, pageIndex) {
                if (!enabled) return@pointerInput
                detectDragGestures(
                    onDragStart = { dragStart = it; dragEnd = it },
                    onDrag = { change, _ ->
                        change.consume()
                        dragEnd = change.position
                        val s = dragStart
                        if (s != null && size.width > 0 && size.height > 0) {
                            val p = change.position
                            dragNorm = Quad(
                                min(s.x, p.x) / size.width,
                                min(s.y, p.y) / size.height,
                                max(s.x, p.x) / size.width,
                                max(s.y, p.y) / size.height
                            )
                        }
                    },
                    onDragEnd = {
                        val s = dragStart
                        val e = dragEnd
                        if (s != null && e != null && size.width > 0 && size.height > 0) {
                            onDraw(
                                min(s.x, e.x) / size.width,
                                min(s.y, e.y) / size.height,
                                max(s.x, e.x) / size.width,
                                max(s.y, e.y) / size.height
                            )
                        }
                        dragStart = null
                        dragEnd = null
                        dragNorm = null
                    },
                    onDragCancel = {
                        dragStart = null
                        dragEnd = null
                        dragNorm = null
                    }
                )
            }
    ) {
        val boxW = maxWidth
        val boxH = maxHeight

        bmp?.let {
            Image(
                it.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }

        // 已放置的黑块
        regions.forEach { r ->
            Box(
                Modifier
                    .offset(x = boxW * r.left, y = boxH * r.top)
                    .size(
                        width = boxW * r.widthRatio,
                        height = boxH * r.heightRatio
                    )
                    .background(Color.Black)
            )
        }

        // 正在拖的框：直接用归一化值换算，不依赖 size 作用域
        dragNorm?.let { n ->
            Box(
                Modifier
                    .offset(
                        x = boxW * n.left,
                        y = boxH * n.top
                    )
                    .size(
                        width = boxW * (n.right - n.left),
                        height = boxH * (n.bottom - n.top)
                    )
                    .background(Color(0xBB000000))
            )
        }
    }
}

/** 归一化的矩形，仅用于拖动预览 */
private data class Quad(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)
