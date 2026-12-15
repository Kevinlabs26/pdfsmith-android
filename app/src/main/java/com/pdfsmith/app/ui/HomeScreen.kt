package com.pdfsmith.app.ui

import androidx.annotation.StringRes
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MergeType
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.ViewDay
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.pdfsmith.app.PdfSmithApp
import com.pdfsmith.app.R
import com.pdfsmith.app.data.TaskEntity
import com.pdfsmith.app.engine.UriFiles
import com.pdfsmith.app.ui.components.AppCard
import com.pdfsmith.app.ui.components.EmptyState
import com.pdfsmith.app.ui.components.IconBadge
import com.pdfsmith.app.ui.components.SectionHeader
import com.pdfsmith.app.ui.theme.Space

private data class Tool(
    val route: String,
    @StringRes val titleRes: Int,
    @StringRes val descRes: Int,
    val icon: ImageVector,
    val accent: Color
)

/**
 * 顺序即重要性：最常用的「整理成可交付的 PDF」放前面，
 * 安全相关的放后面。不用九宫格硬塞，用 2 列卡片。
 */
private val PRIMARY_TOOLS = listOf(
    Tool("compress", R.string.tool_compress, R.string.tool_compress_desc,
        Icons.Outlined.Compress, com.pdfsmith.app.ui.theme.ToolAccent.Blue),
    Tool("merge", R.string.tool_merge, R.string.tool_merge_desc,
        Icons.Outlined.MergeType, com.pdfsmith.app.ui.theme.ToolAccent.Violet),
    Tool("split", R.string.tool_split, R.string.tool_split_desc,
        Icons.Outlined.ViewDay, com.pdfsmith.app.ui.theme.ToolAccent.Teal),
    Tool("organize", R.string.tool_organize, R.string.tool_organize_desc,
        Icons.Outlined.PictureAsPdf, com.pdfsmith.app.ui.theme.ToolAccent.Slate)
)

private val SECONDARY_TOOLS = listOf(
    Tool("ocr", R.string.tool_ocr, R.string.tool_ocr_desc,
        Icons.Outlined.TextFields, com.pdfsmith.app.ui.theme.ToolAccent.Teal),
    Tool("fill", R.string.tool_fill, R.string.tool_fill_desc,
        Icons.Outlined.Draw, com.pdfsmith.app.ui.theme.ToolAccent.Violet),
    Tool("stamp", R.string.tool_watermark, R.string.tool_watermark_desc,
        Icons.Outlined.WaterDrop, com.pdfsmith.app.ui.theme.ToolAccent.Blue)
)

private val SAFETY_TOOLS = listOf(
    Tool("redact", R.string.tool_redact, R.string.tool_redact_desc,
        Icons.Outlined.Shield, com.pdfsmith.app.ui.theme.ToolAccent.Rose),
    Tool("protect", R.string.tool_protect, R.string.tool_protect_desc,
        Icons.Outlined.Lock, com.pdfsmith.app.ui.theme.ToolAccent.Amber)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(nav: NavController) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as PdfSmithApp
    val recent by remember { app.db.tasks().observeRecent(4) }
        .collectAsState(initial = emptyList<TaskEntity>())

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = Space.xxl),
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        // ---------- 顶部区 ----------
        item {
            Column(Modifier.padding(start = Space.md, end = Space.md, top = Space.lg)) {
                Text(
                    stringResource(R.string.app_name),
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(MaterialTheme.colorScheme.tertiary)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(R.string.home_privacy_line),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(Space.lg))
            }
        }

        // ---------- 最近 ----------
        if (recent.isNotEmpty()) {
            item {
                SectionHeader(
                    "Recent",
                    modifier = Modifier.padding(horizontal = Space.md),
                    trailing = {
                        Text(
                            stringResource(R.string.nav_history),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { nav.navigate("history") }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                )
                Spacer(Modifier.height(Space.xs))
            }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = Space.md),
                    horizontalArrangement = Arrangement.spacedBy(Space.xs)
                ) {
                    items(recent, key = { it.id }) { t -> RecentChip(t) }
                }
                Spacer(Modifier.height(Space.lg))
            }
        }

        // ---------- 主要工具 ----------
        item {
            SectionHeader(
                "Everyday",
                modifier = Modifier.padding(horizontal = Space.md)
            )
            Spacer(Modifier.height(Space.xs))
        }
        items(PRIMARY_TOOLS.chunked(2)) { row ->
            Row(
                Modifier.padding(horizontal = Space.md).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Space.xs)
            ) {
                row.forEach { tool ->
                    ToolTile(tool, Modifier.weight(1f)) { nav.navigate(tool.route) }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(Space.xs))
        }

        // ---------- 编辑与标注 ----------
        item {
            Spacer(Modifier.height(Space.sm))
            SectionHeader(
                "Edit & annotate",
                modifier = Modifier.padding(horizontal = Space.md)
            )
            Spacer(Modifier.height(Space.xs))
        }
        items(SECONDARY_TOOLS.chunked(3)) { row ->
            Row(
                Modifier.padding(horizontal = Space.md).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Space.xs)
            ) {
                row.forEach { tool ->
                    CompactToolTile(tool, Modifier.weight(1f)) { nav.navigate(tool.route) }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(Space.xs))
        }

        // ---------- 安全 ----------
        item {
            Spacer(Modifier.height(Space.sm))
            SectionHeader(
                "Protect",
                modifier = Modifier.padding(horizontal = Space.md)
            )
            Spacer(Modifier.height(Space.xs))
        }
        items(SAFETY_TOOLS.chunked(2)) { row ->
            Row(
                Modifier.padding(horizontal = Space.md).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Space.xs)
            ) {
                row.forEach { tool ->
                    ToolTile(tool, Modifier.weight(1f)) { nav.navigate(tool.route) }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(Space.xs))
        }

        // ---------- 底部说明 ----------
        item {
            Spacer(Modifier.height(Space.lg))
            Box(Modifier.padding(horizontal = Space.md)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(com.pdfsmith.app.ui.theme.Radii.sm))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(Space.sm),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconBadge(
                        Icons.Outlined.Description,
                        MaterialTheme.colorScheme.onSurfaceVariant,
                        size = 32,
                        containerAlpha = 0.10f
                    )
                    Spacer(Modifier.width(Space.xs))
                    Text(
                        stringResource(R.string.settings_privacy_headline),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/** 大卡片：图标 + 标题 + 描述 */
@Composable
private fun ToolTile(tool: Tool, modifier: Modifier = Modifier, onClick: () -> Unit) {
    AppCard(
        modifier = modifier.clickable(onClick = onClick),
        contentPadding = PaddingValues(Space.sm)
    ) {
        IconBadge(tool.icon, tool.accent)
        Spacer(Modifier.height(Space.sm))
        Text(
            stringResource(tool.titleRes),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(2.dp))
        Text(
            stringResource(tool.descRes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            minLines = 2,
            maxLines = 2
        )
    }
}

/** 小卡片：竖排，图标 + 一行标题 */
@Composable
private fun CompactToolTile(tool: Tool, modifier: Modifier = Modifier, onClick: () -> Unit) {
    AppCard(
        modifier = modifier.clickable(onClick = onClick),
        contentPadding = PaddingValues(Space.xs)
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            IconBadge(tool.icon, tool.accent, size = 38)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(tool.titleRes),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}

/** 最近任务的小横条 */
@Composable
private fun RecentChip(t: TaskEntity) {
    AppCard(
        modifier = Modifier.width(168.dp),
        contentPadding = PaddingValues(10.dp)
    ) {
        Text(
            t.displayName.ifBlank { t.type },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "${UriFiles.humanBytes(t.inputBytes)} → ${UriFiles.humanBytes(t.outputBytes)}",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}
