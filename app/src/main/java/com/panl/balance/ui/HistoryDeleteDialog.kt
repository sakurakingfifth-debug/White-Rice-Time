package com.panl.balance.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.panl.balance.data.HistoryEntry

/**
 * 历史记录「长按删除」的确认小弹窗。
 *
 * 复用 [AppDialog]：进出场缩放 + 回弹、背后整页模糊、卡片底部的斜向折射阴影都在那里。
 * 确认键用危险色（destructive），删除只是挪进回收站，之后还能在回收站里恢复。
 */
@Composable
fun HistoryDeleteDialog(
    entry: HistoryEntry,
    delta: Double?,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    AppDialog(
        title = "删除这条记录？",
        onDismissRequest = onDismiss,
        confirmText = "删除",
        onConfirm = onConfirm,
        dismissText = "取消",
        destructive = true,
        content = {
            Text(
                Fmt.clock(entry.at),
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "余额 ${Fmt.money(entry.total, entry.currency)}" +
                    (delta?.let { " · " + Fmt.delta(it, entry.currency) } ?: " · 首次记录"),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "删除后可在回收站里恢复。",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant.copy(alpha = 0.8f)
            )
        }
    )
}
