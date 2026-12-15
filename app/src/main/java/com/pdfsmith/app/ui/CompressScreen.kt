package com.pdfsmith.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.pdfsmith.app.R
import com.pdfsmith.app.engine.PdfCompressor
import com.pdfsmith.app.engine.UriFiles
import com.pdfsmith.app.work.CompressWorker
import com.pdfsmith.app.work.CompressWorker.Companion.KEY_ALREADY_OPTIMAL
import com.pdfsmith.app.work.CompressWorker.Companion.KEY_NAME
import com.pdfsmith.app.work.CompressWorker.Companion.KEY_OUT_BYTES
import com.pdfsmith.app.work.CompressWorker.Companion.KEY_OUT_NAME
import com.pdfsmith.app.work.CompressWorker.Companion.KEY_OUT_PAGES
import com.pdfsmith.app.work.CompressWorker.Companion.KEY_OUT_URI
import com.pdfsmith.app.work.CompressWorker.Companion.KEY_PROGRESS
import com.pdfsmith.app.work.CompressWorker.Companion.KEY_SRC
import com.pdfsmith.app.work.CompressWorker.Companion.KEY_TARGET
import com.pdfsmith.app.work.CompressWorker.Companion.KEY_TIER
import com.pdfsmith.app.work.CompressWorker.Companion.KEY_MET_TARGET
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class SizePreset(val label: String?, val bytes: Long?)

/** 常用上传上限。None = 不限制，Custom = 自己填 */
private val PRESETS = listOf(
    SizePreset(null, null),
    SizePreset("500 KB", 500_000L),
    SizePreset("1 MB", 1_000_000L),
    SizePreset("2 MB", 2_000_000L),
    SizePreset("5 MB", 5_000_000L),
    SizePreset("10 MB", 10_000_000L)
)

private data class Outcome(
    val uri: String,
    val name: String,
    val bytes: Long,
    val pages: Int,
    /** null = 用户没设上限，不适用"达标"判定 */
    val metTarget: Boolean?,
    val alreadyOptimal: Boolean
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompressScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var uri by remember { mutableStateOf<Uri?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var srcBytes by rememberSaveable { mutableStateOf(-1L) }
    var pages by rememberSaveable { mutableStateOf(0) }

    var tier by rememberSaveable { mutableStateOf(PdfCompressor.Tier.BALANCED.name) }
    var targetIndex by rememberSaveable { mutableStateOf(0) }   // 0 = None
    var customText by rememberSaveable { mutableStateOf("") }

    var estimating by remember { mutableStateOf(false) }
    var estimate by remember { mutableStateOf<PdfCompressor.Estimate?>(null) }

    var running by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    var outcome by remember { mutableStateOf<Outcome?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    val selectedTier = PdfCompressor.Tier.valueOf(tier)
    val selectedPreset = PRESETS.getOrElse(targetIndex) { PRESETS.first() }

    // 自定义体积解析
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
        val shared = IncomingShare.take()
        val first = shared.firstOrNull() ?: return@LaunchedEffect
        runCatching {
            ctx.contentResolver.takePersistableUriPermission(
                first, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        adopt(first)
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

    // 参数变化时自动重新估算 —— 这是"先估算再执行"的关键，用户不用手动点
    LaunchedEffect(uri, tier, targetBytes) {
        val u = uri ?: return@LaunchedEffect
        estimating = true
        estimate = withContext(Dispatchers.IO) {
            PdfCompressor.estimate(ctx, u, PdfCompressor.Tier.valueOf(tier), targetBytes)
        }
        estimating = false
    }

    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.tool_compress)) }) }) { pad ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ---------- 文件 ----------
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    if (uri == null) {
                        Text(stringResource(R.string.pick_pdf), style = MaterialTheme.typography.bodyMedium)
                    } else {
                        Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 2)
                        Text(
                            stringResource(R.string.file_meta, UriFiles.humanBytes(srcBytes), pages),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { picker.launch(arrayOf("application/pdf")) },
                        enabled = !running
                    ) {
                        Text(stringResource(if (uri == null) R.string.pick_pdf else R.string.pick_another))
                    }
                }
            }

            // ---------- 质量档位（主旋钮）----------
            Text(stringResource(R.string.compress_quality), style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    PdfCompressor.Tier.HIGH,
                    PdfCompressor.Tier.BALANCED,
                    PdfCompressor.Tier.SMALL
                ).forEach { t ->
                    FilterChip(
                        selected = tier == t.name,
                        onClick = { tier = t.name },
                        enabled = !running,
                        label = { Text(t.label) }
                    )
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

            // ---------- 体积上限（可选约束）----------
            Text(stringResource(R.string.compress_max_size), style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PRESETS.forEachIndexed { i, p ->
                    FilterChip(
                        selected = targetIndex == i,
                        onClick = { targetIndex = i; customText = "" },
                        enabled = !running,
                        label = { Text(p.label ?: stringResource(R.string.compress_size_none)) }
                    )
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
            }
            Text(
                stringResource(R.string.compress_lower_quality_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                stringResource(R.string.compress_lossy_warning),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary
            )

            // ---------- 预估 ----------
            when {
                estimating -> Text(
                    stringResource(R.string.estimate_running),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                estimate != null -> {
                    val e = estimate!!
                    Card(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                stringResource(R.string.estimate_label),
                                style = MaterialTheme.typography.labelMedium
                            )
                            Text(
                                "${UriFiles.humanBytes(srcBytes)} → ~${UriFiles.humanBytes(e.estimatedBytes)}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                stringResource(R.string.estimate_reduction, e.reductionPercent),
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                stringResource(R.string.estimate_detail, e.sampledPages, e.totalPages),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (e.estimatedBytes >= srcBytes * 0.98) {
                                Text(
                                    stringResource(R.string.estimate_grow),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }

            // ---------- 执行 ----------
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
                                // null 无法放进 Data，用 -1 表示"不限制"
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
                                        // Data 没有 containsKey（javap 核对过 AAR），
                                        // 用 hasKeyWithValueOfType 判断 key 是否存在。
                                        metTarget = if (info.outputData
                                                .hasKeyWithValueOfType(KEY_MET_TARGET, Boolean::class.java)
                                        ) info.outputData.getBoolean(KEY_MET_TARGET, false)
                                        else null,
                                        alreadyOptimal = info.outputData.getBoolean(KEY_ALREADY_OPTIMAL, false)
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
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(if (running) R.string.compress_running else R.string.compress_action))
            }

            if (running) {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                // 进度带具体目标，不写"处理中"
                val currentPage = (progress * pages).toInt().coerceIn(1, pages.coerceAtLeast(1))
                Text(
                    if (targetBytes != null && pages > 0)
                        stringResource(R.string.progress_fitting, UriFiles.humanBytes(targetBytes))
                    else
                        stringResource(R.string.progress_page, currentPage, pages.coerceAtLeast(1)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    stringResource(R.string.progress_on_device),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // ---------- 结果 ----------
            outcome?.let { o ->
                ResultPanel(
                    outcome = o,
                    targetBytes = targetBytes,
                    srcBytes = srcBytes.toLong(),
                    onTrySmaller = {
                        tier = PdfCompressor.Tier.SMALL.name
                        outcome = null
                    },
                    onRemovePages = { IncomingShare.requestOrganize(uri) }
                )
            }

            error?.let {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(R.string.error_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(stringResource(R.string.error_body), style = MaterialTheme.typography.bodySmall)
                        Text(it, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultPanel(
    outcome: Outcome,
    targetBytes: Long?,
    srcBytes: Long,
    onTrySmaller: () -> Unit,
    onRemovePages: () -> Unit
) {
    val ctx = LocalContext.current

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.result_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(
                    R.string.result_size_change,
                    UriFiles.humanBytes(srcBytes),
                    UriFiles.humanBytes(outcome.bytes)
                ),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                stringResource(R.string.result_detail, outcome.name, outcome.pages),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    runCatching {
                        ctx.startActivity(
                            com.pdfsmith.app.engine.OutputStore.shareIntent(
                                Uri.parse(outcome.uri), outcome.name
                            )
                        )
                    }
                }) { Text(stringResource(R.string.action_share)) }
                OutlinedButton(onClick = {
                    runCatching {
                        ctx.startActivity(
                            com.pdfsmith.app.engine.OutputStore.openIntent(Uri.parse(outcome.uri))
                        )
                    }
                }) { Text(stringResource(R.string.action_open)) }
            }

            Text(
                stringResource(
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q)
                        R.string.result_saved_to else R.string.result_saved_to_legacy
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // 未达标：给两条可执行路径，不写"失败"
            // 只在明确设了上限且未达标时提示
            if (outcome.metTarget == false && targetBytes != null) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    )
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            stringResource(R.string.result_over_limit, UriFiles.humanBytes(targetBytes)),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            stringResource(R.string.result_over_limit_hint),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onTrySmaller) {
                                Text(stringResource(R.string.result_try_smaller),
                                    style = MaterialTheme.typography.labelMedium)
                            }
                            OutlinedButton(onClick = onRemovePages) {
                                Text(stringResource(R.string.result_remove_pages),
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }

            // 纯文字 PDF 压不动：解释原因，别让用户以为坏了
            if (outcome.alreadyOptimal) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(R.string.result_already_optimal),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            stringResource(R.string.result_already_optimal_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
