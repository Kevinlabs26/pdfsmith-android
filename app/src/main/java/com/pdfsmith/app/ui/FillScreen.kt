package com.pdfsmith.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Tab as M3Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.pdfsmith.app.PdfSmithApp
import com.pdfsmith.app.R
import com.pdfsmith.app.data.TaskEntity
import com.pdfsmith.app.data.TaskStatus
import com.pdfsmith.app.data.TaskType
import com.pdfsmith.app.engine.OutputStore
import com.pdfsmith.app.engine.PdfThumbs
import com.pdfsmith.app.engine.SignEngine
import com.pdfsmith.app.engine.SignatureStore
import com.pdfsmith.app.engine.UriFiles
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class SigTab(val kind: SignatureStore.Kind) {
    SIGNATURE(SignatureStore.Kind.SIGNATURE),
    INITIALS(SignatureStore.Kind.INITIALS)
}

/**
 * 填表 + 签名。
 *
 * 笔迹用 android.graphics.Path 采集（可以直接画进 Bitmap 导出 PNG），
 * 屏上渲染时用 asComposePath() 转给 Compose Canvas。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FillScreen() {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as PdfSmithApp
    val scope = rememberCoroutineScope()

    var uri by remember { mutableStateOf<Uri?>(null) }
    var name by remember { mutableStateOf("") }
    var pageCount by remember { mutableStateOf(0) }
    var pageIndex by remember { mutableStateOf(0) }

    var fields by remember { mutableStateOf<List<SignEngine.Field>>(emptyList()) }
    val fieldValues = remember { mutableStateMapOf<String, String>() }
    val fieldChecks = remember { mutableStateMapOf<String, Boolean>() }

    // 两个独立的笔迹路径
    var sigPath by remember { mutableStateOf(android.graphics.Path()) }
    var initPath by remember { mutableStateOf(android.graphics.Path()) }
    var activeTab by remember { mutableStateOf(SigTab.SIGNATURE) }
    // 用来触发重组：Path 内容变了，引用不变
    var strokeVersion by remember { mutableStateOf(0) }

    var savedSig by remember { mutableStateOf<ByteArray?>(null) }
    var savedInit by remember { mutableStateOf<ByteArray?>(null) }

    var placements by remember { mutableStateOf<List<SignEngine.Placement>>(emptyList()) }
    var pendingWidth by remember { mutableStateOf(0.30f) }

    var running by remember { mutableStateOf(false) }
    var savedUri by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    val currentPath = if (activeTab == SigTab.SIGNATURE) sigPath else initPath
    val currentSaved = if (activeTab == SigTab.SIGNATURE) savedSig else savedInit

    fun resetPath(tab: SigTab) {
        if (tab == SigTab.SIGNATURE) sigPath = android.graphics.Path()
        else initPath = android.graphics.Path()
        strokeVersion++
    }

    fun adopt(picked: Uri) {
        uri = picked
        name = UriFiles.displayName(ctx, picked)
        savedUri = null
        error = null
        placements = emptyList()
        sigPath = android.graphics.Path()
        initPath = android.graphics.Path()
        strokeVersion++
        fieldValues.clear()
        fieldChecks.clear()

        scope.launch {
            pageCount = withContext(Dispatchers.IO) {
                com.pdfsmith.app.engine.PdfCompressor.pageCount(ctx, picked)
            }
            fields = withContext(Dispatchers.IO) { SignEngine.listFields(ctx, picked) }
            fields.forEach { f ->
                when (f.type) {
                    "TEXT", "COMBO", "LIST" -> fieldValues[f.name] = f.currentValue
                    "CHECKBOX" -> fieldChecks[f.name] = f.currentValue.isNotBlank()
                }
            }
            savedSig = withContext(Dispatchers.IO) {
                SignatureStore.load(ctx, SignatureStore.Kind.SIGNATURE)
            }
            savedInit = withContext(Dispatchers.IO) {
                SignatureStore.load(ctx, SignatureStore.Kind.INITIALS)
            }
        }
    }

    LaunchedEffect(Unit) {
        IncomingShare.take().firstOrNull()?.let { adopt(it) }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked != null) adopt(picked)
    }

    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.fill_title)) }) }) { pad ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FileCard(uri, name, pageCount, running) { picker.launch(arrayOf("application/pdf")) }

            // ---------------- 表单字段 ----------------
            if (uri != null) {
                if (fields.isEmpty()) {
                    Text(
                        stringResource(R.string.fill_no_fields),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        "${stringResource(R.string.fill_fields_header)} · " +
                            stringResource(R.string.fill_field_count, fields.size),
                        style = MaterialTheme.typography.titleSmall
                    )
                    fields.forEach { f ->
                        val label = f.name.substringAfterLast('.')
                        when (f.type) {
                            "TEXT" -> OutlinedTextField(
                                value = fieldValues[f.name].orEmpty(),
                                onValueChange = { fieldValues[f.name] = it },
                                label = { Text(label) },
                                singleLine = true,
                                enabled = !running,
                                modifier = Modifier.fillMaxWidth()
                            )

                            "CHECKBOX" -> Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Checkbox(
                                    checked = fieldChecks[f.name] == true,
                                    onCheckedChange = { fieldChecks[f.name] = it },
                                    enabled = !running
                                )
                                Text(label, style = MaterialTheme.typography.bodyMedium)
                            }

                            "COMBO", "LIST" -> Column {
                                Text(label, style = MaterialTheme.typography.labelMedium)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    f.options.take(4).forEach { opt ->
                                        FilterChip(
                                            selected = fieldValues[f.name] == opt,
                                            onClick = { fieldValues[f.name] = opt },
                                            enabled = !running,
                                            label = { Text(opt.take(14)) }
                                        )
                                    }
                                }
                            }

                            else -> Unit
                        }
                    }
                }
            }

            HorizontalDivider()

            // ---------------- 签名画板 ----------------
            Text(
                stringResource(R.string.fill_signature_header),
                style = MaterialTheme.typography.titleSmall
            )
            TabRow(selectedTabIndex = activeTab.ordinal) {
                M3Tab(
                    selected = activeTab == SigTab.SIGNATURE,
                    onClick = { activeTab = SigTab.SIGNATURE },
                    text = { Text(stringResource(R.string.fill_tab_signature)) }
                )
                M3Tab(
                    selected = activeTab == SigTab.INITIALS,
                    onClick = { activeTab = SigTab.INITIALS },
                    text = { Text(stringResource(R.string.fill_tab_initials)) }
                )
            }

            SignaturePad(
                path = currentPath,
                version = strokeVersion,
                label = stringResource(
                    R.string.fill_draw_here,
                    stringResource(
                        if (activeTab == SigTab.SIGNATURE) R.string.fill_draw_signature
                        else R.string.fill_draw_initials
                    )
                ),
                enabled = !running,
                onAppend = { x, y, move -> 
                    if (move) currentPath.moveTo(x, y) else currentPath.lineTo(x, y)
                    strokeVersion++
                }
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { resetPath(activeTab) },
                    enabled = !running
                ) { Text(stringResource(R.string.fill_clear)) }
            }

            if (currentSaved != null) {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            stringResource(
                                R.string.fill_saved_signature,
                                stringResource(
                                    if (activeTab == SigTab.SIGNATURE) R.string.fill_draw_signature
                                    else R.string.fill_draw_initials
                                )
                            ),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            stringResource(
                                R.string.fill_place_hint,
                                stringResource(
                                    if (activeTab == SigTab.SIGNATURE) R.string.fill_draw_signature
                                    else R.string.fill_draw_initials
                                )
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    SignatureStore.clear(ctx, activeTab.kind)
                                }
                                if (activeTab == SigTab.SIGNATURE) savedSig = null else savedInit = null
                            }
                        }) {
                            Text(
                                stringResource(
                                    R.string.fill_forget,
                                    stringResource(
                                        if (activeTab == SigTab.SIGNATURE) R.string.fill_draw_signature
                                        else R.string.fill_draw_initials
                                    )
                                ),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }

            // ---------------- 放置 ----------------
            if (uri != null && pageCount > 0) {
                HorizontalDivider()
                Text(stringResource(R.string.fill_place_header), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(
                        R.string.fill_place_hint,
                        stringResource(
                            if (activeTab == SigTab.SIGNATURE) R.string.fill_draw_signature
                            else R.string.fill_draw_initials
                        )
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        onClick = { pageIndex = (pageIndex - 1).coerceAtLeast(0) },
                        enabled = pageIndex > 0
                    ) { Text("←") }
                    Text(
                        stringResource(R.string.fill_page_of, pageIndex + 1, pageCount),
                        style = MaterialTheme.typography.bodySmall
                    )
                    TextButton(
                        onClick = { pageIndex = (pageIndex + 1).coerceAtMost(pageCount - 1) },
                        enabled = pageIndex < pageCount - 1
                    ) { Text("→") }
                }

                Text(
                    "${stringResource(R.string.fill_size)} ${(pendingWidth * 100).roundToInt()}%",
                    style = MaterialTheme.typography.bodySmall
                )
                Slider(
                    value = pendingWidth,
                    onValueChange = { pendingWidth = it },
                    valueRange = 0.10f..0.80f,
                    enabled = !running
                )

                PlacementSurface(
                    uri = uri!!,
                    pageIndex = pageIndex,
                    placements = placements.filter { it.pageIndex == pageIndex },
                    pendingWidth = pendingWidth,
                    hasStroke = !currentPath.isEmpty(),
                    onPlace = { nx, ny ->
                        // 优先用刚画的；没有就用已保存的
                        val png = pathToPng(currentPath) ?: currentSaved
                        if (png != null) {
                            placements = placements + SignEngine.Placement(
                                pageIndex = pageIndex,
                                x = nx,
                                y = ny,
                                widthRatio = pendingWidth,
                                pngBytes = png
                            )
                        }
                    }
                )

                if (placements.any { it.pageIndex == pageIndex }) {
                    TextButton(onClick = {
                        placements = placements.filterNot { it.pageIndex == pageIndex }
                    }) { Text(stringResource(R.string.fill_reset_page)) }
                }
            }

            // ---------------- 保存 ----------------
            val hasWork = fieldValues.any { it.value.isNotBlank() } ||
                fieldChecks.any { it.value } ||
                placements.isNotEmpty() ||
                !sigPath.isEmpty() || !initPath.isEmpty()

            Button(
                onClick = {
                    val u = uri ?: return@Button
                    running = true
                    error = null
                    savedUri = null

                    // 有没放置的新笔迹，顺手存起来供下次复用
                    val freshPng = pathToPng(currentPath)
                    val tabAtSave = activeTab

                    scope.launch {
                        try {
                            if (freshPng != null) {
                                withContext(Dispatchers.IO) {
                                    SignatureStore.save(ctx, tabAtSave.kind, freshPng)
                                }
                                if (tabAtSave == SigTab.SIGNATURE) savedSig = freshPng
                                else savedInit = freshPng
                            }

                            val outFile = File(ctx.cacheDir, "out").apply { mkdirs() }
                                .resolve("signed_${System.currentTimeMillis()}.pdf")

                            val formValues = buildList {
                                // 不能用 forEach { (k, v) -> }：SnapshotStateMap 上
                                // component1/component2 有多个候选，编译器无法消歧。
                                for (e in fieldValues.entries) {
                                    if (e.value.isNotBlank()) {
                                        add(SignEngine.FormValue(e.key, e.value))
                                    }
                                }
                                for (e in fieldChecks.entries) {
                                    if (e.value) {
                                        add(SignEngine.FormValue(e.key, "", checked = true))
                                    }
                                }
                            }

                            val pages = withContext(Dispatchers.IO) {
                                SignEngine.apply(ctx, u, formValues, placements, outFile)
                            }

                            val displayName = OutputStore.uniqueName(name, "signed")
                            val saved = withContext(Dispatchers.IO) {
                                OutputStore.save(ctx, outFile, displayName)
                            }
                            savedUri = saved.uri.toString()

                            app.db.tasks().upsert(
                                TaskEntity(
                                    id = UUID.randomUUID().toString(),
                                    type = TaskType.FILL,
                                    outputUri = saved.uri.toString(),
                                    displayName = displayName,
                                    inputBytes = UriFiles.sizeOf(ctx, u).coerceAtLeast(0),
                                    outputBytes = outFile.length(),
                                    pageCount = pages,
                                    status = TaskStatus.DONE,
                                    note = "${formValues.size} fields · ${placements.size} stamps",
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
                enabled = uri != null && !running && hasWork,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(if (running) R.string.fill_running else R.string.fill_action))
            }

            if (!hasWork && uri != null) {
                Text(
                    stringResource(R.string.fill_nothing_to_do),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            savedUri?.let { s ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            stringResource(
                                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q)
                                    R.string.result_saved_to else R.string.result_saved_to_legacy
                            ),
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

@Composable
private fun FileCard(
    uri: Uri?,
    name: String,
    pages: Int,
    running: Boolean,
    onPick: () -> Unit
) {
    val ctx = LocalContext.current
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            if (uri == null) {
                Text(stringResource(R.string.pick_pdf))
            } else {
                Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 2)
                Text(
                    stringResource(
                        R.string.file_meta,
                        UriFiles.humanBytes(UriFiles.sizeOf(ctx, uri)),
                        pages
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(
                onClick = onPick,
                enabled = !running,
                modifier = Modifier.padding(top = 10.dp)
            ) {
                Text(stringResource(if (uri == null) R.string.pick_pdf else R.string.pick_another))
            }
        }
    }
}

/**
 * 笔迹转透明底 PNG。
 *
 * 关键：Compose 的 Path 不能直接交给 android.graphics.Canvas，
 * 所以采集阶段就用 android.graphics.Path，这里直接画进 Bitmap。
 * 白底会被 SignEngine.strokesToPng 去掉，只留笔迹。
 */
private fun pathToPng(path: android.graphics.Path): ByteArray? {
    val b = android.graphics.RectF()
    path.computeBounds(b, true)
    if (b.width() < 2f || b.height() < 2f) return null

    val pad = 14f
    val w = (b.width() + pad * 2).roundToInt().coerceIn(1, 4096)
    val h = (b.height() + pad * 2).roundToInt().coerceIn(1, 4096)

    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(android.graphics.Color.WHITE)

    val paint = Paint().apply {
        color = android.graphics.Color.BLACK
        strokeWidth = 6f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        isAntiAlias = true
    }
    canvas.translate(pad - b.left, pad - b.top)
    canvas.drawPath(path, paint)

    // 白底转透明，只留黑色笔迹
    val png = SignEngine.strokesToPng(bmp)
    bmp.recycle()
    return png
}

@Composable
private fun SignaturePad(
    path: android.graphics.Path,
    version: Int,
    label: String,
    enabled: Boolean,
    onAppend: (x: Float, y: Float, move: Boolean) -> Unit
) {
    val composePath = remember(path, version) { path.asComposePath() }
    val empty = remember(path, version) { path.isEmpty() }

    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(2.4f)
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center
    ) {
        ComposeCanvas(
            Modifier
                .fillMaxSize()
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectDragGestures(
                        onDragStart = { off -> onAppend(off.x, off.y, true) },
                        onDrag = { change, _ ->
                            change.consume()
                            onAppend(change.position.x, change.position.y, false)
                        }
                    )
                }
        ) {
            drawPath(
                path = composePath,
                color = Color.Black,
                style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
        if (empty) {
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PlacementSurface(
    uri: Uri,
    pageIndex: Int,
    placements: List<SignEngine.Placement>,
    pendingWidth: Float,
    hasStroke: Boolean,
    onPlace: (Float, Float) -> Unit
) {
    val ctx = LocalContext.current
    var bmp by remember(uri, pageIndex) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(uri, pageIndex) {
        bmp = PdfThumbs.render(ctx, uri, pageIndex, 900)
    }

    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(0.72f)
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
    ) {
        bmp?.let {
            Image(
                it.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }

        // 已放置的标记：用半透明框标出位置，方便用户确认
        with(androidx.compose.ui.platform.LocalDensity.current) {
            placements.forEach { p ->
                Box(
                    Modifier
                        .offset {
                            IntOffset(
                                (p.x * size.width).roundToInt(),
                                (p.y * size.height).roundToInt()
                            )
                        }
                        .size(
                            (p.widthRatio * size.width).toDp(),
                            (p.widthRatio * size.width * 0.4f).toDp()
                        )
                        .background(
                            Color(0x332F6BFF),
                            RoundedCornerShape(3.dp)
                        )
                )
            }
        }

        // 点击层放最上面，避免被标记挡住点击
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(hasStroke, placements.size) {
                    detectTapGestures { off ->
                        val nx = (off.x / size.width).coerceIn(0f, 1f)
                        val ny = (off.y / size.height).coerceIn(0f, 1f)
                        onPlace(nx, ny)
                    }
                }
        )
    }
}
