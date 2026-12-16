package com.pdfsmith.app.ui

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.pdfsmith.app.engine.OutputStore
import com.pdfsmith.app.engine.UriFiles
import com.pdfsmith.app.ui.components.AppCard
import com.pdfsmith.app.ui.components.EmptyState
import com.pdfsmith.app.ui.components.IconBadge
import com.pdfsmith.app.ui.components.NoticeCard
import com.pdfsmith.app.ui.components.NoticeTone
import com.pdfsmith.app.ui.theme.Radii
import com.pdfsmith.app.ui.theme.Space
import com.pdfsmith.app.ui.theme.ToolAccent
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen() {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as PdfSmithApp
    val scope = rememberCoroutineScope()
    val tasks by remember { app.db.tasks().observeAll() }
        .collectAsState(initial = emptyList<TaskEntity>())

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_history)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { pad ->
        if (tasks.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(pad)) {
                EmptyState(
                    icon = Icons.Outlined.Description,
                    title = stringResource(R.string.history_empty),
                    body = stringResource(R.string.history_empty_body),
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(pad),
                contentPadding = PaddingValues(
                    start = Space.md, end = Space.md,
                    top = Space.xs, bottom = Space.xxl
                ),
                verticalArrangement = Arrangement.spacedBy(Space.xs)
            ) {
                items(tasks, key = { it.id }) { t -> TaskRow(t) { scope.launch { app.db.tasks().delete(t.id) } } }
            }
        }
    }
}

@Composable
private fun TaskRow(t: TaskEntity, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    val failed = t.interrupted || t.status == TaskStatus.INTERRUPTED ||
        t.status == TaskStatus.FAILED

    AppCard(contentPadding = PaddingValues(Space.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(
                if (failed) Icons.Outlined.ErrorOutline else Icons.Outlined.Description,
                if (failed) MaterialTheme.colorScheme.error else ToolAccent.Blue,
                size = 38
            )
            Spacer(Modifier.width(Space.sm))
            Column(Modifier.weight(1f)) {
                Text(
                    t.displayName.ifBlank { t.type },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1
                )
                Spacer(Modifier.height(2.dp))
                when {
                    failed -> Text(
                        stringResource(
                            if (t.status == TaskStatus.FAILED) R.string.error_body
                            else R.string.history_interrupted
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    else -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${UriFiles.humanBytes(t.inputBytes)} → ${UriFiles.humanBytes(t.outputBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(6.dp))
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(
                                    if (t.savedPercent > 0) ToolAccent.Teal.copy(alpha = 0.12f)
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                if (t.savedPercent > 0) "−${t.savedPercent}%" else "0%",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (t.savedPercent > 0) ToolAccent.Teal
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        if (!failed && t.outputUri.isNotBlank()) {
            Spacer(Modifier.height(Space.xs))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallAction(Icons.Outlined.Share, stringResource(R.string.action_share)) {
                    runCatching {
                        ctx.startActivity(
                            OutputStore.shareIntent(android.net.Uri.parse(t.outputUri), t.displayName)
                        )
                    }
                }
                SmallAction(Icons.Outlined.OpenInNew, stringResource(R.string.action_open)) {
                    runCatching {
                        ctx.startActivity(
                            OutputStore.openIntent(android.net.Uri.parse(t.outputUri))
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }

        if (failed) {
            Spacer(Modifier.height(Space.xs))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SmallAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(Radii.xs))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(4.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.then(
                Modifier.clip(RoundedCornerShape(Radii.xs))
            )
        )
    }
}
