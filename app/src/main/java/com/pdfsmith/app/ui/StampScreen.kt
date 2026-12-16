package com.pdfsmith.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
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
import com.pdfsmith.app.engine.PdfCompressor
import com.pdfsmith.app.engine.StampEngine
import com.pdfsmith.app.engine.UriFiles
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StampScreen() {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as PdfSmithApp
    val scope = rememberCoroutineScope()

    var uri by remember { mutableStateOf<Uri?>(null) }
    var name by remember { mutableStateOf("") }
    var pageCount by remember { mutableStateOf(0) }

    var watermarkMode by remember { mutableStateOf(true) }

    // 水印参数
    var wmText by remember { mutableStateOf("CONFIDENTIAL") }
    var wmSize by remember { mutableStateOf(0.08f) }
    var wmOpacity by remember { mutableStateOf(0.18f) }
    var wmAngle by remember { mutableStateOf(45f) }
    var wmTiled by remember { mutableStateOf(false) }
    var wmColorIndex by remember { mutableStateOf(0) }

    // 页码参数
    var pnFormatIndex by remember { mutableStateOf(1) }
    var pnPosition by remember { mutableStateOf(StampEngine.Position.BOTTOM_CENTER) }
    var pnSkipFirst by remember { mutableStateOf(true) }
    var pnStartFrom by remember { mutableStateOf("1") }

    var running by remember { mutableStateOf(false) }
    var savedUri by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    val colors = listOf(
        Color.Gray, Color.Red, Color.Blue, Color.Black
    )
    val colorNames = listOf("Gray", "Red", "Blue", "Black")

    val formats = listOf("{n}", "{n} / {total}", "Page {n}", "Page {n} of {total}")

    val latinOk = remember(wmText) { StampEngine.supportsText(wmText) }

    fun adopt(picked: Uri) {
        uri = picked
        name = UriFiles.displayName(ctx, picked)
        savedUri = null
        error = null
        message = null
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

    Scaffold(topBar = { ToolTopBar(stringResource(R.string.tool_watermark)) }) { pad ->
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

            // 模式切换
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = watermarkMode,
                    onClick = { watermarkMode = true },
                    enabled = !running,
                    label = { Text(stringResource(R.string.tool_watermark)) }
                )
                FilterChip(
                    selected = !watermarkMode,
                    onClick = { watermarkMode = false },
                    enabled = !running,
                    label = { Text(stringResource(R.string.tool_pagenum)) }
                )
            }

            HorizontalDivider()

            if (watermarkMode) {
                // ---------------- 水印 ----------------
                OutlinedTextField(
                    value = wmText,
                    onValueChange = { wmText = it },
                    label = { Text(stringResource(R.string.wm_text_label)) },
                    singleLine = true,
                    enabled = uri != null && !running,
                    isError = !latinOk,
                    modifier = Modifier.fillMaxWidth()
                )
                if (!latinOk) {
                    Text(
                        stringResource(R.string.wm_latin_only),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Text(
                    "${stringResource(R.string.wm_size)} ${(wmSize * 100).roundToInt()}%",
                    style = MaterialTheme.typography.bodySmall
                )
                Slider(
                    value = wmSize,
                    onValueChange = { wmSize = it },
                    valueRange = 0.03f..0.20f,
                    enabled = !running
                )

                Text(
                    "${stringResource(R.string.wm_opacity)} ${(wmOpacity * 100).roundToInt()}%",
                    style = MaterialTheme.typography.bodySmall
                )
                Slider(
                    value = wmOpacity,
                    onValueChange = { wmOpacity = it },
                    valueRange = 0.05f..0.60f,
                    enabled = !running
                )

                Text(
                    "${stringResource(R.string.wm_rotation)} ${wmAngle.roundToInt()}°",
                    style = MaterialTheme.typography.bodySmall
                )
                Slider(
                    value = wmAngle,
                    onValueChange = { wmAngle = it },
                    valueRange = 0f..90f,
                    enabled = !running
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = wmTiled,
                        onCheckedChange = { wmTiled = it },
                        enabled = !running
                    )
                    Text(stringResource(R.string.wm_tiled),
                        style = MaterialTheme.typography.bodyMedium)
                }

                Text(stringResource(R.string.wm_color), style = MaterialTheme.typography.bodySmall)
                // 色块 + 文字标签一起给：纯色块在深色主题下看不清选中态
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    colorNames.forEachIndexed { i, n ->
                        FilterChip(
                            selected = wmColorIndex == i,
                            onClick = { wmColorIndex = i },
                            enabled = !running,
                            leadingIcon = {
                                Box(Modifier.size(14.dp).background(colors[i], CircleShape))
                            },
                            label = { Text(n) }
                        )
                    }
                }
            } else {
                // ---------------- 页码 ----------------
                Text(stringResource(R.string.pn_format), style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    formats.forEachIndexed { i, f ->
                        FilterChip(
                            selected = pnFormatIndex == i,
                            onClick = { pnFormatIndex = i },
                            enabled = !running,
                            label = { Text(f.replace("{total}", "12").replace("{n}", "1")) }
                        )
                    }
                }

                Text(stringResource(R.string.pn_position), style = MaterialTheme.typography.titleSmall)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StampEngine.Position.values().forEach { p ->
                        FilterChip(
                            selected = pnPosition == p,
                            onClick = { pnPosition = p },
                            enabled = !running,
                            label = {
                                Text(
                                    stringResource(
                                        when (p) {
                                            StampEngine.Position.BOTTOM_CENTER -> R.string.pn_pos_bottom_center
                                            StampEngine.Position.BOTTOM_RIGHT -> R.string.pn_pos_bottom_right
                                            StampEngine.Position.TOP_CENTER -> R.string.pn_pos_top_center
                                            StampEngine.Position.TOP_RIGHT -> R.string.pn_pos_top_right
                                        }
                                    )
                                )
                            }
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = pnSkipFirst,
                        onCheckedChange = { pnSkipFirst = it },
                        enabled = !running
                    )
                    Text(stringResource(R.string.pn_skip_first),
                        style = MaterialTheme.typography.bodyMedium)
                }

                OutlinedTextField(
                    value = pnStartFrom,
                    onValueChange = { v -> pnStartFrom = v.filter { it.isDigit() }.take(3) },
                    label = { Text(stringResource(R.string.pn_start_from)) },
                    singleLine = true,
                    enabled = !running,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // 执行
            Button(
                onClick = {
                    val u = uri ?: return@Button
                    running = true
                    error = null
                    message = null
                    savedUri = null

                    scope.launch {
                        try {
                            val outFile = File(ctx.cacheDir, "out").apply { mkdirs() }
                                .resolve("stamped_${System.currentTimeMillis()}.pdf")

                            val result = withContext(Dispatchers.IO) {
                                if (watermarkMode) {
                                    StampEngine.addWatermark(
                                        ctx, u,
                                        StampEngine.WatermarkOptions(
                                            text = wmText,
                                            opacity = wmOpacity,
                                            sizeRatio = wmSize,
                                            rotationDeg = wmAngle,
                                            color = colors[wmColorIndex].toArgb(),
                                            tiled = wmTiled
                                        ),
                                        outFile
                                    )
                                } else {
                                    StampEngine.addPageNumbers(
                                        ctx, u,
                                        StampEngine.PageNumberOptions(
                                            format = formats[pnFormatIndex],
                                            position = pnPosition,
                                            startFrom = pnStartFrom.toIntOrNull() ?: 1,
                                            skipFirstPage = pnSkipFirst
                                        ),
                                        outFile
                                    )
                                }
                            }

                            val displayName = OutputStore.uniqueName(
                                name, if (watermarkMode) "watermark" else "numbered"
                            )
                            val saved = withContext(Dispatchers.IO) {
                                OutputStore.save(ctx, result.file, displayName)
                            }
                            savedUri = saved.uri.toString()
                            message = ctx.getString(
                                if (watermarkMode) R.string.wm_done else R.string.pn_done,
                                result.pageCount
                            )

                            app.db.tasks().upsert(
                                TaskEntity(
                                    id = UUID.randomUUID().toString(),
                                    type = TaskType.STAMP,
                                    outputUri = saved.uri.toString(),
                                    displayName = displayName,
                                    inputBytes = UriFiles.sizeOf(ctx, u).coerceAtLeast(0),
                                    outputBytes = result.file.length(),
                                    pageCount = result.pageCount,
                                    status = TaskStatus.DONE,
                                    note = if (watermarkMode) "watermark" else "page numbers",
                                    createdAt = System.currentTimeMillis(),
                                    finishedAt = System.currentTimeMillis()
                                )
                            )
                            result.file.delete()
                        } catch (t: Throwable) {
                            error = t.message ?: t::class.java.simpleName
                        } finally {
                            running = false
                        }
                    }
                },
                enabled = uri != null && !running &&
                    (!watermarkMode || (wmText.isNotBlank() && latinOk)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    stringResource(
                        when {
                            running -> if (watermarkMode) R.string.wm_running else R.string.pn_running
                            watermarkMode -> R.string.wm_action
                            else -> R.string.pn_action
                        }
                    )
                )
            }

            message?.let {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            savedUri?.let { s ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            stringResource(R.string.result_saved_to),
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

