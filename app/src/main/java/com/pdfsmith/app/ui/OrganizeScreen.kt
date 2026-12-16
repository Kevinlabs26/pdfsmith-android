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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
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
import com.pdfsmith.app.engine.PdfOps
import com.pdfsmith.app.engine.PdfThumbs
import com.pdfsmith.app.engine.UriFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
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

    // 从压缩页"先删几页"跳过来时，直接带上文件
    LaunchedEffect(Unit) {
        val requested = IncomingShare.takeOrganize()
        if (requested != null) load(requested)
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked != null) scope.launch { load(picked) }
    }

    Scaffold(topBar = { ToolTopBar(stringResource(R.string.tool_organize)) }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { picker.launch(arrayOf("application/pdf")) },
                    enabled = !running
                ) {
                    Text(
                        stringResource(
                            if (uri == null) R.string.pick_pdf else R.string.pick_another
                        )
                    )
                }
                if (order.isNotEmpty()) {
                    Text("${order.size} pages", style = MaterialTheme.typography.bodySmall)
                }
            }

            LazyVerticalGrid(
                columns = GridCells.Adaptive(104.dp),
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(order) { pos, pageIndex ->
                    val u = uri
                    var bmp by remember(u, pageIndex) { mutableStateOf<Bitmap?>(null) }
                    LaunchedEffect(u, pageIndex) {
                        if (u != null) bmp = PdfThumbs.render(ctx, u, pageIndex, 220)
                    }
                    Card {
                        Column(Modifier.padding(6.dp)) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(0.72f)
                                    .background(
                                        MaterialTheme.colorScheme.surfaceVariant,
                                        RoundedCornerShape(6.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                bmp?.let {
                                    Image(
                                        it.asImageBitmap(),
                                        contentDescription = "page ${pageIndex + 1}",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                            Text(
                                stringResource(R.string.organize_page_label, pageIndex + 1) +
                                    (rotation[pageIndex]?.takeIf { it != 0 }?.let { " ↻$it" } ?: ""),
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                            Row {
                                TextButton(onClick = {
                                    if (pos > 0) {
                                        val m = order.toMutableList()
                                        val t = m[pos]; m[pos] = m[pos - 1]; m[pos - 1] = t
                                        order = m
                                    }
                                }) { Text("←", style = MaterialTheme.typography.labelSmall) }
                                TextButton(onClick = {
                                    if (pos < order.lastIndex) {
                                        val m = order.toMutableList()
                                        val t = m[pos]; m[pos] = m[pos + 1]; m[pos + 1] = t
                                        order = m
                                    }
                                }) { Text("→", style = MaterialTheme.typography.labelSmall) }
                            }
                            Row {
                                TextButton(onClick = {
                                    rotation[pageIndex] = ((rotation[pageIndex] ?: 0) + 90) % 360
                                }) { Text("↻", style = MaterialTheme.typography.labelSmall) }
                                TextButton(onClick = {
                                    order = order.filterIndexed { i, _ -> i != pos }
                                }) { Text("✕", style = MaterialTheme.typography.labelSmall) }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val u = uri ?: return@Button
                    running = true; error = null; savedUri = null
                    scope.launch {
                        try {
                            val outFile = File(ctx.cacheDir, "out").apply { mkdirs() }
                                .resolve("org_${System.currentTimeMillis()}.pdf")
                            val outPages = withContext(Dispatchers.IO) {
                                PdfOps.reorganize(ctx, u, order, rotation.toMap(), outFile)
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
                enabled = uri != null && order.isNotEmpty() && !running,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    stringResource(
                        if (running) R.string.organize_running else R.string.organize_action
                    )
                )
            }

            ResultCard(savedUri, outName, error)
        }
    }
}

/**
 * 合并 / 拆分 / 整理共用的结果卡片。
 */
@Composable
fun ResultCard(uri: Uri?, name: String, error: String?) {
    val ctx = LocalContext.current
    if (uri != null) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q)
                            R.string.result_saved_to else R.string.result_saved_to_legacy
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
                Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        ctx.startActivity(OutputStore.shareIntent(uri, name))
                    }) { Text(stringResource(R.string.action_share)) }
                    OutlinedButton(onClick = {
                        runCatching { ctx.startActivity(OutputStore.openIntent(uri)) }
                    }) { Text(stringResource(R.string.action_open)) }
                }
            }
        }
    }
    error?.let {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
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

