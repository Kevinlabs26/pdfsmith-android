package com.pdfsmith.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.MergeType
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pdfsmith.app.PdfSmithApp
import com.pdfsmith.app.R
import com.pdfsmith.app.data.TaskEntity
import com.pdfsmith.app.data.TaskStatus
import com.pdfsmith.app.data.TaskType
import com.pdfsmith.app.engine.OutputStore
import com.pdfsmith.app.engine.PdfOps
import com.pdfsmith.app.engine.UriFiles
import com.pdfsmith.app.ui.components.AppCard
import com.pdfsmith.app.ui.components.EmptyState
import com.pdfsmith.app.ui.components.IconBadge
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
fun MergeScreen() {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as PdfSmithApp
    val scope = rememberCoroutineScope()

    var files by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var running by remember { mutableStateOf(false) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }
    var outName by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val shared = IncomingShare.take()
        if (shared.isNotEmpty()) files = files + shared
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { picked ->
        if (picked.isNotEmpty()) {
            files = files + picked
            savedUri = null
            error = null
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { ToolTopBar(stringResource(R.string.tool_merge)) }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = Space.md, vertical = Space.xs),
                verticalArrangement = Arrangement.spacedBy(Space.xs)
            ) {
                item {
                    SectionHeader(
                        "Files",
                        subtitle = if (files.isEmpty()) null
                        else stringResource(R.string.merge_selected, files.size)
                    )
                    Spacer(Modifier.height(Space.xs))
                }

                if (files.isEmpty()) {
                    item {
                        Box(Modifier.fillMaxWidth().height(220.dp)) {
                            EmptyState(
                                icon = Icons.Outlined.MergeType,
                                title = stringResource(R.string.tool_merge),
                                body = stringResource(R.string.merge_need_two),
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                    }
                } else {
                    itemsIndexed(files) { index, uri ->
                        FileRow(
                            index = index,
                            total = files.size,
                            uri = uri,
                            enabled = !running,
                            onUp = {
                                if (index > 0) {
                                    val m = files.toMutableList()
                                    val t = m[index]; m[index] = m[index - 1]; m[index - 1] = t
                                    files = m
                                }
                            },
                            onDown = {
                                if (index < files.lastIndex) {
                                    val m = files.toMutableList()
                                    val t = m[index]; m[index] = m[index + 1]; m[index + 1] = t
                                    files = m
                                }
                            },
                            onRemove = { files = files.filterIndexed { i, _ -> i != index } }
                        )
                    }
                }

                item {
                    Spacer(Modifier.height(Space.xs))
                    AddFilesTile(enabled = !running) {
                        picker.launch(arrayOf("application/pdf"))
                    }
                }

                if (savedUri != null) {
                    item {
                        Spacer(Modifier.height(Space.sm))
                        ResultCard(savedUri, outName, null)
                    }
                }
                if (error != null) {
                    item {
                        Spacer(Modifier.height(Space.sm))
                        NoticeCard(
                            stringResource(R.string.error_title),
                            error!!,
                            NoticeTone.Danger
                        )
                    }
                }
            }

            // 底部固定操作条
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(Space.md)
            ) {
                Button(
                    onClick = {
                        running = true; error = null; savedUri = null
                        scope.launch {
                            try {
                                val outFile = File(ctx.cacheDir, "out").apply { mkdirs() }
                                    .resolve("merge_${System.currentTimeMillis()}.pdf")
                                val pages = withContext(Dispatchers.IO) {
                                    PdfOps.merge(
                                        files.map { u -> u to (null as IntRange?) },
                                        ctx, outFile
                                    )
                                }
                                val displayName = OutputStore.uniqueName("merged", "merge")
                                val saved = withContext(Dispatchers.IO) {
                                    OutputStore.save(ctx, outFile, displayName)
                                }
                                savedUri = saved.uri
                                outName = displayName
                                app.db.tasks().upsert(
                                    TaskEntity(
                                        id = UUID.randomUUID().toString(),
                                        type = TaskType.MERGE,
                                        outputUri = saved.uri.toString(),
                                        displayName = displayName,
                                        inputBytes = files.sumOf {
                                            UriFiles.sizeOf(ctx, it).coerceAtLeast(0)
                                        },
                                        outputBytes = outFile.length(),
                                        pageCount = pages,
                                        status = TaskStatus.DONE,
                                        note = "${files.size} files",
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
                    enabled = files.size >= 2 && !running,
                    shape = RoundedCornerShape(Radii.sm),
                    contentPadding = PaddingValues(vertical = 14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        stringResource(
                            if (running) R.string.merge_running else R.string.merge_action,
                            files.size
                        ),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun FileRow(
    index: Int,
    total: Int,
    uri: Uri,
    enabled: Boolean,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onRemove: () -> Unit
) {
    val ctx = LocalContext.current
    AppCard(contentPadding = PaddingValues(Space.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // 序号徽章
            Box(
                Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "${index + 1}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.width(Space.xs))
            Column(Modifier.weight(1f)) {
                Text(
                    UriFiles.displayName(ctx, uri),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1
                )
                Text(
                    UriFiles.humanBytes(UriFiles.sizeOf(ctx, uri)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                IconButton(
                    onClick = onUp,
                    enabled = enabled && index > 0,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        Icons.Outlined.ArrowUpward, null,
                        modifier = Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onDown,
                    enabled = enabled && index < total - 1,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        Icons.Outlined.ArrowDownward, null,
                        modifier = Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onRemove,
                    enabled = enabled,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        Icons.Outlined.Close, null,
                        modifier = Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun AddFilesTile(enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radii.md))
            .background(MaterialTheme.colorScheme.surface)
            .then(
                Modifier.clickable(enabled = enabled, onClick = onClick)
            )
            .padding(vertical = Space.md),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.Add, null,
                modifier = Modifier.size(17.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.width(6.dp))
            Text(
                stringResource(R.string.pick_pdfs),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}
