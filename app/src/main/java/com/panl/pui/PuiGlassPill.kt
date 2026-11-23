package com.panl.pui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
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

    // 触点光效：手指按下的位置会出现一团柔光，跟着手指走（和 NavBar 一致）
    var glowPos by remember { mutableStateOf(Offset.Zero) }
    var touching by remember { mutableStateOf(false) }
    val glowAlpha by animateFloatAsState(
        targetValue = if (touching) 0.30f else 0f,
        animationSpec = tween(durationMillis = if (touching) 140 else 260),
        label = "pillGlow",
    )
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
            // 底部投影：和 NavBar 同一套「逐层下沉 + 左右淡出」，只有下方有阴影；
            // 强度按用户要求再减半（每层 alpha 0.0138，叠加后视觉约为原来的一半）
            .capsuleBottomShadow(
                color = if (dark) Color.White else Color.Black,
                alpha = if (dark) 0.016f else 0.0138f,
                drop = 4.dp
            )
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

                    touching = true
                    glowPos = down.position
                    scope.launch { press.animateTo(PILL_PRESS_SCALE, PillPressSpring) }
                    scope.launch { pullX.animateTo(pullXFor(down.position.x), PillBounceSpring) }
                    scope.launch { pullY.animateTo(pullYFor(down.position.y), PillBounceSpring) }

                    var lastPX = pullX.value
                    var lastPY = pullY.value
                    var moved = 0f
                    var dragged = false
                    val slop = viewConfiguration.touchSlop

                    drag(down.id) { change ->
                        glowPos = change.position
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
                    touching = false
                    scope.launch { press.animateTo(1f, PillPressSpring) }
                    scope.launch { pullX.animateTo(0f, PillBounceSpring) }
                    scope.launch { pullY.animateTo(0f, PillBounceSpring) }
                    if (!dragged) onClick()
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // 触点光效：画在玻璃之上、文字之下。位置要反算回「未变形」的局部坐标，
        // 否则胶囊一拉伸光斑就跟着跑偏（和 NavBar 同一套算法）
        if (glowAlpha > 0.01f) {
            Canvas(Modifier.fillMaxSize()) {
                val px = pullX.value
                val py = pullY.value
                val sx = pillScaleX(px, py, press.value)
                val sy = pillScaleY(px, py, press.value)
                val cx = size.width / 2f
                val cy = size.height / 2f
                val tx = px * size.width / 2f
                val ty = py * size.height / 2f
                val local = Offset(
                    cx + (glowPos.x - cx - tx) / sx,
                    cy + (glowPos.y - cy - ty) / sy
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = glowAlpha),
                            Color.White.copy(alpha = glowAlpha * 0.45f),
                            Color.White.copy(alpha = 0f)
                        ),
                        center = local,
                        radius = 46.dp.toPx()
                    ),
                    radius = 46.dp.toPx(),
                    center = local
                )
            }
        }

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

/**
 * 只在**下方**出现的胶囊投影。
 *
 * 做法是把同一个胶囊路径逐层向下平移、叠着画：靠近主体处被覆盖次数最多、最浓，越往下越淡，
 * 露出来的月牙就是「光从上面来、影子往下折」的感觉。左右两端再用横向渐变淡出，
 * 否则圆角会把阴影「带」到两侧，看着像描边。
 */
private fun Modifier.capsuleBottomShadow(
    color: Color,
    alpha: Float,
    drop: Dp,
    layers: Int = 4,
    edgeFade: Float = 0.14f,
): Modifier = this.drawBehind {
    val spread = drop.toPx()
    val step = spread / layers
    val r = size.height / 2f
    val solid = color.copy(alpha = alpha)
    val clear = color.copy(alpha = 0f)
    for (i in 1..layers) {
        val d = step * i
        val capsule = Path().apply {
            addRoundRect(
                RoundRect(
                    rect = Rect(0f, d, size.width, size.height + d),
                    radiusX = r,
                    radiusY = r,
                )
            )
        }
        drawPath(
            capsule,
            Brush.horizontalGradient(
                0f to clear,
                edgeFade to solid,
                (1f - edgeFade) to solid,
                1f to clear,
                startX = 0f,
                endX = size.width,
            )
        )
    }
}
