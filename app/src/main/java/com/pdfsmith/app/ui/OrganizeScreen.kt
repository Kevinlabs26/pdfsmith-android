package com.pdfsmith.app.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.RotateRight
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pdfsmith.app.PdfSmithApp
import com.pdfsmith.app.R
import com.pdfsmith.app.data.TaskEntity
import com.pdfsmith.app.data.TaskStatus
import com.pdfsmith.app.data.TaskType
import com.pdfsmith.app.engine.OutputStore
import com.pdfsmith.app.engine.PdfOps
import com.pdfsmith.app.engine.PdfThumbs
import com.pdfsmith.app.engine.UriFiles
import com.pdfsmith.app.ui.components.AppCard
import com.pdfsmith.app.ui.components.EmptyState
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
fun OrganizeScreen() {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as PdfSmithApp
    val scope = rememberCoroutineScope()

    var uri by remember { mutableStateOf<Uri?>(null) }
    var name by remember { mutableStateOf("") }
    var order by remember { mutableStateOf<List<Int>>(emptyList()) }
    val rotation = remember { mutableStateMapOf<Int, Int>() }
    var running by remember { mutableStateOf(false) }
    var savedUri by remember { mutableStateOf<Uri?>(null) }
    var outName by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    suspend fun load(picked: Uri) {
        uri = picked
        name = UriFiles.displayName(ctx, picked)
        rotation.clear()
        savedUri = null
        error = null
        val n = withContext(Dispatchers.IO) { PdfThumbs.countPages(ctx, picked) }
        order = (0 until n).toList()
    }

    LaunchedEffect(Unit) {
        IncomingShare.takeOrganize()?.let { load(it) }
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { picked ->
        if (picked != null) scope.launch { load(picked) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { ToolTopBar(stringResource(R.string.tool_organize)) }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            // 文件选择
            Box(Modifier.padding(horizontal = Space.md, vertical = Space.xs)) {
                FilePickInline(
                    uri = uri,
                    name = name,
                    pageCount = order.size,
                    enabled = !running
                ) { picker.launch(arrayOf("application/pdf")) }
            }

            if (order.isEmpty()) {
                Box(Modifier.fillMaxSize()) {
                    EmptyState(
                        icon = Icons.Outlined.PictureAsPdf,
                        title = stringResource(R.string.tool_organize),
                        body = stringResource(R.string.pick_pdf),
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            } else {
                Box(Modifier.padding(horizontal = Space.md)) {
                    SectionHeader(
                        "Pages",
                        subtitle = "${order.size} pages · tap ↻ to rotate, ✕ to remove"
                    )
                }
                Spacer(Modifier.height(Space.xs))

                LazyVerticalGrid(
                    columns = GridCells.Adaptive(112.dp),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = Space.md),
                    horizontalArrangement = Arrangement.spacedBy(Space.xs),
                    verticalArrangement = Arrangement.spacedBy(Space.xs)
                ) {
                    itemsIndexed(order) { pos, pageIndex ->
                        PageTile(
                            uri = uri,
                            pageIndex = pageIndex,
                            position = pos,
                            total = order.size,
                            rotation = rotation[pageIndex] ?: 0,
                            enabled = !running,
                            onRotate = {
                                rotation[pageIndex] = ((rotation[pageIndex] ?: 0) + 90) % 360
                            },
                            onRemove = {
                                order = order.filterIndexed { i, _ -> i != pos }
                            },
                            onLeft = {
                                if (pos > 0) {
                                    val m = order.toMutableList()
                                    val t = m[pos]; m[pos] = m[pos - 1]; m[pos - 1] = t
                                    order = m
                                }
                            },
                            onRight = {
                                if (pos < order.lastIndex) {
                                    val m = order.toMutableList()
                                    val t = m[pos]; m[pos] = m[pos + 1]; m[pos + 1] = t
                                    order = m
                                }
                            }
                        )
                    }
                }

                // 结果
                if (savedUri != null || error != null) {
                    Box(Modifier.padding(Space.md)) {
                        ResultCard(savedUri, outName, error)
                    }
                }

                // 底部操作
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .padding(Space.md)
                ) {
                    Button(
                        onClick = {
                            val u = uri ?: return@Button
                            running = true; error = null; savedUri = null
                            scope.launch {
                                try {
                                    val outFile = File(ctx.cacheDir, "out").apply { mkdirs() }
                                        .resolve("org_${System.currentTimeMillis()}.pdf")
                                    val outPages = withContext(Dispatchers.IO) {
                                        PdfOps.reorganize(
                                            ctx, u, order, rotation.toMap(), outFile
                                        )
                                    }
                                    val displayName = OutputStore.uniqueName(name, "organized")
                                    val saved = withContext(Dispatchers.IO) {
                                        OutputStore.save(ctx, outFile, displayName)
                                    }
                                    savedUri = saved.uri
                                    outName = displayName
                                    app.db.tasks().upsert(
                                        TaskEntity(
                                            id = UUID.randomUUID().toString(),
                                            type = TaskType.ORGANIZE,
                                            outputUri = saved.uri.toString(),
                                            displayName = displayName,
                                            inputBytes = UriFiles.sizeOf(ctx, u).coerceAtLeast(0),
                                            outputBytes = outFile.length(),
                                            pageCount = outPages,
                                            status = TaskStatus.DONE,
                                            note = "reordered",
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
                        enabled = order.isNotEmpty() && !running,
                        shape = RoundedCornerShape(Radii.sm),
                        contentPadding = PaddingValues(vertical = 14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            stringResource(
                                if (running) R.string.organize_running
                                else R.string.organize_action
                            ),
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FilePickInline(
    uri: Uri?,
    name: String,
    pageCount: Int,
    enabled: Boolean,
    onPick: () -> Unit
) {
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (uri == null) stringResource(R.string.pick_pdf) else name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1
                )
                if (pageCount > 0) {
                    Text(
                        "$pageCount pages",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Button(
                onClick = onPick,
                enabled = enabled,
                shape = RoundedCornerShape(Radii.xs),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Rounded.Add, null, Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    stringResource(if (uri == null) R.string.pick_pdf else R.string.pick_another),
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}

@Composable
private fun PageTile(
    uri: Uri?,
    pageIndex: Int,
    position: Int,
    total: Int,
    rotation: Int,
    enabled: Boolean,
    onRotate: () -> Unit,
    onRemove: () -> Unit,
    onLeft: () -> Unit,
    onRight: () -> Unit
) {
    val ctx = LocalContext.current
    var bmp by remember(uri, pageIndex) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(uri, pageIndex) {
        if (uri != null) bmp = PdfThumbs.render(ctx, uri, pageIndex, 240)
    }

    AppCard(contentPadding = PaddingValues(6.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.74f)
                .clip(RoundedCornerShape(Radii.xs))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            bmp?.let {
                Image(
                    it.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (rotation != 0) Modifier
                                .padding(2.dp)
                            else Modifier
                        )
                )
            }
            // 页码角标
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(3.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(
                    "${pageIndex + 1}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (rotation != 0) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(3.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.primary)
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text(
                        "${rotation}°",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onLeft,
                enabled = enabled && position > 0,
                modifier = Modifier.size(26.dp)
            ) {
                Text("‹", style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(
                onClick = onRotate,
                enabled = enabled,
                modifier = Modifier.size(26.dp)
            ) {
                Icon(
                    Icons.Outlined.RotateRight, null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(
                onClick = onRemove,
                enabled = enabled,
                modifier = Modifier.size(26.dp)
            ) {
                Icon(
                    Icons.Outlined.Close, null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.error
                )
            }
            IconButton(
                onClick = onRight,
                enabled = enabled && position < total - 1,
                modifier = Modifier.size(26.dp)
            ) {
                Text("›", style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
