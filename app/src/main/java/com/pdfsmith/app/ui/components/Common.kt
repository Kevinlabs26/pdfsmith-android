package com.pdfsmith.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import android.net.Uri
import androidx.compose.material.icons.rounded.Description
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pdfsmith.app.ui.theme.Radii
import com.pdfsmith.app.ui.theme.Space

/**
 * 全应用共享的视觉积木。
 *
 * 之前每个页面各写各的 Card + padding，导致间距不统一、圆角不一致，
 * 整体看起来就是「拼起来的」。统一到这里之后只有一套尺度。
 */

/** 标准内容卡片：白底、细边框、无阴影（阴影在工具类 App 里反而显脏） */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(Space.md),
    containerColor: Color = MaterialTheme.colorScheme.surface,
    border: Boolean = true,
    content: @Composable ColumnScopeAlias.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(Radii.md),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .then(
                    if (border) {
                        Modifier.border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                            shape = RoundedCornerShape(Radii.md)
                        )
                    } else Modifier
                )
                .padding(contentPadding),
            content = content
        )
    }
}

/** 让 AppCard 的 content 能直接用 Column 的 scope 方法 */
typealias ColumnScopeAlias = androidx.compose.foundation.layout.ColumnScope

/** 区块标题 + 可选右侧动作 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        trailing?.invoke()
    }
}

/** 图标徽章：带色调底色的圆角方块，用于工具卡片左侧 */
@Composable
fun IconBadge(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Int = 44,
    containerAlpha: Float = 0.12f
) {
    Box(
        modifier = modifier
            .size(size.dp)
            .clip(RoundedCornerShape((size * 0.28f).dp))
            .background(tint.copy(alpha = containerAlpha)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size((size * 0.52f).dp)
        )
    }
}

/** 提示条：info / warning / danger 三种语气 */
enum class NoticeTone { Info, Warning, Danger }

@Composable
fun NoticeCard(
    title: String,
    body: String,
    tone: NoticeTone = NoticeTone.Info,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Outlined.Info
) {
    val scheme = MaterialTheme.colorScheme
    val (bg, fg) = when (tone) {
        NoticeTone.Info -> scheme.surfaceVariant to scheme.onSurfaceVariant
        NoticeTone.Warning -> Color(0xFFFFF4E0) to Color(0xFF8A5A00)
        NoticeTone.Danger -> scheme.errorContainer to scheme.onErrorContainer
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radii.sm))
            .background(bg)
            .padding(Space.sm)
    ) {
        Row {
            Icon(
                icon,
                contentDescription = null,
                tint = fg.copy(alpha = 0.85f),
                modifier = Modifier.size(17.dp).padding(top = 2.dp)
            )
            Spacer(Modifier.width(Space.xs))
            Column {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    color = fg
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    body,
                    style = MaterialTheme.typography.bodySmall,
                    color = fg.copy(alpha = 0.85f)
                )
            }
        }
    }
}

/** 空状态：居中图标 + 标题 + 说明 */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(Space.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(Radii.md))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(Modifier.height(Space.sm))
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(Space.xxs))
        Text(
            body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

/** 一行「标签 — 值」，用于结果摘要 */
@Composable
fun DetailRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    emphasize: Boolean = false
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            value,
            style = if (emphasize) MaterialTheme.typography.titleSmall
            else MaterialTheme.typography.bodySmall,
            color = if (emphasize) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurface
        )
    }
}


/**
 * 文件选择卡片。全应用复用，避免每个页面各画一遍。
 * 已选文件时显示文件名 + 大小信息，右侧提示「Change」。
 */
@Composable
fun FilePickCard(
    uri: Uri?,
    name: String,
    meta: String?,
    enabled: Boolean,
    pickLabel: String,
    changeLabel: String,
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
                    if (uri == null) pickLabel else name,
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
                if (uri == null) pickLabel else changeLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}
