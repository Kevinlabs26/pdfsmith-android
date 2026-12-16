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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pdfsmith.app.PdfSmithApp
import com.pdfsmith.app.R
import com.pdfsmith.app.data.TaskEntity
import com.pdfsmith.app.data.TaskStatus
import com.pdfsmith.app.data.TaskType
import com.pdfsmith.app.engine.OutputStore
import com.pdfsmith.app.engine.PdfCompressor
import com.pdfsmith.app.engine.StampEngine
import com.pdfsmith.app.engine.UriFiles
import com.pdfsmith.app.ui.components.FilePickCard
import com.pdfsmith.app.ui.components.NoticeCard
import com.pdfsmith.app.ui.components.NoticeTone
import com.pdfsmith.app.ui.components.ResultCard
import com.pdfsmith.app.ui.components.SectionHeader
import com.pdfsmith.app.ui.components.ToolTopBar
import com.pdfsmith.app.ui.theme.Radii
import com.pdfsmith.app.ui.theme.Space
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun StampScreen() {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as PdfSmithApp
    val scope = rememberCoroutineScope()

    var uri by remember { mutableStateOf<Uri?>(null) }
    var name by remember { mutableStateOf("") }
    var pageCount by remember { mutableStateOf(0) }

    var watermarkMode by remember { mutableStateOf(true) }

    var wmText by remember { mutableStateOf("CONFIDENTIAL") }
    var wmSize by remember { mutableStateOf(0.08f) }
    var wmOpacity by remember { mutableStateOf(0.18f) }
    var wmAngle by remember { mutableStateOf(45f) }
    var wmTiled by remember { mutableStateOf(false) }
    var wmColorIndex by remember { mutableStateOf(0) }

    var pnFormatIndex by remember { mutableStateOf(1) }
    var pnPosition by remember { mutableStateOf(StampEngine.Position.BOTTOM_CENTER) }
    var pnSkipFirst by remember { mutableStateOf(true) }
    var pnStartFrom by remember { mutableStateOf("1") }

    var running by remember { mutableStateOf(false) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    val colors = listOf(Color(0xFF6B7280), Color(0xFFB3261E), Color(0xFF2557D6), Color(0xFF14161A))
    val colorNames = listOf("Gray", "Red", "Blue", "Ink")
    val formats = listOf("{n}", "{n} / {total}", "Page {n}", "Page {n} of {total}")

    val latinOk = remember(wmText) { StampEngine.supportsText(wmText) }

    fun adopt(picked: Uri) {
        uri = picked
        name = UriFiles.displayName(ctx, picked)
        savedUri = null; error = null; message = null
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

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { ToolTopBar(stringResource(R.string.tool_watermark)) }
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

            // 模式
            Row(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                SegTab(
                    label = stringResource(R.string.tool_watermark),
                    selected = watermarkMode,
                    enabled = !running,
                    modifier = Modifier.weight(1f)
                ) { watermarkMode = true }
                SegTab(
                    label = stringResource(R.string.tool_pagenum),
                    selected = !watermarkMode,
                    enabled = !running,
                    modifier = Modifier.weight(1f)
                ) { watermarkMode = false }
            }

            if (watermarkMode) {
                OutlinedTextField(
                    value = wmText,
                    onValueChange = { wmText = it },
                    label = { Text(stringResource(R.string.wm_text_label)) },
                    singleLine = true,
                    enabled = uri != null && !running,
                    isError = !latinOk,
                    shape = RoundedCornerShape(Radii.sm),
                    modifier = Modifier.fillMaxWidth()
                )
                if (!latinOk) {
                    Text(
                        stringResource(R.string.wm_latin_only),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                SliderRow(
                    label = stringResource(R.string.wm_size),
                    value = "${(wmSize * 100).roundToInt()}%"
                ) {
                    Slider(
                        value = wmSize,
                        onValueChange = { wmSize = it },
                        valueRange = 0.03f..0.20f,
                        enabled = !running
                    )
                }

                SliderRow(
                    label = stringResource(R.string.wm_opacity),
                    value = "${(wmOpacity * 100).roundToInt()}%"
                ) {
                    Slider(
                        value = wmOpacity,
                        onValueChange = { wmOpacity = it },
                        valueRange = 0.05f..0.60f,
                        enabled = !running
                    )
                }

                SliderRow(
                    label = stringResource(R.string.wm_rotation),
                    value = "${wmAngle.roundToInt()}°"
                ) {
                    Slider(
                        value = wmAngle,
                        onValueChange = { wmAngle = it },
                        valueRange = 0f..90f,
                        enabled = !running
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = wmTiled,
                        onCheckedChange = { wmTiled = it },
                        enabled = !running
                    )
                    Text(
                        stringResource(R.string.wm_tiled),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                SectionHeader(stringResource(R.string.wm_color))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    colorNames.forEachIndexed { i, n ->
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(Radii.xs))
                                .background(
                                    if (wmColorIndex == i) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surface
                                )
                                .border(
                                    1.dp,
                                    if (wmColorIndex == i) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant,
                                    RoundedCornerShape(Radii.xs)
                                )
                                .clickable(enabled = !running) { wmColorIndex = i }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier
                                    .size(11.dp)
                                    .clip(CircleShape)
                                    .background(colors[i])
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                n,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (wmColorIndex == i)
                                    MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            } else {
                SectionHeader(stringResource(R.string.pn_format))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    formats.forEachIndexed { i, f ->
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(Radii.xs))
                                .background(
                                    if (pnFormatIndex == i) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surface
                                )
                                .border(
                                    1.dp,
                                    if (pnFormatIndex == i) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant,
                                    RoundedCornerShape(Radii.xs)
                                )
                                .clickable(enabled = !running) { pnFormatIndex = i }
                                .padding(horizontal = 7.dp, vertical = 6.dp)
                        ) {
                            Text(
                                f.replace("{total}", "12").replace("{n}", "1"),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (pnFormatIndex == i)
                                    MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                SectionHeader(stringResource(R.string.pn_position))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StampEngine.Position.values().forEach { p ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(Radii.xs))
                                .background(
                                    if (pnPosition == p) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surface
                                )
                                .clickable(enabled = !running) { pnPosition = p }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                stringResource(
                                    when (p) {
                                        StampEngine.Position.BOTTOM_CENTER -> R.string.pn_pos_bottom_center
                                        StampEngine.Position.BOTTOM_RIGHT -> R.string.pn_pos_bottom_right
                                        StampEngine.Position.TOP_CENTER -> R.string.pn_pos_top_center
                                        StampEngine.Position.TOP_RIGHT -> R.string.pn_pos_top_right
                                    }
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (pnPosition == p)
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = pnSkipFirst,
                        onCheckedChange = { pnSkipFirst = it },
                        enabled = !running
                    )
                    Text(
                        stringResource(R.string.pn_skip_first),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                OutlinedTextField(
                    value = pnStartFrom,
                    onValueChange = { v -> pnStartFrom = v.filter { it.isDigit() }.take(3) },
                    label = { Text(stringResource(R.string.pn_start_from)) },
                    singleLine = true,
                    enabled = !running,
                    shape = RoundedCornerShape(Radii.sm),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Button(
                onClick = {
                    val u = uri ?: return@Button
                    running = true; error = null; message = null; savedUri = null
                    scope.launch {
                        try {
                            val outFile = File(ctx.cacheDir, "out").apply { mkdirs() }
                                .resolve("stamped_${System.currentTimeMillis()}.pdf")
                            val result = withContext(Dispatchers.IO) {
                                if (watermarkMode) StampEngine.addWatermark(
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
                                ) else StampEngine.addPageNumbers(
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
                            val displayName = OutputStore.uniqueName(
                                name, if (watermarkMode) "watermark" else "numbered"
                            )
                            val saved = withContext(Dispatchers.IO) {
                                OutputStore.save(ctx, result.file, displayName)
                            }
                            savedUri = saved.uri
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
                shape = RoundedCornerShape(Radii.sm),
                contentPadding = PaddingValues(vertical = 14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    stringResource(
                        when {
                            running -> if (watermarkMode) R.string.wm_running else R.string.pn_running
                            watermarkMode -> R.string.wm_action
                            else -> R.string.pn_action
                        }
                    ),
                    style = MaterialTheme.typography.titleMedium
                )
            }

            if (savedUri != null || error != null) {
                ResultCard(savedUri, name, error, summary = message)
            }
            Spacer(Modifier.height(Space.xl))
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: String,
    content: @Composable () -> Unit
) {
    Column {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                value,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        content()
    }
}

@Composable
private fun SegTab(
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
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) scheme.onPrimary else scheme.onSurface
        )
    }
}
