package com.pdfsmith.app.ui.components

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pdfsmith.app.R
import com.pdfsmith.app.engine.OutputStore
import com.pdfsmith.app.ui.theme.Radii
import com.pdfsmith.app.ui.theme.Space
import com.pdfsmith.app.ui.theme.ToolAccent

/**
 * 合并 / 拆分 / 重排 / 水印 共用的结果卡。
 *
 * 之前这个函数定义在 OrganizeScreen.kt 里，其他页面隔着文件引用，
 * 属于隐式耦合。抽到 components 里，谁用谁 import。
 */
@Composable
fun ResultCard(
    uri: Uri?,
    name: String,
    error: String?,
    summary: String? = null
) {
    val ctx = LocalContext.current

    if (uri != null) {
        AppCard(
            border = false,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Icons.Rounded.Check, ToolAccent.Teal, size = 34)
                Spacer(Modifier.width(Space.xs))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.result_title),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        summary ?: stringResource(
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q)
                                R.string.result_saved_to
                            else R.string.result_saved_to_legacy
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(Space.xs))
            Text(
                name,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )

            Spacer(Modifier.height(Space.sm))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                Button(
                    onClick = {
                        runCatching { ctx.startActivity(OutputStore.shareIntent(uri, name)) }
                    },
                    shape = RoundedCornerShape(Radii.sm),
                    contentPadding = PaddingValues(vertical = 10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.Share, null, Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(stringResource(R.string.action_share))
                }
                Button(
                    onClick = {
                        runCatching { ctx.startActivity(OutputStore.openIntent(uri)) }
                    },
                    shape = RoundedCornerShape(Radii.sm),
                    contentPadding = PaddingValues(vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.OpenInNew, null, Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(stringResource(R.string.action_open))
                }
            }
        }
    }

    error?.let {
        Spacer(Modifier.height(Space.xs))
        NoticeCard(
            title = stringResource(R.string.error_title),
            body = it,
            tone = NoticeTone.Danger
        )
    }
}
