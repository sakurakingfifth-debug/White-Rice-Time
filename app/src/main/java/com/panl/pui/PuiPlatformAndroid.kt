package com.panl.pui

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp

/**
 * 平台侧实现，移植自 pui-demo 的 androidMain/actual 部分（那边是 KMP，这里拍平成普通函数）。
 *
 * 只保留 navbar / 顶部模糊这条链路用得到的东西：
 * 顶部渐进模糊（含 NavBar 胶囊内的原生模糊）、metaball 熔接、liquid glass 折射、触感、状态栏高度。
 */

/** liquid glass 透镜的几何参数。[strength] 0 = 不生效（切换过程中），1 = 完全生效。 */
data class LensSpec(
    val center: Offset,
    val halfSize: Size,
    val radiusPx: Float,
    val strength: Float
)

private const val PROGRESSIVE_BLUR_AGSL = """
uniform shader content;
uniform float2 size;
uniform float blurH;
uniform float maxR;

// NavBar 胶囊（图层坐标系）
uniform float2 barCenter;
uniform float2 barHalf;
uniform float barRadius;
uniform float barBlur;
uniform float barOn;

float hash(float2 p) {
    return fract(52.9829189 * fract(dot(p, float2(0.06711056, 0.00583715))));
}

// 圆角矩形的有符号距离：<0 在内部
float sdRoundBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return length(max(q, float2(0.0, 0.0))) + min(max(q.x, q.y), 0.0) - r;
}

// 超椭圆的有符号距离（近似）：|x/a|^n + |y/b|^n = 1。栏体改形后蒙版要跟着变，
// 否则模糊只在圆角矩形里，超椭圆的角上会露白边。
float sdSquircle(float2 p, float2 b, float n) {
    float2 q = abs(p) / max(b, float2(1.0, 1.0));
    float d = pow(pow(q.x, n) + pow(q.y, n), 1.0 / n) - 1.0;
    return d * min(b.x, b.y);
}

// 黄金角螺旋采样，n 次
half4 spiralBlur(float2 c, float r, float rot, int n) {
    half4 acc = half4(0.0);
    float wsum = 0.0;
    for (int i = 0; i < 24; i++) {
        if (i >= n) break;
        float fi = float(i);
        float a = fi * 2.3999632 + rot;
        float rad = sqrt((fi + 0.5) / float(n)) * r;
        float2 p = clamp(c + float2(cos(a), sin(a)) * rad,
                         float2(0.5, 0.5), size - float2(0.5, 0.5));
        float w = 1.0 - 0.5 * (rad / r);
        acc += half4(content.eval(p)) * half(w);
        wsum += w;
    }
    return acc / half(wsum);
}

half4 main(float2 c) {
    // 顶部渐进模糊
    float t = clamp(1.0 - c.y / blurH, 0.0, 1.0);
    // pow(t, 0.55)：顶端一大段都维持在接近满半径，接近带底才快速衰减。
    // 原来的 t*(2-t) 衰减太快，只有最顶上十几像素是糊的，看起来像「没模糊」。
    float r = maxR * pow(t, 0.55);
    // 采样数跟着半径走：顶端半径最大才用满 32 次，越往下越少。
    // 这条带子占了整屏约 1/8 的像素，144Hz 屏上每帧 26M 次采样是压不住的主因。
    half4 col = (r < 0.75)
        ? half4(content.eval(c))
        : spiralBlur(c, r, hash(c) * 6.2831853,
                     8 + int(clamp(r / max(maxR, 0.001), 0.0, 1.0) * 16.0));

    // NavBar 胶囊内的毛玻璃
    if (barOn > 0.5) {
        // 栏体半径 = 半高 → Impeller 查表得 n = 2，也就是正圆角胶囊，
        // 直接复用圆角矩形 SDF 最省事（超椭圆那一支只在半径更小的形状上用）。
        // 半径必须钳到半尺寸：拉伸时高度会被压（scaleY 略小于 1），
        // 不钳的话圆角半径 > 半高，胶囊端头就会算歪、露出一条缝。
        float rr = min(barRadius, min(barHalf.x, barHalf.y));
        float d = sdRoundBox(c - barCenter, barHalf, rr);
        float k = 1.0 - smoothstep(-1.0, 1.0, d);
        if (k > 0.002) {
            half4 b = spiralBlur(c, barBlur, hash(c + float2(17.0, 31.0)) * 6.2831853, 14);
            col = mix(col, b, half(k));
        }
    }
    return col;
}
"""

@Composable
fun Modifier.puiProgressiveTopBlur(
    height: Dp,
    maxRadius: Dp,
    backdrop: NavBackdrop? = null
): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return this
    val shader = remember { RuntimeShader(PROGRESSIVE_BLUR_AGSL) }
    return this.graphicsLayer {
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("blurH", height.toPx())
        shader.setFloatUniform("maxR", maxRadius.toPx())

        // 胶囊几何：跟随 NavBar 的拉伸（pull / press）
        var barOn = 0f
        if (backdrop != null) {
            val px = backdrop.pullX?.value
            val py = backdrop.pullY?.value
            val pr = backdrop.press?.value
            val w = backdrop.barSize.width.toFloat()
            val h = backdrop.barSize.height.toFloat()
            if (px != null && py != null && pr != null && w > 0f && h > 0f) {
                // 用栏体实际生效的缩放/位移（已钳制），不要按 pullX/pullY 重算 ——
                // 重算的是没钳制的值，钳制之后蒙版会错位，模糊从端头漏出去
                val sx = backdrop.effScaleX
                val sy = backdrop.effScaleY
                val cx = backdrop.barOrigin.x - backdrop.origin.x + w / 2f + backdrop.effShiftX
                val cy = backdrop.barOrigin.y - backdrop.origin.y + h / 2f + backdrop.effShiftY
                shader.setFloatUniform("barCenter", cx, cy)
                // 蒙版比栏体收 1.5px：蒙版一旦比方框大一点点，模糊就会在端头外沿
                // 露出一圈「脏边」（深色页面上看是一块发灰的圆角）
                val inset = 1.5f
                shader.setFloatUniform(
                    "barHalf",
                    (w * sx / 2f - inset).coerceAtLeast(0f),
                    (h * sy / 2f - inset).coerceAtLeast(0f)
                )
                // 圆角跟着栏体常量走，不随纵向拉伸放大 —— 真实的圆角矩形被拉高时，
                // 半径是不变的，按 h/2 传会越拉越圆（改形前的胶囊才该那样）。
                shader.setFloatUniform("barRadius", PuiBarMetrics.cornerRadius.toPx())
                shader.setFloatUniform("barBlur", backdrop.blurPx)
                barOn = 1f
            }
        }
        shader.setFloatUniform("barOn", barOn)

        compositingStrategy = CompositingStrategy.Offscreen
        renderEffect = RenderEffect
            .createRuntimeShaderEffect(shader, "content")
            .asComposeRenderEffect()
    }
}

val PuiPlatformSupportsBlur: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU


@Composable
fun rememberStatusBarHeight(): Dp =
    WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

@Composable
fun Modifier.puiMetaball(blur: Dp, alphaBoost: Float): Modifier {
    val r = with(LocalDensity.current) { blur.toPx() / 2f }
    return this.graphicsLayer {
        // 只 boost alpha：颜色通道全 0，形状最后靠 layer 的 alpha 上色
        // 只动 alpha：RGB 原样保留，否则填充色会被抹成黑/白
        val matrix = android.graphics.ColorMatrix(
            floatArrayOf(
                1f, 0f, 0f, 0f, 0f,
                0f, 1f, 0f, 0f, 0f,
                0f, 0f, 1f, 0f, 0f,
                0f, 0f, 0f, alphaBoost, -alphaBoost * 127f
            )
        )
        val filter = android.graphics.ColorMatrixColorFilter(matrix)
        renderEffect = android.graphics.RenderEffect
            .createColorFilterEffect(
                filter,
                android.graphics.RenderEffect.createBlurEffect(r, r, android.graphics.Shader.TileMode.CLAMP)
            )
            .asComposeRenderEffect()
        compositingStrategy = CompositingStrategy.Offscreen
    }
}

private const val LENS_AGSL = """
uniform shader content;
uniform float2 uTextSize;
uniform float2 uCenter;
uniform float2 uHalf;
uniform float uRadius;
uniform float uStrength;

float sdRound(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return length(max(q, float2(0.0, 0.0))) + min(max(q.x, q.y), 0.0) - r;
}

half4 main(float2 fc) {
    float4 src = content.eval(fc);
    if (uStrength <= 0.001) return src;

    float2 p = fc - uCenter;
    float d = sdRound(p, uHalf, uRadius);
    float rim = 8.0;                        // 折射带宽度（px）
    if (d > rim) return src;                // 透镜之外原样

    float len = length(p);
    float2 dir = len > 0.001 ? p / len : float2(0.0, -1.0);

    // ① 轻微放大：向内取样（1.03 → 大 3%）。靠近边缘时放大系数渐变回 1.0，
    //    否则边界像素被重采样，曲线边缘会出现锯齿/台阶
    float inside = smoothstep(0.0, 8.0, -d);
    float2 q = p / mix(1.0, 1.03, inside);
    // ② 边缘折射：越靠边，采样越往外推
    float t = clamp(1.0 - max(d, 0.0) / rim, 0.0, 1.0);
    float bend = (1.0 - t) * (1.0 - t) * rim * 0.0;
    // 不再向外采样：外侧是更暗的栏体，会把一圈脏色吸进托盘。
    // 只保留「向内放大」，边缘用高光交代。
    float2 sp = uCenter + q;
    half4 col = content.eval(sp);

    // ③ 不再画缘光带 / 边线：FlClash 的胶囊是纯色平铺，
    //    加一圈高光反而成了「内描边」，缩到 1.5% 也还是看得出来。

    return mix(src, col, half(clamp(uStrength, 0.0, 1.0)));
}
"""

@Composable
fun Modifier.puiLensRefraction(spec: () -> LensSpec): Modifier {
    val shader = remember { RuntimeShader(LENS_AGSL) }
    return this.graphicsLayer {
        val s = spec()
        shader.setFloatUniform("uTextSize", size.width, size.height)
        shader.setFloatUniform("uCenter", s.center.x, s.center.y)
        shader.setFloatUniform("uHalf", s.halfSize.width, s.halfSize.height)
        shader.setFloatUniform("uRadius", s.radiusPx)
        shader.setFloatUniform("uStrength", s.strength)
        renderEffect = RenderEffect
            .createRuntimeShaderEffect(shader, "content")
            .asComposeRenderEffect()
        compositingStrategy = CompositingStrategy.Offscreen
    }
}
