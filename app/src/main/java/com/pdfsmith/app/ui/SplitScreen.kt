package com.pdfsmith.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ViewDay
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pdfsmith.app.PdfSmithApp
import com.pdfsmith.app.R
import com.pdfsmith.app.ui.components.FilePickCard
import com.pdfsmith.app.data.TaskEntity
import com.pdfsmith.app.data.TaskStatus
import com.pdfsmith.app.data.TaskType
import com.pdfsmith.app.engine.OutputStore
import com.pdfsmith.app.engine.PageRange
import com.pdfsmith.app.engine.PdfCompressor
import com.pdfsmith.app.engine.PdfOps
import com.pdfsmith.app.engine.UriFiles
import com.pdfsmith.app.ui.components.NoticeCard
import com.pdfsmith.app.ui.components.NoticeTone
import com.pdfsmith.app.ui.components.ResultCard
import com.pdfsmith.app.ui.components.SectionHeader
import com.pdfsmith.app.ui.components.ToolTopBar
import com.pdfsmith.app.ui.theme.Radii
import com.pdfsmith.app.ui.theme.Space
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { picked ->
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

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { ToolTopBar(stringResource(R.string.tool_split)) }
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
                        total
                    ) else null,
                enabled = !running,
                pickLabel = stringResource(R.string.pick_pdf),
                changeLabel = stringResource(R.string.pick_another)
            ) { picker.launch(arrayOf("application/pdf")) }

            SectionHeader(
                "Range",
                subtitle = "Use 1-3,7,9- . A trailing dash means through the last page."
            )
            OutlinedTextField(
                value = expr,
                onValueChange = { expr = it },
                label = { Text(stringResource(R.string.split_pages_label)) },
                singleLine = true,
                enabled = uri != null && !running,
                shape = RoundedCornerShape(Radii.sm),
                modifier = Modifier.fillMaxWidth()
            )

            // 选中结果预览：把页码范围展开成可视的页码
            if (parsed.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        stringResource(R.string.split_selected_count, parsed.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Radii.sm))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(Space.xs)
                ) {
                    Text(
                        PageRange.compress(expr, total),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (uri != null) {
                Text(
                    stringResource(R.string.split_nothing_selected),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // 快捷选择
            if (total > 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    QuickRange("First 3") { expr = "1-${total.coerceAtMost(3)}" }
                    QuickRange("Last 3") { expr = "${(total - 2).coerceAtLeast(1)}-$total" }
                    QuickRange("Odd") {
                        expr = (1..total step 2).joinToString(",")
                    }
                    QuickRange("Even") {
                        expr = (2..total step 2).joinToString(",")
                    }
                }
            }

            Spacer(Modifier.height(Space.xxs))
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
                shape = RoundedCornerShape(Radii.sm),
                contentPadding = PaddingValues(vertical = 14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    stringResource(
                        if (running) R.string.split_running else R.string.split_action
                    ),
                    style = MaterialTheme.typography.titleMedium
                )
            }

            ResultCard(savedUri, outName, error)
            Spacer(Modifier.height(Space.xl))
        }
    }
}

@Composable
private fun QuickRange(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(Radii.xs))
            .background(MaterialTheme.colorScheme.surface)
            .then(Modifier.padding(0.dp))
    ) {
        androidx.compose.material3.OutlinedButton(
            onClick = onClick,
            shape = RoundedCornerShape(Radii.xs),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}


