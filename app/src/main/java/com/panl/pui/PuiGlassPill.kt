package com.panl.pui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.times
import kotlin.math.abs
import kotlinx.coroutines.launch

/** 胶囊自身最大拉伸比例：和 NavBar 一样，横向拉得短、纵向拉得长。 */
private const val PILL_MAX_PULL_X = 0.14f
private const val PILL_MAX_PULL_Y = 0.30f

/** 按下时整体收缩一点。 */
private const val PILL_PRESS_SCALE = 0.97f

private val PillPressSpring = spring<Float>(
    dampingRatio = 0.62f,
    stiffness = 900f
)

/** 回弹：阻尼小一点，会过冲到反方向再晃回原位。 */
private val PillBounceSpring = spring<Float>(
    dampingRatio = 0.42f,
    stiffness = 420f
)

/**
 * 和首页底部 NavBar 同一套材质的「玻璃胶囊按钮」，并且同样**跟手拉伸 + 松手回弹**。
 *
 * 材质只画三件事：半透明底色、顶部一道极淡的高光、0.5dp 描边 ——
 * 模糊不在这里画：页面内容那一层通过 [NavBackdrop] + `progressiveTopBlur(backdrop = ...)`
 * 带一个「胶囊形状蒙版的原生模糊」，透过来看就是毛玻璃；胶囊把自己的几何和拉伸状态写回
 * backdrop，模糊蒙版会跟着一起变形。
 *
 * 所以调用方必须：用 [rememberNavBackdrop] 建 backdrop 交给内容层的模糊，再把这个 backdrop 传进来。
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

    val scope = rememberCoroutineScope()
    val pullX = remember { Animatable(0f) }
    val pullY = remember { Animatable(0f) }
    val press = remember { Animatable(1f) }

    // 把拉伸状态交给 backdrop：模糊蒙版要跟着胶囊一起变形，否则拉出来的那截没有模糊
    SideEffect {
        backdrop?.let {
            it.pullX = pullX
            it.pullY = pullY
            it.press = press
        }
    }

    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .onGloballyPositioned { coords ->
                backdrop?.let {
                    it.barOrigin = coords.positionInRoot()
                    it.barSize = coords.size
                }
            }
            .graphicsLayer {
                val px = pullX.value
                val py = pullY.value
                scaleX = pillScaleX(px, py, press.value)
                scaleY = pillScaleY(px, py, press.value)
                // 远离手指的那一端固定、靠近手指的一端被拉出去
                translationX = px * size.width / 2f
                translationY = py * size.height / 2f
            }
            .shadow(if (dark) 0.dp else 10.dp, CircleShape, clip = false)
            .clip(CircleShape)
            .background(fill)
            .background(
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent)),
                CircleShape
            )
            .border(0.5.dp, edge, CircleShape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val w = size.width.toFloat()
                    val h = size.height.toFloat()
                    val halfW = w / 2f
                    val halfH = h / 2f

                    fun pullXFor(x: Float) =
                        ((x - halfW) / halfW).coerceIn(-2f, 2f).times(0.09f)
                            .coerceIn(-PILL_MAX_PULL_X, PILL_MAX_PULL_X)

                    fun pullYFor(y: Float): Float =
                        ((y - halfH) / halfH).coerceIn(-5f, 5f).times(0.14f)
                            .coerceIn(-PILL_MAX_PULL_Y, PILL_MAX_PULL_Y)

                    scope.launch { press.animateTo(PILL_PRESS_SCALE, PillPressSpring) }
                    scope.launch { pullX.animateTo(pullXFor(down.position.x), PillBounceSpring) }
                    scope.launch { pullY.animateTo(pullYFor(down.position.y), PillBounceSpring) }

                    var lastPX = pullX.value
                    var lastPY = pullY.value
                    var moved = 0f
                    var dragged = false
                    val slop = viewConfiguration.touchSlop

                    drag(down.id) { change ->
                        moved += change.positionChange().getDistance()
                        if (!dragged && moved > slop) dragged = true
                        if (dragged) {
                            // 低通：胶囊略带滞后地被拉着走，才有橡皮筋的粘滞感
                            val nx = lastPX + (pullXFor(change.position.x) - lastPX) * 0.4f
                            val ny = lastPY + (pullYFor(change.position.y) - lastPY) * 0.4f
                            lastPX = nx
                            lastPY = ny
                            scope.launch {
                                pullX.snapTo(nx)
                                pullY.snapTo(ny)
                            }
                        } else {
                            // 还没超过 slop：跟着手指轻微移动，别一按就弹回来
                            val nx = pullXFor(change.position.x) * 0.5f
                            val ny = pullYFor(change.position.y) * 0.5f
                            scope.launch {
                                pullX.snapTo(nx)
                                pullY.snapTo(ny)
                            }
                        }
                        change.consume()
                    }

                    // 松手：两个方向各自回弹（过冲再晃回来）；没拖动就当成点击
                    scope.launch { press.animateTo(1f, PillPressSpring) }
                    scope.launch { pullX.animateTo(0f, PillBounceSpring) }
                    scope.launch { pullY.animateTo(0f, PillBounceSpring) }
                    if (!dragged) onClick()
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = scheme.onSurface
        )
    }
}

private fun pillScaleX(px: Float, py: Float, press: Float) =
    (1f + abs(px)) * (1f - abs(py) * 0.15f) * press

private fun pillScaleY(px: Float, py: Float, press: Float) =
    (1f + abs(py)) * (1f - abs(px) * 0.25f) * press
