package com.panl.balance.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.panl.balance.data.HistoryEntry
import com.panl.balance.data.Prefs
import com.panl.balance.data.Trash
import com.panl.pui.PuiDivider
import com.panl.pui.PuiGhostButton
import com.panl.pui.PuiGroup
import com.panl.pui.PuiPageTitle
import com.panl.pui.rememberNavBackdrop
import com.panl.pui.navBackdropSource
import com.panl.pui.PuiFloatingNavBar
import com.panl.pui.PuiBarMetrics
import com.panl.pui.PuiIcon
import com.panl.pui.PuiTopFade
import com.panl.pui.puiProgressiveTopBlur
import com.panl.pui.rememberPuiTopBlurHeight
import androidx.compose.ui.platform.LocalContext

/**
 * 回收站页。
 *
 * 余额记录点「清空」时整批挪进这里，**只有在这个页面里彻底删除才是真删**。
 * 和「外观与导航栏」一样是独立 Activity，走 ColorOS 无缝动画由设置页那一行放大进来。
 */
class TrashActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            BalanceTheme {
                TrashScreen(onBack = { finish() })
            }
        }
    }
}

@Composable
fun TrashScreen(onBack: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    val entries = Trash.entries
    val blurHeight = rememberPuiTopBlurHeight(extra = TopBlurExtra)
    // 底部胶囊的毛玻璃：内容层按胶囊形状做原生模糊，胶囊本体只画半透明玻璃
    val pillBackdrop = rememberNavBackdrop(Appearance.navbarBlurPx.dp)
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    var confirmClear by remember { mutableStateOf(false) }
    var confirmRestoreAll by remember { mutableStateOf(false) }
    val pageScroll = rememberScrollState()
    var pendingPurge by remember { mutableStateOf<HistoryEntry?>(null) }
    // 行退场动画：点恢复/彻底删除后先把这行标成「离场中」，等它缩没、淡完再真正改数据；
    // 值是退场结束后要执行的动作（恢复或彻底删除），两类操作共用同一条动画路径。
    // 批量操作（清空 / 一键恢复）给所有行登记 null 动作 + 下面这个一次性回调，
    // 等最后一行离场完才执行一次。
    val pendingExit = remember { mutableStateMapOf<HistoryEntry, (() -> Unit)?>() }
    var bulkAfterExit by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun onRowExited(entry: HistoryEntry) {
        val action = pendingExit.remove(entry)
        action?.invoke()
        if (pendingExit.isEmpty()) {
            val bulk = bulkAfterExit
            if (bulk != null) {
                bulkAfterExit = null
                bulk()
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(scheme.background)
            // 弹窗打开时整页虚化（半径跟「浮窗背景模糊」走）
            .dialogBackdropBlur()
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .then(
                    if (Appearance.blurEnabled) {
                        Modifier.puiProgressiveTopBlur(blurHeight, maxRadius = 16.dp, backdrop = pillBackdrop)
                    } else {
                        Modifier
                    }
                )
                .navBackdropSource(pillBackdrop)
                .verticalScroll(pageScroll)
                .padding(start = 16.dp, end = 16.dp, top = blurHeight + 4.dp, bottom = 104.dp + bottomInset),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(36.dp)
                        .offset(x = (-8).dp)
                        .clip(CircleShape)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Chevron(size = 18.dp, color = scheme.onSurface, direction = -1)
                }
                PuiPageTitle("回收站")
            }

            if (entries.isEmpty()) {
                PuiGroup(title = null) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "回收站是空的",
                            style = MaterialTheme.typography.titleMedium,
                            color = scheme.onSurface
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "清空余额记录后，记录会先放到这里",
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                PuiGroup(title = "共 ${entries.size} 条") {
                    entries.forEachIndexed { index, entry ->
                        AnimatedTrashRow(
                            entry = entry,
                            leaving = pendingExit.containsKey(entry),
                            onExited = { onRowExited(entry) },
                        ) {
                            TrashRow(
                                entry = entry,
                                showDivider = index != entries.lastIndex,
                                onRestore = {
                                    // 先播退场动画，缩没了再搬回
                                    if (!pendingExit.containsKey(entry)) {
                                        pendingExit[entry] = {
                                            Trash.remove(entry)
                                            prefs.history = (prefs.history + entry).sortedByDescending { it.at }
                                        }
                                    }
                                },
                                onPurge = { pendingPurge = entry }
                            )
                        }
                    }
                }

                PuiGhostButton("清空回收站", Modifier.fillMaxWidth()) { confirmClear = true }
            }

        }

        PuiTopFade(height = blurHeight, topAlpha = 0.5f)

        // 常驻胶囊：整站一键恢复
        if (entries.isNotEmpty()) {
            // 直接复用 PUI 的悬浮导航栏组件（单 Tab = 一颗胶囊），
            // 材质 / 形变 / 光效 / 阴影全部由库决定，和首页那条完全同源
            PuiFloatingNavBar(
                items = listOf("一键恢复"),
                selectedIndex = 0,
                onSelect = { confirmRestoreAll = true },
                // 单 Tab 没有「切换」——松手时 idx == selectedIndex，只会走 onReselect；
                // 不传它这个按钮就点不动（4.19 合并库之后一直如此）
                onReselect = { confirmRestoreAll = true },
                icons = listOf(PuiIcon.Refresh),
                backdrop = pillBackdrop,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = PuiBarMetrics.bottomMargin + bottomInset)
            )
        }
    }

    if (confirmRestoreAll) {
        AppDialog(
            title = "一键恢复？",
            onDismissRequest = { confirmRestoreAll = false },
            confirmText = "恢复",
            onConfirm = {
                confirmRestoreAll = false
                val all = entries
                if (all.isNotEmpty() && bulkAfterExit == null) {
                    bulkAfterExit = {
                        Trash.clear()
                        prefs.history = (prefs.history + all).sortedByDescending { it.at }
                    }
                    all.forEach { pendingExit[it] = null }
                }
            }
        ) {
            Text(
                "回收站里的 ${entries.size} 条记录会全部搬回「余额记录」，回收站随即清空。\n\n" +
                    "记录本身的时间不变，回去后按时间倒序排列。",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant
            )
        }
    }

    if (confirmClear) {
        ConfirmDialog(
            title = "清空回收站？",
            body = "这 ${entries.size} 条记录会被彻底删除，无法恢复。",
            confirmText = "彻底删除",
            onDismiss = { confirmClear = false },
            onConfirm = {
                confirmClear = false
                val all = entries
                if (all.isNotEmpty() && bulkAfterExit == null) {
                    bulkAfterExit = { Trash.clear() }
                    all.forEach { pendingExit[it] = null }
                }
            }
        )
    }

    pendingPurge?.let { entry ->
        ConfirmDialog(
            title = "彻底删除这条记录？",
            body = "${Fmt.clock(entry.at)} · ${Fmt.symbol(entry.currency)}${Fmt.amount(entry.total)}\n删除后无法恢复。",
            confirmText = "彻底删除",
            onDismiss = { pendingPurge = null },
            onConfirm = {
                pendingPurge = null
                if (!pendingExit.containsKey(entry)) {
                    pendingExit[entry] = { Trash.remove(entry) }
                }
            }
        )
    }
}

/**
 * 给回收站行套一层退场动画：高度收起 + 淡出。
 *
 * 关键点是「数据不能在点击那一刻就删」—— 行还在列表里，AnimatedVisibility 才有东西可缩；
 * 等动画播完（[MutableTransitionState.isIdle] 且 currentState 为 false）才回调 [onExited]，
 * 这时父级才真正把记录从 [Trash] 里移走。
 */
@Composable
private fun AnimatedTrashRow(
    entry: HistoryEntry,
    leaving: Boolean,
    onExited: () -> Unit,
    content: @Composable () -> Unit,
) {
    val state = remember(entry) { MutableTransitionState(true) }
    val currentOnExited by rememberUpdatedState(onExited)

    LaunchedEffect(leaving) {
        if (leaving) state.targetState = false
    }
    LaunchedEffect(state.isIdle, state.currentState) {
        if (state.isIdle && !state.currentState) currentOnExited()
    }
    AnimatedVisibility(
        visibleState = state,
        enter = fadeIn(tween(160)) + expandVertically(tween(200)),
        exit = fadeOut(tween(150)) + shrinkVertically(
            animationSpec = tween(240),
            shrinkTowards = Alignment.Top
        ),
    ) { content() }
}

/** 一条回收站记录：时间 + 金额，右侧「恢复 / 删除」。 */
@Composable
private fun TrashRow(
    entry: HistoryEntry,
    showDivider: Boolean,
    onRestore: () -> Unit,
    onPurge: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    Fmt.clock(entry.at),
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "${Fmt.symbol(entry.currency)}${Fmt.amount(entry.total)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant
                )
            }
            PuiLinkButton("恢复", onClick = onRestore)
            PuiLinkButton("删除", onClick = onPurge, color = scheme.error)
            Spacer(Modifier.width(4.dp))
        }
        if (showDivider) PuiDivider(startIndent = 16.dp)
    }
}

@Composable
private fun ConfirmDialog(
    title: String,
    body: String,
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AppDialog(
        title = title,
        onDismissRequest = onDismiss,
        confirmText = confirmText,
        onConfirm = onConfirm,
        destructive = true
    ) {
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
