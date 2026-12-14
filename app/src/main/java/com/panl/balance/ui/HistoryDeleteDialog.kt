package com.panl.balance.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.panl.balance.data.HistoryEntry

/**
 * 历史记录「长按删除」的两步小弹窗。
 *
 * 第 1 步（长按弹出）：列出这条记录（时间 / 余额 / 变动量），底部「取消 / 删除」；
 * 第 2 步（点「删除」后再确认一次）：标题变成「确认删除？」，底部按钮是「取消 / 确认删除」，
 * 按「确认删除」才真的移进回收站。两步用同一个 [AppDialog]，各自带缩放回弹进出场 +
 * 背后整页模糊 + 卡片底部斜向折射阴影。
 *
 * 删除只是挪进回收站（之后可在回收站里恢复），回收站里彻底删除才算真删。
 */
@Composable
fun HistoryDeleteDialog(
    entry: HistoryEntry,
    delta: Double?,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    // 0 = 询问「删除这条记录？」，1 = 再确认一次「确认删除？」
    var stage by remember { mutableIntStateOf(0) }
    val deltaText = delta?.let { Fmt.delta(it, entry.currency) } ?: "首次记录"

    if (stage == 0) {
        AppDialog(
            title = "删除这条记录？",
            onDismissRequest = onDismiss,
            confirmText = "删除",
            // 注意：AppDialog 的 onConfirm 在退场动画结束后才回调，所以这里推进到第 2 步，
            // 第 1 个弹窗会先带着收回动画关掉，第 2 个再弹出来
            onConfirm = { stage = 1 },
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
                    "余额 ${Fmt.money(entry.total, entry.currency)} · $deltaText",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant
                )
            }
        )
    } else {
        AppDialog(
            title = "确认删除？",
            onDismissRequest = onDismiss,
            confirmText = "确认删除",
            onConfirm = onConfirm,
            dismissText = "取消",
            destructive = true,
            content = {
                Text(
                    "${Fmt.clock(entry.at)} 这条记录（$deltaText）将移入回收站。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurface
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "删除后可在回收站里恢复。",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant.copy(alpha = 0.8f)
                )
            }
        )
    }
}
