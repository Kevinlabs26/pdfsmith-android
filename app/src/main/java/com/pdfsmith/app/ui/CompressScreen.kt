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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.getWorkInfoByIdFlow
import androidx.work.workDataOf
import com.pdfsmith.app.R
import com.pdfsmith.app.engine.PdfCompressor
import com.pdfsmith.app.engine.UriFiles
import com.pdfsmith.app.ui.components.AppCard
import com.pdfsmith.app.ui.components.DetailRow
import com.pdfsmith.app.ui.components.IconBadge
import com.pdfsmith.app.ui.components.NoticeCard
import com.pdfsmith.app.ui.components.NoticeTone
import com.pdfsmith.app.ui.components.SectionHeader
import com.pdfsmith.app.ui.theme.Radii
import com.pdfsmith.app.ui.theme.Space
import com.pdfsmith.app.ui.theme.ToolAccent
import com.pdfsmith.app.work.CompressWorker
import com.pdfsmith.app.work.CompressWorker.Companion.KEY_ALREADY_OPTIMAL
import com.pdfsmith.app.work.CompressWorker.Companion.KEY_MET_TARGET
import com.pdfsmith.app.work.CompressWorker.Companion.KEY_NAME
import com.pdfsmith.app.work.CompressWorker.Companion.KEY_OUT_BYTES
import com.pdfsmith.app.work.CompressWorker.Companion.KEY_OUT_NAME
import com.pdfsmith.app.work.CompressWorker.Companion.KEY_OUT_PAGES
import com.pdfsmith.app.work.CompressWorker.Companion.KEY_OUT_URI
import com.pdfsmith.app.work.CompressWorker.Companion.KEY_PROGRESS
import com.pdfsmith.app.work.CompressWorker.Companion.KEY_SRC
import com.pdfsmith.app.work.CompressWorker.Companion.KEY_TARGET
import com.pdfsmith.app.work.CompressWorker.Companion.KEY_TIER
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class Target(val label: String?, val bytes: Long?)

private val PRESETS = listOf(
    Target(null, null),
    Target("500 KB", 500_000L),
    Target("1 MB", 1_000_000L),
    Target("2 MB", 2_000_000L),
    Target("5 MB", 5_000_000L),
    Target("10 MB", 10_000_000L)
)

private data class Outcome(
    val uri: String,
    val name: String,
    val bytes: Long,
    val pages: Int,
    val metTarget: Boolean?,
    val alreadyOptimal: Boolean
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompressScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val nav = androidx.navigation.compose.rememberNavController()

    var uri by remember { mutableStateOf<Uri?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var srcBytes by rememberSaveable { mutableStateOf(-1L) }
    var pages by rememberSaveable { mutableStateOf(0) }

    var tier by rememberSaveable { mutableStateOf(PdfCompressor.Tier.BALANCED.name) }
    var targetIndex by rememberSaveable { mutableStateOf(0) }
    var customText by rememberSaveable { mutableStateOf("") }

    var estimating by remember { mutableStateOf(false) }
    var estimate by remember { mutableStateOf<PdfCompressor.Estimate?>(null) }

    var running by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    var outcome by remember { mutableStateOf<Outcome?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    val selectedTier = PdfCompressor.Tier.valueOf(tier)
    val selectedPreset = PRESETS.getOrElse(targetIndex) { PRESETS.first() }

    val customBytes: Long? = remember(customText) {
        val v = customText.trim().toDoubleOrNull() ?: return@remember null
        (v * 1_000_000).toLong()
    }
    val targetBytes: Long? = when {
        selectedPreset.label == null && customText.isBlank() -> null
        customBytes != null -> customBytes.coerceIn(
            PdfCompressor.MIN_TARGET_BYTES, PdfCompressor.MAX_TARGET_BYTES
        )
        else -> selectedPreset.bytes
    }
    val targetInvalid = customText.isNotBlank() && customBytes == null

    fun adopt(picked: Uri) {
        uri = picked
        name = UriFiles.displayName(ctx, picked)
        srcBytes = UriFiles.sizeOf(ctx, picked)
        outcome = null
        error = null
        estimate = null
        scope.launch {
            pages = withContext(Dispatchers.IO) { PdfCompressor.pageCount(ctx, picked) }
        }
    }

    LaunchedEffect(Unit) {
        IncomingShare.take().firstOrNull()?.let { adopt(it) }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked != null) {
            runCatching {
                ctx.contentResolver.takePersistableUriPermission(
                    picked, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            adopt(picked)
        }
    }

    LaunchedEffect(uri, tier, targetBytes) {
        val u = uri ?: return@LaunchedEffect
        estimating = true
        estimate = withContext(Dispatchers.IO) {
            PdfCompressor.estimate(ctx, u, PdfCompressor.Tier.valueOf(tier), targetBytes)
        }
        estimating = false
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tool_compress)) },
                navigationIcon = {
                    IconButton(onClick = { IncomingShare.goHome() }) {
                        Icon(Icons.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { pad ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Space.md),
            verticalArrangement = Arrangement.spacedBy(Space.sm)
        ) {
            // ---------- 文件选择 ----------
            FilePickCard(
                uri = uri,
                name = name,
                meta = if (uri != null)
                    stringResource(R.string.file_meta, UriFiles.humanBytes(srcBytes), pages)
                else null,
                enabled = !running
            ) { picker.launch(arrayOf("application/pdf")) }

            // ---------- 质量 ----------
            SectionHeader(stringResource(R.string.compress_quality))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                listOf(
                    PdfCompressor.Tier.HIGH,
                    PdfCompressor.Tier.BALANCED,
                    PdfCompressor.Tier.SMALL
                ).forEach { t ->
                    SelectableChip(
                        label = t.label,
                        selected = tier == t.name,
                        enabled = !running,
                        modifier = Modifier.weight(1f)
                    ) { tier = t.name }
                }
            }
            Text(
                when (selectedTier) {
                    PdfCompressor.Tier.HIGH -> stringResource(R.string.quality_high_hint)
                    PdfCompressor.Tier.BALANCED -> stringResource(R.string.quality_balanced_hint)
                    else -> stringResource(R.string.quality_small_hint)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // ---------- 体积上限 ----------
            Spacer(Modifier.height(Space.xxs))
            SectionHeader(stringResource(R.string.compress_max_size))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.xxs)) {
                PRESETS.forEachIndexed { i, p ->
                    SelectableChip(
                        label = p.label ?: stringResource(R.string.compress_size_none),
                        selected = targetIndex == i,
                        enabled = !running,
                        modifier = Modifier.weight(1f),
                        compact = true
                    ) { targetIndex = i; customText = "" }
                }
            }

            OutlinedTextField(
                value = customText,
                onValueChange = { customText = it; if (it.isNotBlank()) targetIndex = -1 },
                label = { Text("${stringResource(R.string.compress_size_custom)} (MB)") },
                singleLine = true,
                isError = targetInvalid,
                enabled = !running && uri != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(Radii.sm),
                modifier = Modifier.fillMaxWidth()
            )
            if (targetInvalid) {
                Text(
                    stringResource(
                        R.string.compress_size_error,
                        UriFiles.humanBytes(PdfCompressor.MIN_TARGET_BYTES),
                        UriFiles.humanBytes(PdfCompressor.MAX_TARGET_BYTES)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            } else {
                Text(
                    stringResource(R.string.compress_lower_quality_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            NoticeCard(
                title = "Lossy",
                body = stringResource(R.string.compress_lossy_warning),
                tone = NoticeTone.Info
            )

            // ---------- 预估 ----------
            when {
                estimating -> {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = Space.xs),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(Space.xs))
                        Text(
                            stringResource(R.string.estimate_running),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                estimate != null -> EstimateCard(estimate!!, srcBytes, targetBytes)
            }

            // ---------- 主按钮 ----------
            Spacer(Modifier.height(Space.xxs))
            Button(
                onClick = {
                    val u = uri ?: return@Button
                    running = true
                    error = null
                    outcome = null
                    progress = 0f

                    val request = OneTimeWorkRequestBuilder<CompressWorker>()
                        .setInputData(
                            workDataOf(
                                KEY_SRC to u.toString(),
                                KEY_NAME to name,
                                KEY_TIER to tier,
                                KEY_TARGET to (targetBytes ?: -1L)
                            )
                        )
                        .addTag("compress")
                        .build()

                    val wm = WorkManager.getInstance(ctx)
                    wm.enqueue(request)

                    scope.launch {
                        wm.getWorkInfoByIdFlow(request.id).collect { info ->
                            if (info == null) return@collect
                            progress = info.progress.getFloat(KEY_PROGRESS, 0f)
                            when (info.state) {
                                WorkInfo.State.SUCCEEDED -> {
                                    running = false
                                    outcome = Outcome(
                                        uri = info.outputData.getString(KEY_OUT_URI).orEmpty(),
                                        name = info.outputData.getString(KEY_OUT_NAME).orEmpty(),
                                        bytes = info.outputData.getLong(KEY_OUT_BYTES, 0L),
                                        pages = info.outputData.getInt(KEY_OUT_PAGES, 0),
                                        metTarget = if (info.outputData.hasKeyWithValueOfType(
                                                KEY_MET_TARGET, Boolean::class.java
                                            )
                                        ) info.outputData.getBoolean(KEY_MET_TARGET, false) else null,
                                        alreadyOptimal = info.outputData.getBoolean(
                                            KEY_ALREADY_OPTIMAL, false
                                        )
                                    )
                                }
                                WorkInfo.State.FAILED, WorkInfo.State.CANCELLED -> {
                                    running = false
                                    error = info.outputData.getString("error")
                                        ?: ctx.getString(R.string.error_body)
                                }
                                else -> Unit
                            }
                        }
                    }
                },
                enabled = uri != null && !running && !targetInvalid && !estimating,
                shape = RoundedCornerShape(Radii.sm),
                contentPadding = PaddingValues(vertical = 14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    stringResource(
                        if (running) R.string.compress_running else R.string.compress_action
                    ),
                    style = MaterialTheme.typography.titleMedium
                )
            }

            if (running) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(3.dp)),
                )
                Text(
                    stringResource(
                        R.string.progress_page,
                        (progress * pages).toInt().coerceIn(1, pages.coerceAtLeast(1)),
                        pages.coerceAtLeast(1)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // ---------- 结果 ----------
            outcome?.let { o ->
                ResultBlock(
                    outcome = o,
                    targetBytes = targetBytes,
                    srcBytes = srcBytes,
                    onTrySmaller = { tier = PdfCompressor.Tier.SMALL.name; outcome = null }
                )
            }

            error?.let {
                NoticeCard(
                    title = stringResource(R.string.error_title),
                    body = it,
                    tone = NoticeTone.Danger
                )
            }

            Spacer(Modifier.height(Space.xl))
        }
    }
}

@Composable
private fun EstimateCard(
    e: PdfCompressor.Estimate,
    srcBytes: Long,
    targetBytes: Long?
) {
    AppCard(containerColor = MaterialTheme.colorScheme.primaryContainer, border = false) {
        Text(
            stringResource(R.string.estimate_label).uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "${UriFiles.humanBytes(srcBytes)} → ~${UriFiles.humanBytes(e.estimatedBytes)}",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
        Spacer(Modifier.height(2.dp))
        Text(
            stringResource(R.string.estimate_reduction, e.reductionPercent) +
                "  ·  " + stringResource(R.string.estimate_detail, e.sampledPages, e.totalPages),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
        )
        if (targetBytes != null) {
            Spacer(Modifier.height(6.dp))
            val willFit = e.estimatedBytes <= targetBytes
            Text(
                if (willFit) "Will fit under ${UriFiles.humanBytes(targetBytes)}"
                else "May exceed ${UriFiles.humanBytes(targetBytes)}",
                style = MaterialTheme.typography.labelMedium,
                color = if (willFit) ToolAccent.Teal else MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
private fun ResultBlock(
    outcome: Outcome,
    targetBytes: Long?,
    srcBytes: Long,
    onTrySmaller: () -> Unit
) {
    val ctx = LocalContext.current
    AppCard(border = false, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Rounded.Check, ToolAccent.Teal, size = 34)
            Spacer(Modifier.width(Space.xs))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.result_title),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    stringResource(
                        R.string.result_size_change,
                        UriFiles.humanBytes(srcBytes),
                        UriFiles.humanBytes(outcome.bytes)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(Space.sm))
        DetailRow(stringResource(R.string.result_detail, "", outcome.pages).trim(' ', '·'), outcome.name)
        DetailRow("Pages", "${outcome.pages}")

        Spacer(Modifier.height(Space.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
            Button(
                onClick = {
                    runCatching {
                        ctx.startActivity(
                            com.pdfsmith.app.engine.OutputStore.shareIntent(
                                Uri.parse(outcome.uri), outcome.name
                            )
                        )
                    }
                },
                shape = RoundedCornerShape(Radii.sm),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Share, null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_share))
            }
            Button(
                onClick = {
                    runCatching {
                        ctx.startActivity(
                            com.pdfsmith.app.engine.OutputStore.openIntent(Uri.parse(outcome.uri))
                        )
                    }
                },
                shape = RoundedCornerShape(Radii.sm),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.OpenInNew, null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_open))
            }
        }

        if (outcome.metTarget == false && targetBytes != null) {
            Spacer(Modifier.height(Space.sm))
            NoticeCard(
                title = stringResource(R.string.result_over_limit, UriFiles.humanBytes(targetBytes)),
                body = stringResource(R.string.result_over_limit_hint),
                tone = NoticeTone.Warning
            )
            Spacer(Modifier.height(Space.xs))
            Button(
                onClick = onTrySmaller,
                shape = RoundedCornerShape(Radii.sm),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.result_try_smaller))
            }
        }

        if (outcome.alreadyOptimal) {
            Spacer(Modifier.height(Space.sm))
            NoticeCard(
                title = stringResource(R.string.result_already_optimal),
                body = stringResource(R.string.result_already_optimal_hint),
                tone = NoticeTone.Info
            )
        }
    }
}

/** 文件选择卡片，全应用复用 */
@Composable
fun FilePickCard(
    uri: Uri?,
    name: String,
    meta: String?,
    enabled: Boolean,
    onPick: () -> Unit
) {
    AppCard(
        modifier = Modifier.clickable(enabled = enabled, onClick = onPick),
        contentPadding = PaddingValues(Space.sm)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(
                Icons.Rounded.Description,
                if (uri == null) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.primary,
                size = 40
            )
            Spacer(Modifier.width(Space.sm))
            Column(Modifier.weight(1f)) {
                Text(
                    if (uri == null) stringResource(R.string.pick_pdf) else name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2
                )
                if (meta != null) {
                    Text(
                        meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                stringResource(if (uri == null) R.string.pick_pdf else R.string.pick_another)
                    .let { if (uri == null) "Choose" else "Change" },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

/** 可选中的胶囊按钮，比 FilterChip 更紧凑统一 */
@Composable
fun SelectableChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(Radii.sm))
            .background(if (selected) scheme.primary else scheme.surface)
            .border(
                width = 1.dp,
                color = if (selected) scheme.primary else scheme.outlineVariant,
                shape = RoundedCornerShape(Radii.sm)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = if (compact) 9.dp else 11.dp, horizontal = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            style = if (compact) MaterialTheme.typography.labelMedium
            else MaterialTheme.typography.labelLarge,
            color = if (selected) scheme.onPrimary else scheme.onSurface,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1
        )
    }
}
