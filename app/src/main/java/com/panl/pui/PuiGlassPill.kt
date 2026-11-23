package com.panl.pui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 和首页底部 NavBar 同一套材质的「玻璃胶囊按钮」。
 *
 * 材质本身只画三件事：半透明底色、顶部一道极淡的高光、0.5dp 描边 ——
 * **模糊不在这里画**：页面内容那一层通过 [NavBackdrop] + `progressiveTopBlur(backdrop = ...)`
 * 带一个「胶囊形状蒙版的原生模糊」，透过来看就是毛玻璃。
 *
 * 所以调用方必须做两件事：
 * 1. 用 [rememberNavBackdrop] 建一个 backdrop，交给页面内容层的模糊；
 * 2. 把这个 backdrop 传给本组件 —— 它会把自己的位置尺寸写回去，蒙版才对得上。
 */
@Composable
fun PuiGlassPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: NavBackdrop? = null,
    height: Dp = 56.dp,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    val fill = if (dark) Color(0xB3000000) else Color(0xB3FFFFFF)
    val edge = if (dark) Color.White.copy(alpha = 0.30f) else Color.Black.copy(alpha = 0.08f)

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 900f),
        label = "pillPress"
    )

    // 把几何信息写回 backdrop，内容层的模糊蒙版才知道该糊哪一块
    SideEffect {
        if (backdrop != null) {
            backdrop.pullX = ZERO
            backdrop.pullY = ZERO
            backdrop.press = ONE
        }
    }

    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .graphicsLayerScale(scale)
            .shadow(if (dark) 0.dp else 10.dp, CircleShape, clip = false)
            .onGloballyPositioned { coords ->
                backdrop?.let {
                    it.barOrigin = coords.positionInRoot()
                    it.barSize = coords.size
                }
            }
            .clip(CircleShape)
            .background(fill)
            .background(
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent)),
                CircleShape
            )
            .border(0.5.dp, edge, CircleShape)
            .clickableNoIndication(interaction) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = scheme.onSurface
        )
    }
}

private val ZERO = androidx.compose.animation.core.Animatable(0f)
private val ONE = androidx.compose.animation.core.Animatable(1f)

private fun Modifier.graphicsLayerScale(scale: Float) =
    this.graphicsLayer(scaleX = scale, scaleY = scale)

private fun Modifier.clickableNoIndication(
    interaction: MutableInteractionSource,
    onClick: () -> Unit,
) = this.clickable(interactionSource = interaction, indication = null, onClick = onClick)
