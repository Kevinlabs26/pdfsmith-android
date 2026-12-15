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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.annotation.StringRes
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.pdfsmith.app.PdfSmithApp
import com.pdfsmith.app.R
import com.pdfsmith.app.data.TaskEntity
import com.pdfsmith.app.engine.UriFiles

private data class Tool(
    val route: String,
    @StringRes
    val titleRes: Int,
    @StringRes
    val descRes: Int,
    val ready: Boolean
)

private val TOOLS = listOf(
    Tool("compress", R.string.tool_compress, R.string.tool_compress_desc, true),
    Tool("merge", R.string.tool_merge, R.string.tool_merge_desc, true),
    Tool("split", R.string.tool_split, R.string.tool_split_desc, true),
    Tool("organize", R.string.tool_organize, R.string.tool_organize_desc, true),
    Tool("ocr", R.string.tool_ocr, R.string.tool_ocr_desc, true),
    Tool("fill", R.string.tool_fill, R.string.tool_fill_desc, true)
    ,
    Tool("redact", R.string.tool_redact, R.string.tool_redact_desc, true),
    Tool("protect", R.string.tool_protect, R.string.tool_protect_desc, true),
    Tool("stamp", R.string.tool_watermark, R.string.tool_watermark_desc, true)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(nav: NavController) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as PdfSmithApp
    val recent by remember { app.db.tasks().observeRecent(3) }
        .collectAsState(initial = emptyList<TaskEntity>())

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Column(Modifier.padding(bottom = 8.dp)) {
                Text(
                    stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.home_privacy_line),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        items(TOOLS) { tool ->
            Card(
                onClick = { if (tool.ready) nav.navigate(tool.route) },
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = if (tool.ready) MaterialTheme.colorScheme.surface
                    else MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .background(
                                if (tool.ready) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.10f),
                                RoundedCornerShape(12.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            stringResource(tool.titleRes).take(1),
                            fontWeight = FontWeight.Bold,
                            color = if (tool.ready) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(stringResource(tool.titleRes), style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (tool.ready) stringResource(tool.descRes)
                            else "${stringResource(tool.descRes)} — ${stringResource(R.string.tool_next_step)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (recent.isNotEmpty()) {
            item {
                Text(
                    "Recent",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 12.dp, bottom = 2.dp)
                )
            }
            items(recent) { t -> RecentRow(t) }
        }
    }
}

@Composable
private fun RecentRow(t: TaskEntity) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(t.displayName.ifBlank { t.type }, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            Text(
                "${UriFiles.humanBytes(t.inputBytes)} → ${UriFiles.humanBytes(t.outputBytes)} · ${t.pageCount}p",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
