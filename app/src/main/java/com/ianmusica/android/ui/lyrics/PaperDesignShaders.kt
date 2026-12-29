package com.ianmusica.android.ui.lyrics

import android.graphics.Paint as AndroidPaint
import android.graphics.RuntimeShader
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.ianmusica.android.domain.PlayerBackgroundStyle
import com.ianmusica.android.playback.AlbumPalette
import io.github.neoruaa.glasmio.glass.render.isRuntimeShaderSupported
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * 全屏与常规播放页可选的 7 套 GPU 动态背景着色器风格：
 * - [AMLL_ISOLATION]（全屏默认）：移植自 `amll-dev/applemusic-like-lyrics`（OkLab 感知无浊丝绸流体 + 光波）
 * - [ECHO_RINGS]：同心声波光环（左右同心光波涟漪 + 封面温润色渐变，契合电影重影歌词）
 * - [SOFT_PASTEL]：柔光自适应浅彩（保留封面真实明度与丝绒/奶油空气感，亮封面自动切换深色清晰字体）
 * - [MESH_GRADIENT]：移植自 `paper-design/shaders`（6 色有机扭曲 + 中心漩涡 + 胶片微粒）
 * - [GOD_RAYS]：移植自 `paper-design/shaders`（5 色极坐标放射圣光 + 中心光晕 + 加色绽放）
 * - [GRAIN_GRADIENT]：移植自 `paper-design/shaders`（4 团有机液态流团 + Simplex/FBM 胶片颗粒渐变）
 * - [SMOKE_RING]：移植自 `paper-design/shaders`（双相循环极坐标 FBM 彩色流烟光环）
 */
enum class FullscreenShaderStyle(val key: String) {
    AMLL_ISOLATION("amll_isolation"),
    ECHO_RINGS("echo_rings"),
    SOFT_PASTEL("soft_pastel"),
    MESH_GRADIENT("mesh_gradient"),
    GOD_RAYS("god_rays"),
    GRAIN_GRADIENT("grain_gradient"),
    SMOKE_RING("smoke_ring");

    fun toPlayerBackgroundStyle(): PlayerBackgroundStyle = when (this) {
        AMLL_ISOLATION -> PlayerBackgroundStyle.AMLL_ISOLATION
        ECHO_RINGS -> PlayerBackgroundStyle.PAPER_ECHO_RINGS
        SOFT_PASTEL -> PlayerBackgroundStyle.PAPER_SOFT_PASTEL
        MESH_GRADIENT -> PlayerBackgroundStyle.PAPER_MESH
        GOD_RAYS -> PlayerBackgroundStyle.PAPER_GOD_RAYS
        GRAIN_GRADIENT -> PlayerBackgroundStyle.PAPER_GRAIN
        SMOKE_RING -> PlayerBackgroundStyle.PAPER_SMOKE_RING
    }

    companion object {
        fun fromKey(key: String?): FullscreenShaderStyle =
            entries.firstOrNull { it.key == key } ?: AMLL_ISOLATION
    }
}

/** 若 [PlayerBackgroundStyle] 属于 7 套 Paper Design / AMLL GPU 着色器族，则返回对应着色器枚举，否则返回 null。 */
fun PlayerBackgroundStyle.toFullscreenShaderStyleOrNull(): FullscreenShaderStyle? = when (this) {
    PlayerBackgroundStyle.AMLL_ISOLATION -> FullscreenShaderStyle.AMLL_ISOLATION
    PlayerBackgroundStyle.PAPER_ECHO_RINGS -> FullscreenShaderStyle.ECHO_RINGS
    PlayerBackgroundStyle.PAPER_SOFT_PASTEL -> FullscreenShaderStyle.SOFT_PASTEL
    PlayerBackgroundStyle.PAPER_MESH -> FullscreenShaderStyle.MESH_GRADIENT
    PlayerBackgroundStyle.PAPER_GOD_RAYS -> FullscreenShaderStyle.GOD_RAYS
    PlayerBackgroundStyle.PAPER_GRAIN -> FullscreenShaderStyle.GRAIN_GRADIENT
    PlayerBackgroundStyle.PAPER_SMOKE_RING -> FullscreenShaderStyle.SMOKE_RING
    else -> null
}

// ── 1. paper-design/shaders: mesh-gradient.ts (1:1 AGSL 移植) ─────────────────────────

internal const val PAPER_MESH_GRADIENT_AGSL = """
uniform float2 uResolution;
uniform float uTime;
uniform float3 uColor0;
uniform float3 uColor1;
uniform float3 uColor2;
uniform float3 uColor3;
uniform float3 uColor4;
uniform float3 uColor5;
uniform float uDistortion;
uniform float uSwirl;
uniform float uGrainOverlay;

float2 rotate2d(float2 uv, float th) {
    float c = cos(th);
    float s = sin(th);
    return float2(c * uv.x - s * uv.y, s * uv.x + c * uv.y);
}

float hash21(float2 p) {
    p = fract(p * float2(0.3183099, 0.3678794)) + 0.1;
    p += dot(p, p + 19.19);
    return fract(p.x * p.y);
}

float valueNoise(float2 st) {
    float2 i = floor(st);
    float2 f = fract(st);
    float a = hash21(i);
    float b = hash21(i + float2(1.0, 0.0));
    float c = hash21(i + float2(0.0, 1.0));
    float d = hash21(i + float2(1.0, 1.0));
    float2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float2 getPosition(float fi, float t) {
    float a = fi * 0.37;
    float b = 0.6 + fract(fi / 3.0) * 0.9;
    float c = 0.8 + fract((fi + 1.0) / 4.0);
    return 0.5 + 0.5 * float2(sin(t * b + a), cos(t * c + a * 1.5));
}

half4 main(float2 fragCoord) {
    float2 res = max(uResolution, float2(1.0));
    // 居中 cover 映射至 [-0.5..0.5] 对象 UV，再平移至 [0..1]
    float minSide = min(res.x, res.y);
    float2 uv = (fragCoord - res * 0.5) / max(res.x, res.y) + 0.5;
    float2 grainUV = (fragCoord / minSide) * 260.0;

    float t = 0.5 * (uTime + 41.5);

    float radius = smoothstep(0.0, 1.0, length(uv - 0.5));
    float center = 1.0 - radius;
    for (int i = 1; i <= 2; i++) {
        float fi = float(i);
        uv.x += uDistortion * center / fi * sin(t + fi * 0.4 * smoothstep(0.0, 1.0, uv.y))
            * cos(0.2 * t + fi * 2.4 * smoothstep(0.0, 1.0, uv.y));
        uv.y += uDistortion * center / fi * cos(t + fi * 2.0 * smoothstep(0.0, 1.0, uv.x));
    }

    float2 uvRot = rotate2d(uv - 0.5, -3.0 * uSwirl * radius) + 0.5;

    float3 colSum = float3(0.0);
    float wSum = 0.0;

    float w0 = 1.0 / (pow(max(length(uvRot - getPosition(0.0, t)), 0.0001), 3.5) + 0.001);
    colSum += uColor0 * w0; wSum += w0;
    float w1 = 1.0 / (pow(max(length(uvRot - getPosition(1.0, t)), 0.0001), 3.5) + 0.001);
    colSum += uColor1 * w1; wSum += w1;
    float w2 = 1.0 / (pow(max(length(uvRot - getPosition(2.0, t)), 0.0001), 3.5) + 0.001);
    colSum += uColor2 * w2; wSum += w2;
    float w3 = 1.0 / (pow(max(length(uvRot - getPosition(3.0, t)), 0.0001), 3.5) + 0.001);
    colSum += uColor3 * w3; wSum += w3;
    float w4 = 1.0 / (pow(max(length(uvRot - getPosition(4.0, t)), 0.0001), 3.5) + 0.001);
    colSum += uColor4 * w4; wSum += w4;
    float w5 = 1.0 / (pow(max(length(uvRot - getPosition(5.0, t)), 0.0001), 3.5) + 0.001);
    colSum += uColor5 * w5; wSum += w5;

    float3 color = colSum / max(0.0001, wSum);

    if (uGrainOverlay > 0.0) {
        float g1 = valueNoise(rotate2d(grainUV, 1.0) + float2(3.0));
        float g2 = valueNoise(rotate2d(grainUV, 2.0) + float2(-1.0));
        float grain = pow(max(mix(g1, g2, 0.5), 0.0001), 1.3);
        float gv = grain * 2.0 - 1.0;
        float3 gCol = float3(step(0.0, gv));
        float gStr = pow(max(uGrainOverlay * abs(gv), 0.0001), 0.8);
        color = mix(color, gCol, min(1.0, 0.28 * gStr));
    }

    // 防 8-bit 色带抖动
    color += (1.0 / 256.0) * (fract(sin(dot(0.014 * fragCoord, float2(12.9898, 78.233))) * 43758.5453) - 0.5);
    return half4(half3(clamp(color, 0.0, 1.0)), half(1.0));
}
"""

// ── 2. amll-dev/applemusic-like-lyrics: isolation.frag.glsl (1:1 AGSL 移植) ───────────

internal const val AMLL_ISOLATION_OKLAB_AGSL = """
uniform float2 uResolution;
uniform float uTime;
uniform float3 uOk0;
uniform float3 uOk1;
uniform float3 uOk2;
uniform float3 uOk3;
uniform float3 uRandom;
uniform float4 uFlowParams;

float2 rotatePoint(float2 pt, float angle) {
    float s = sin(angle);
    float c = cos(angle);
    return float2(pt.x * c - pt.y * s, pt.x * s + pt.y * c);
}

float2 gradientHash(float2 pt) {
    return fract(sin(float2(dot(pt, float2(127.1, 311.7)), dot(pt, float2(269.5, 183.3)))) * 43758.5453);
}

float gradientNoise(float2 pt) {
    float2 cell = floor(pt);
    float2 off = fract(pt);
    float2 eased = off * off * (3.0 - 2.0 * off);
    float lower = mix(
        dot(-1.0 + 2.0 * gradientHash(cell), off),
        dot(-1.0 + 2.0 * gradientHash(cell + float2(1.0, 0.0)), off - float2(1.0, 0.0)),
        eased.x
    );
    float upper = mix(
        dot(-1.0 + 2.0 * gradientHash(cell + float2(0.0, 1.0)), off - float2(0.0, 1.0)),
        dot(-1.0 + 2.0 * gradientHash(cell + float2(1.0, 1.0)), off - float2(1.0, 1.0)),
        eased.x
    );
    return 0.5 + 0.5 * mix(lower, upper, eased.y);
}

float encodeSrgb(float ch) {
    return ch <= 0.0031308 ? 12.92 * max(ch, 0.0) : 1.055 * pow(max(ch, 0.00001), 1.0 / 2.4) - 0.055;
}

float3 okLabToSrgb(float3 c) {
    float lRoot = c.x + 0.3963377774 * c.y + 0.2158037573 * c.z;
    float mRoot = c.x - 0.1055613458 * c.y - 0.0638541728 * c.z;
    float sRoot = c.x - 0.0894841775 * c.y - 1.2914855480 * c.z;
    float l = lRoot * lRoot * lRoot;
    float m = mRoot * mRoot * mRoot;
    float s = sRoot * sRoot * sRoot;
    float3 lin = float3(
        4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
        -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
        -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s
    );
    return float3(encodeSrgb(lin.r), encodeSrgb(lin.g), encodeSrgb(lin.b));
}

float3 applyLightWave(float3 okLabColor, float2 uv) {
    float2 pt = -1.0 + 1.5 * uv;
    float x = pt.x;
    float y = pt.y;
    float time = uTime * 0.22;
    float yPhase = y / 0.3;
    float xPhase = x / 0.2;
    float timeWarp = cos(sin(time) * 2.0) * 0.1;
    float movement = (x + y) * 0.001 + timeWarp + sin(x * 0.01);
    float wave1 = sin(yPhase + 2.0 * time + uRandom.x) * 0.5 - yPhase - xPhase * 0.5;
    float wave2 = cos(wave1 + sin(movement + time) + sin(y * 0.025 + time) + sin((x + y) * 0.01) * 3.0 + uRandom.y);
    float wave3 = abs(sin(wave2 + cos(yPhase + time + xPhase + wave2) + cos(xPhase) + sin(x * 0.001) + uRandom.z));
    okLabColor.x = clamp(okLabColor.x * (1.12 - 0.12 * wave3), 0.0, 1.0);
    return okLabToSrgb(okLabColor);
}

float ign(float2 p) {
    return fract(52.9829189 * fract(dot(p, float2(0.06711056, 0.00583715))));
}

half4 main(float2 fragCoord) {
    float2 res = max(uResolution, float2(1.0));
    float2 uv = fragCoord / res;
    float2 gp = uv - 0.5;
    float degree = gradientNoise(float2(uTime * 0.1 + uRandom.x * 0.07, gp.x * gp.y + uRandom.y * 0.07));
    float noiseAngle = ((degree - 0.5) * 720.0 + 180.0) * 3.14159265 / 180.0;
    gp = rotatePoint(gp, noiseAngle);

    float freq = uFlowParams.x;
    float amp = uFlowParams.y;
    float speed = uTime * uFlowParams.z;
    gp.x += sin(gp.y * freq + speed) / amp;
    gp.y += sin(gp.x * freq * 1.5 + speed) / (amp * 0.5);

    float rotatedX = rotatePoint(gp, uFlowParams.w).x;
    float horizontal = smoothstep(-0.3, 0.2, rotatedX);
    float3 okLabColor = mix(
        mix(uOk0, uOk1, horizontal),
        mix(uOk2, uOk3, horizontal),
        1.0 - smoothstep(-0.3, 0.5, gp.y)
    );
    float3 color = applyLightWave(okLabColor, uv);

    // Interleaved Gradient Noise 消色带抖动
    float2 dp = fragCoord + uRandom.xy * 97.0;
    float3 dither = (float3(ign(dp), ign(dp + float2(17.0, 59.0)), ign(dp + float2(71.0, 23.0))) - 0.5) / 255.0;
    color = clamp(color + dither, 0.0, 1.0);
    return half4(half3(color), half(1.0));
}
"""

// ── 3. paper-design/shaders: god-rays.ts (1:1 AGSL 移植) ──────────────────────────────

internal const val PAPER_GOD_RAYS_AGSL = """
uniform float2 uResolution;
uniform float uTime;
uniform float3 uColorBack;
uniform float3 uColorBloom;
uniform float3 uColor0;
uniform float3 uColor1;
uniform float3 uColor2;
uniform float3 uColor3;
uniform float3 uColor4;

float2 rotate2d(float2 uv, float th) {
    float c = cos(th);
    float s = sin(th);
    return float2(c * uv.x - s * uv.y, s * uv.x + c * uv.y);
}

float hash11(float p) {
    p = fract(p * 0.3183099) + 0.1;
    p *= p + 19.19;
    return fract(p * p);
}

float hash21(float2 p) {
    p = fract(p * float2(0.3183099, 0.3678794)) + 0.1;
    p += dot(p, p + 19.19);
    return fract(p.x * p.y);
}

float valueNoise(float2 st) {
    float2 i = floor(st);
    float2 f = fract(st);
    float a = hash21(i);
    float b = hash21(i + float2(1.0, 0.0));
    float c = hash21(i + float2(0.0, 1.0));
    float d = hash21(i + float2(1.0, 1.0));
    float2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float raysShape(float2 uv, float r, float freq, float intensity) {
    float TWO_PI = 6.28318530718;
    float a = atan(uv.y, uv.x);
    float2 left = float2(a * freq, r);
    float2 right = float2(fract(a / TWO_PI) * TWO_PI * freq, r);
    float nL = pow(max(valueNoise(left), 0.0001), intensity);
    float nR = pow(max(valueNoise(right), 0.0001), intensity);
    return mix(nR, nL, smoothstep(-0.15, 0.15, uv.x));
}

half4 main(float2 fragCoord) {
    float2 res = max(uResolution, float2(1.0));
    // 光源略偏上方中心，营造剧场穹顶圣光感
    float2 shapeUV = (fragCoord - float2(res.x * 0.5, res.y * 0.32)) / min(res.x, res.y);

    float t = 0.22 * uTime;
    float radius = length(shapeUV);
    float spots = 6.5 * 0.32;
    float intensity = 4.0 - 3.0 * 0.82;
    float density = 6.0 * 0.42;
    float bloom = 0.58;

    float midSize = 10.0 * 0.22;
    float middleShape = pow(0.68, 0.3) * (1.0 - smoothstep(0.02 * midSize, midSize, 3.0 * radius));
    middleShape = pow(max(middleShape, 0.0001), 5.0);

    float3 accumColor = float3(0.0);
    float accumAlpha = 0.0;

    for (int i = 0; i < 5; i++) {
        float fi = float(i);
        float2 rotUV = rotate2d(shapeUV, fi + 1.0);
        float r1 = radius * (1.0 + 0.4 * fi) - 3.0 * t;
        float r2 = 0.5 * radius * (1.0 + spots) - 2.0 * t;
        float f = mix(1.0, 3.0 + 0.5 * fi, hash11(fi * 15.0)) * density;

        float ray = raysShape(rotUV, r1, 5.0 * f, intensity);
        ray *= raysShape(rotUV, r2, 4.0 * f, intensity);
        ray += (1.0 + 4.0 * ray) * middleShape;
        ray = clamp(ray, 0.0, 1.0);

        float3 c = uColor0;
        if (i == 1) c = uColor1;
        else if (i == 2) c = uColor2;
        else if (i == 3) c = uColor3;
        else if (i == 4) c = uColor4;

        float srcAlpha = 0.72 * ray;
        float3 srcColor = c * srcAlpha;

        float3 alphaBlendC = accumColor + (1.0 - accumAlpha) * srcColor;
        float alphaBlendA = accumAlpha + (1.0 - accumAlpha) * srcAlpha;
        float3 addBlendC = accumColor + srcColor;
        float addBlendA = accumAlpha + srcAlpha;

        accumColor = mix(alphaBlendC, addBlendC, bloom);
        accumAlpha = mix(alphaBlendA, addBlendA, bloom);
    }

    float3 withOverlay = accumColor + accumAlpha * (uColorBloom * 0.35);
    accumColor = mix(accumColor, withOverlay, bloom);

    float3 color = accumColor + (1.0 - clamp(accumAlpha, 0.0, 1.0)) * uColorBack;
    color += (1.0 / 256.0) * (fract(sin(dot(0.014 * fragCoord, float2(12.9898, 78.233))) * 43758.5453) - 0.5);
    return half4(half3(clamp(color, 0.0, 1.0)), half(1.0));
}
"""

// ── 4. paper-design/shaders: grain-gradient.ts (Blob 形态 1:1 AGSL 移植) ───────────────

internal const val PAPER_GRAIN_GRADIENT_AGSL = """
uniform float2 uResolution;
uniform float uTime;
uniform float3 uColorBack;
uniform float3 uColor0;
uniform float3 uColor1;
uniform float3 uColor2;
uniform float3 uColor3;
uniform float3 uColor4;

float2 rotate2d(float2 uv, float th) {
    float c = cos(th);
    float s = sin(th);
    return float2(c * uv.x - s * uv.y, s * uv.x + c * uv.y);
}

float hash21(float2 p) {
    p = fract(p * float2(0.3183099, 0.3678794)) + 0.1;
    p += dot(p, p + 19.19);
    return fract(p.x * p.y);
}

float valueNoiseR(float2 st) {
    float2 i = floor(st);
    float2 f = fract(st);
    float a = hash21(i);
    float b = hash21(i + float2(1.0, 0.0));
    float c = hash21(i + float2(0.0, 1.0));
    float d = hash21(i + float2(1.0, 1.0));
    float2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float3 permute(float3 x) { return mod(((x * 34.0) + 1.0) * x, 289.0); }

float snoise(float2 v) {
    float4 C = float4(0.211324865405187, 0.366025403784439, -0.577350269189626, 0.024390243902439);
    float2 i = floor(v + dot(v, C.yy));
    float2 x0 = v - i + dot(i, C.xx);
    float2 i1 = (x0.x > x0.y) ? float2(1.0, 0.0) : float2(0.0, 1.0);
    float4 x12 = x0.xyxy + C.xxzz;
    x12.xy -= i1;
    i = mod(i, 289.0);
    float3 p = permute(permute(i.y + float3(0.0, i1.y, 1.0)) + i.x + float3(0.0, i1.x, 1.0));
    float3 m = max(0.5 - float3(dot(x0, x0), dot(x12.xy, x12.xy), dot(x12.zw, x12.zw)), 0.0);
    m = m * m;
    m = m * m;
    float3 x = 2.0 * fract(p * C.www) - 1.0;
    float3 h = abs(x) - 0.5;
    float3 ox = floor(x + 0.5);
    float3 a0 = x - ox;
    m *= 1.79284291400159 - 0.85373472095314 * (a0 * a0 + h * h);
    float3 g;
    g.x = a0.x * x0.x + h.x * x0.y;
    g.yz = a0.yz * x12.xz + h.yz * x12.yw;
    return 130.0 * dot(m, g);
}

float4 fbmR(float2 n0, float2 n1, float2 n2, float2 n3) {
    float amp = 0.2;
    float4 total = float4(0.0);
    for (int i = 0; i < 3; i++) {
        n0 = rotate2d(n0, 0.3);
        n1 = rotate2d(n1, 0.3);
        n2 = rotate2d(n2, 0.3);
        n3 = rotate2d(n3, 0.3);
        total.x += valueNoiseR(n0) * amp;
        total.y += valueNoiseR(n1) * amp;
        total.z += valueNoiseR(n2) * amp;
        total.w += valueNoiseR(n3) * amp;
        n0 *= 1.99; n1 *= 1.99; n2 *= 1.99; n3 *= 1.99;
        amp *= 0.6;
    }
    return total;
}

half4 main(float2 fragCoord) {
    float2 res = max(uResolution, float2(1.0));
    float2 shapeUV = (fragCoord - res * 0.5) / min(res.x, res.y) * 0.92;
    // 严格对齐 paper-design/shaders `grain_uv = shape_uv * v_objectBoxSize * 0.7` (~560px 基准尺度)，
    // 使 snoise(0.5/0.2) 呈现细腻胶片 risograph 质感，同时 fbmR(0.001..0.003) 驱动大尺度有机云雾边缘
    float2 grainUV = (fragCoord - res * 0.5) / min(res.x, res.y) * 560.0;

    float t = 0.2 * (uTime + 7.0);
    float2 f1 = 0.26 * float2(1.3 * sin(t), 0.2 + 1.3 * cos(0.6 * t + 4.0));
    float2 f2 = 0.22 * float2(1.2 * sin(-t), 1.3 * sin(1.6 * t));
    float2 f3 = 0.26 * float2(1.7 * cos(-0.6 * t), cos(-1.6 * t));
    float2 f4 = 0.30 * float2(1.4 * cos(0.8 * t), 1.2 * sin(-0.6 * t - 3.0));

    float shape = 0.52 * pow(max(1.0 - clamp(length(shapeUV + f1), 0.0, 1.0), 0.0001), 4.2);
    shape += 0.52 * pow(max(1.0 - clamp(length(shapeUV + f2), 0.0, 1.0), 0.0001), 4.2);
    shape += 0.52 * pow(max(1.0 - clamp(length(shapeUV + f3), 0.0, 1.0), 0.0001), 4.2);
    shape += 0.52 * pow(max(1.0 - clamp(length(shapeUV + f4), 0.0, 1.0), 0.0001), 4.2);

    shape = smoothstep(0.0, 0.92, shape);
    float edge = smoothstep(0.18, 0.28, shape);
    shape = mix(0.0, shape, edge);

    float baseNoise = snoise(grainUV * 0.5);
    float4 fbmVals = fbmR(0.002 * grainUV + 10.0, 0.003 * grainUV, 0.001 * grainUV, rotate2d(0.4 * grainUV, 2.0));
    float grainDist = baseNoise * snoise(grainUV * 0.2) - fbmVals.x - fbmVals.y;
    float rawNoise = clamp(0.75 * baseNoise - fbmVals.w - fbmVals.z, 0.0, 1.0);

    float colorsCount = 5.0;
    float softness = 0.72;
    shape += 0.42 * (2.0 / colorsCount) * (grainDist + 0.5);
    shape += 0.14 * (10.0 / colorsCount) * rawNoise;

    float aa = 0.006;
    shape = clamp(shape - 0.5 / colorsCount, 0.0, 1.0);
    float totalShape = smoothstep(0.0, softness + 2.0 * aa, clamp(shape * colorsCount, 0.0, 1.0));
    float mixer = shape * (colorsCount - 1.0);

    float3 grad = uColor0;
    float lo = 0.5 - 0.5 * softness - aa;
    float hi = 0.5 + 0.5 * softness + aa;
    grad = mix(grad, uColor1, smoothstep(lo, hi, clamp(mixer - 0.0, 0.0, 1.0)));
    grad = mix(grad, uColor2, smoothstep(lo, hi, clamp(mixer - 1.0, 0.0, 1.0)));
    grad = mix(grad, uColor3, smoothstep(lo, hi, clamp(mixer - 2.0, 0.0, 1.0)));
    grad = mix(grad, uColor4, smoothstep(lo, hi, clamp(mixer - 3.0, 0.0, 1.0)));

    float3 color = grad * totalShape + uColorBack * (1.0 - totalShape);
    // 细微胶片颗粒质感
    float filmGrain = (hash21(fragCoord * 0.75 + fract(uTime) * 19.0) - 0.5) * 0.032;
    color = clamp(color + filmGrain, 0.0, 1.0);
    return half4(half3(color), half(1.0));
}
"""

// ── 5. paper-design/shaders: smoke-ring.ts (1:1 AGSL 移植) ────────────────────────────

internal const val PAPER_SMOKE_RING_AGSL = """
uniform float2 uResolution;
uniform float uTime;
uniform float3 uColorBack;
uniform float3 uColor0;
uniform float3 uColor1;
uniform float3 uColor2;
uniform float3 uColor3;
uniform float3 uColor4;

float hash21(float2 p) {
    p = fract(p * float2(0.3183099, 0.3678794)) + 0.1;
    p += dot(p, p + 19.19);
    return fract(p.x * p.y);
}

float valueNoise(float2 st) {
    float2 i = floor(st);
    float2 f = fract(st);
    float a = hash21(i);
    float b = hash21(i + float2(1.0, 0.0));
    float c = hash21(i + float2(0.0, 1.0));
    float d = hash21(i + float2(1.0, 1.0));
    float2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float2 fbm2(float2 n0, float2 n1) {
    float2 total = float2(0.0);
    float amp = 0.4;
    for (int i = 0; i < 5; i++) {
        total.x += valueNoise(n0) * amp;
        total.y += valueNoise(n1) * amp;
        n0 *= 1.99;
        n1 *= 1.99;
        amp *= 0.65;
    }
    return total;
}

float getSmokeNoise(float2 uv, float2 pUv, float t, float noiseScale) {
    float TWO_PI = 6.28318530718;
    float2 pUvL = pUv + 0.03 * t;
    float period = max(abs(noiseScale * TWO_PI), 0.0001);
    float2 pUvR = float2(fract(pUv.x / period) * period, pUv.y) + 0.03 * t;
    float2 n = fbm2(pUvL, pUvR);
    return mix(n.y, n.x, smoothstep(-0.25, 0.25, uv.x));
}

half4 main(float2 fragCoord) {
    float2 res = max(uResolution, float2(1.0));
    float2 shapeUV = (fragCoord - res * 0.5) / min(res.x, res.y) * 1.12;

    float t = uTime * 0.9;
    float cycleDuration = 3.0;
    float period2 = 2.0 * cycleDuration;
    float localTime1 = fract((0.1 * t + cycleDuration) / period2) * period2;
    float localTime2 = fract((0.1 * t) / period2) * period2;
    float timeBlend = 0.5 + 0.5 * sin(0.1 * t * 3.14159265 / cycleDuration - 0.5 * 3.14159265);

    float noiseScale = 2.6;
    float atg = atan(shapeUV.y, shapeUV.x) + 0.001;
    float l = length(shapeUV);
    float radialOff = 0.5 * l - inversesqrt(max(0.0001, l));
    float2 puv1 = float2(atg, localTime1 - radialOff) * noiseScale;
    float2 puv2 = float2(atg, localTime2 - radialOff) * noiseScale;

    float noise = mix(getSmokeNoise(shapeUV, puv1, t, noiseScale), getSmokeNoise(shapeUV, puv2, t, noiseScale), timeBlend);
    shapeUV *= (0.78 + 1.15 * noise);

    float radius = 0.34;
    float thickness = 0.62;
    float innerShape = 1.25;
    float dist = length(shapeUV);
    float ringShape = (1.0 - smoothstep(radius, radius + thickness, dist))
        * smoothstep(max(0.0, radius - pow(innerShape, 3.0) * thickness * 0.25), radius, dist);

    float mixer = ringShape * ringShape * 4.0;
    float3 grad = uColor4;
    grad = mix(grad, uColor3, clamp(mixer - 0.0, 0.0, 1.0));
    grad = mix(grad, uColor2, clamp(mixer - 1.0, 0.0, 1.0));
    grad = mix(grad, uColor1, clamp(mixer - 2.0, 0.0, 1.0));
    grad = mix(grad, uColor0, clamp(mixer - 3.0, 0.0, 1.0));

    float3 color = grad * ringShape + uColorBack * (1.0 - ringShape);
    color += (1.0 / 256.0) * (fract(sin(dot(0.014 * fragCoord, float2(12.9898, 78.233))) * 43758.5453) - 0.5);
    return half4(half3(clamp(color, 0.0, 1.0)), half(1.0));
}
"""

// ── 6. 同心声波光环 Echo Rings（复刻电影重影舞台的左右声波涟漪 + 封面温润渐变）────

internal const val PAPER_ECHO_RINGS_AGSL = """
uniform float2 uResolution;
uniform float uTime;
uniform float3 uColorBack;
uniform float3 uColor0;
uniform float3 uColor1;
uniform float3 uColorBloom;

half4 main(float2 fragCoord) {
    float2 res = max(uResolution, float2(1.0));
    float2 uv = fragCoord / res;
    float aspect = res.x / res.y;

    // 柔和非对称水平基底渐变（左暗沉右微亮，突出居中电影字幕可读性）
    float baseGrad = smoothstep(0.0, 1.0, uv.x * 0.85 + 0.15 * sin(uv.y * 2.2 + uTime * 0.12));
    float3 baseCol = mix(mix(uColorBack, uColor0, 0.52), mix(uColor0, uColor1, 0.65), baseGrad);

    // 左右双声波源（位于屏幕两侧边缘之外），向外缓慢扩散同心光环与暗影沟槽
    float2 p = float2((uv.x - 0.5) * aspect, uv.y - 0.5);
    float sideX = aspect * 0.58;
    float breath = 0.035 * sin(uTime * 0.45);
    float dL = length(p - float2(-sideX, 0.02 + breath));
    float dR = length(p - float2(sideX, -0.02 - breath));

    float t = uTime * 0.55;
    float envL = exp(-dL * 2.45);
    float envR = exp(-dR * 2.25);

    // 双频叠波构造立体透镜涟漪（亮脊 + 深沟）
    float waveL = sin(dL * 24.0 - t) * 0.65 + sin(dL * 11.5 - t * 0.65 + 1.2) * 0.35;
    float waveR = sin(dR * 22.0 - t * 1.08 + 0.8) * 0.65 + sin(dR * 10.5 - t * 0.72) * 0.35;

    float darkGrooveL = smoothstep(-0.15, -0.92, waveL) * envL * 0.58;
    float darkGrooveR = smoothstep(-0.10, -0.92, waveR) * envR * 0.42;
    float brightCrestL = smoothstep(0.15, 0.96, waveL) * envL * 0.34;
    float brightCrestR = smoothstep(0.12, 0.96, waveR) * envR * 0.52;

    float3 col = baseCol;
    col = mix(col, uColorBack * 0.55, clamp(darkGrooveL + darkGrooveR, 0.0, 0.72));
    col += uColorBloom * (brightCrestL * 0.48 + brightCrestR * 0.62);

    // 中央轻柔阅读光晕区，让前景字幕与背后重影层次更通透
    float centerGlow = exp(-dot(p * float2(0.75, 1.35), p * float2(0.75, 1.35)) * 1.4);
    col = mix(col, mix(uColor0, uColor1, 0.45), centerGlow * 0.14);

    // 8-bit 防色带抖动
    col += (1.0 / 256.0) * (fract(sin(dot(0.014 * fragCoord, float2(12.9898, 78.233))) * 43758.5453) - 0.5);
    return half4(half3(clamp(col, 0.0, 1.0)), half(1.0));
}
"""

// ── 7. 柔光自适应浅彩 Soft Pastel（复刻图 1/5 的空气感渐变，亮封面清透浅彩、暗封面莫兰迪丝绒）─

internal const val PAPER_SOFT_PASTEL_AGSL = """
uniform float2 uResolution;
uniform float uTime;
uniform float3 uPastel0;
uniform float3 uPastel1;
uniform float3 uPastel2;
uniform float3 uPastel3;

float hash21(float2 p) {
    p = fract(p * float2(0.3183099, 0.3678794)) + 0.1;
    p += dot(p, p + 19.19);
    return fract(p.x * p.y);
}

half4 main(float2 fragCoord) {
    float2 res = max(uResolution, float2(1.0));
    float2 uv = fragCoord / res;
    float t = uTime * 0.18;

    // 4 个超柔大半径色团在四角与中轴缓慢漫游，营造丝绸般无缝过渡
    float2 p0 = float2(0.18 + 0.14 * sin(t * 0.9), 0.22 + 0.14 * cos(t * 0.7));
    float2 p1 = float2(0.82 + 0.12 * cos(t * 0.8 + 1.1), 0.25 + 0.15 * sin(t * 0.6 + 0.5));
    float2 p2 = float2(0.24 + 0.15 * cos(t * 0.7 + 2.3), 0.80 + 0.12 * sin(t * 0.85 + 1.4));
    float2 p3 = float2(0.78 + 0.14 * sin(t * 0.75 + 3.1), 0.78 + 0.14 * cos(t * 0.65 + 2.1));

    float w0 = exp(-dot(uv - p0, uv - p0) * 2.35);
    float w1 = exp(-dot(uv - p1, uv - p1) * 2.25);
    float w2 = exp(-dot(uv - p2, uv - p2) * 2.30);
    float w3 = exp(-dot(uv - p3, uv - p3) * 2.20);
    float wSum = max(w0 + w1 + w2 + w3, 0.0001);

    float3 col = (uPastel0 * w0 + uPastel1 * w1 + uPastel2 * w2 + uPastel3 * w3) / wSum;

    // 极细腻哑光纸面微粒（消除大面积浅色渐变色带）
    float fineGrain = (hash21(fragCoord * 0.65) - 0.5) * 0.014;
    col = clamp(col + fineGrain, 0.0, 1.0);
    return half4(half3(col), half(1.0));
}
"""

// ── 换歌 820ms 感知均匀 OkLab 调色板平滑过渡 + 原生 Paint GPU AGSL Modifier ─────────────

internal data class BlendedAmllPaletteHolder(
    var currentColors: Array<Color>,
    var currentDark: Color,
    var currentBloom: Color,
    var currentOkLab: FloatArray,
    var currentPastel: Array<Color>,
)

/** 生成按每首歌稳定派生的 AMLL Isolation 流动参数（确保每张封面有独特波纹方向，同封面恒定）。 */
internal fun deriveIsolationFlowSeed(seedKey: String): Pair<FloatArray, FloatArray> {
    var h = seedKey.hashCode() * 73856093 xor 0x5BD1E995
    fun next01(): Float {
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return ((h and 0x7FFFFFFF).toDouble() / 0x7FFFFFFF.toDouble()).toFloat()
    }
    val uRandom = floatArrayOf(next01() * 6.28f, next01() * 6.28f, next01() * 6.28f)
    val dir = if (next01() > 0.5f) 1f else -1f
    val uFlow = floatArrayOf(
        2.6f + next01() * 2.2f, // frequency
        6.5f + next01() * 4.5f, // amplitude divisor
        dir * (0.28f + next01() * 0.22f), // flow speed
        next01() * 3.1415927f, // gradient axis tilt
    )
    return uRandom to uFlow
}

@Composable
internal fun rememberPaperShaderBackdropModifier(
    style: FullscreenShaderStyle,
    targetPalette: AmllCoverPalette,
    seedKey: String,
    clockSecProvider: () -> Float,
): Modifier {
    // 换歌独立 820ms 感知均匀 OkLab 插值器：不依赖播放状态与流动速度，暂停或 0 倍速切歌同样丝滑变色
    val blended = remember {
        BlendedAmllPaletteHolder(
            currentColors = targetPalette.colors.toTypedArray(),
            currentDark = targetPalette.backdropDark,
            currentBloom = targetPalette.bloomColor,
            currentOkLab = targetPalette.okLabFour.copyOf(),
            currentPastel = targetPalette.pastelColors.toTypedArray(),
        )
    }
    val blendVersion = remember { mutableIntStateOf(0) }
    var initialized by remember { mutableStateOf(false) }

    LaunchedEffect(targetPalette) {
        if (!initialized) {
            initialized = true
            for (i in 0 until 6) blended.currentColors[i] = targetPalette.colors[i]
            blended.currentDark = targetPalette.backdropDark
            blended.currentBloom = targetPalette.bloomColor
            for (i in 0 until 4) blended.currentPastel[i] = targetPalette.pastelColors[i]
            for (i in 0 until 12) blended.currentOkLab[i] = targetPalette.okLabFour[i]
            blendVersion.intValue++
            return@LaunchedEffect
        }
        val fromColors = blended.currentColors.copyOf()
        val fromDark = blended.currentDark
        val fromBloom = blended.currentBloom
        val fromOkLab = blended.currentOkLab.copyOf()
        val fromPastel = blended.currentPastel.copyOf()
        val anim = Animatable(0f)
        anim.animateTo(1f, tween(durationMillis = 820, easing = FastOutSlowInEasing)) {
            val p = value
            for (i in 0 until 6) {
                blended.currentColors[i] = lerpOkLab(fromColors[i], targetPalette.colors[i], p)
            }
            blended.currentDark = lerpOkLab(fromDark, targetPalette.backdropDark, p)
            blended.currentBloom = lerpOkLab(fromBloom, targetPalette.bloomColor, p)
            for (i in 0 until 4) {
                blended.currentPastel[i] = lerpOkLab(fromPastel[i], targetPalette.pastelColors[i], p)
            }
            for (i in 0 until 12) {
                blended.currentOkLab[i] = fromOkLab[i] + (targetPalette.okLabFour[i] - fromOkLab[i]) * p
            }
            blendVersion.intValue++
        }
    }

    val (uRandom, uFlowParams) = remember(seedKey) { deriveIsolationFlowSeed(seedKey) }

    val useAgsl = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && isRuntimeShaderSupported()
    return if (useAgsl) {
        rememberAgslPaperShaderModifier(
            style = style,
            blended = blended,
            uRandom = uRandom,
            uFlowParams = uFlowParams,
            clockSecProvider = clockSecProvider,
            blendVersionProvider = { blendVersion.intValue },
        )
    } else {
        Modifier.drawBehind {
            @Suppress("UNUSED_VARIABLE")
            val version = blendVersion.intValue
            val t = clockSecProvider()
            drawCanvasPaletteFallback(style, blended, t)
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun rememberAgslPaperShaderModifier(
    style: FullscreenShaderStyle,
    blended: BlendedAmllPaletteHolder,
    uRandom: FloatArray,
    uFlowParams: FloatArray,
    clockSecProvider: () -> Float,
    blendVersionProvider: () -> Int,
): Modifier {
    val shaderSource = when (style) {
        FullscreenShaderStyle.MESH_GRADIENT -> PAPER_MESH_GRADIENT_AGSL
        FullscreenShaderStyle.AMLL_ISOLATION -> AMLL_ISOLATION_OKLAB_AGSL
        FullscreenShaderStyle.ECHO_RINGS -> PAPER_ECHO_RINGS_AGSL
        FullscreenShaderStyle.SOFT_PASTEL -> PAPER_SOFT_PASTEL_AGSL
        FullscreenShaderStyle.GOD_RAYS -> PAPER_GOD_RAYS_AGSL
        FullscreenShaderStyle.GRAIN_GRADIENT -> PAPER_GRAIN_GRADIENT_AGSL
        FullscreenShaderStyle.SMOKE_RING -> PAPER_SMOKE_RING_AGSL
    }
    val shader = remember(shaderSource) {
        runCatching { RuntimeShader(shaderSource) }.getOrNull()
    }
    // 关键修复：绕过 Compose ShaderBrush.applyTo 的 `if (p.shader != shader)` 引用判等缓存，
    // 每帧通过原生 AndroidPaint.shader = shader 强制刷新 Skia RuntimeShader uniform 快照，
    // 彻底解决 Android 13–16 HWUI 切歌后着色器颜色停留在首帧不更新的 bug。
    val nativePaint = remember { AndroidPaint() }
    if (shader == null) {
        return Modifier.drawBehind {
            @Suppress("UNUSED_VARIABLE")
            val version = blendVersionProvider()
            val t = clockSecProvider()
            drawCanvasPaletteFallback(style, blended, t)
        }
    }

    return Modifier.drawBehind {
        @Suppress("UNUSED_VARIABLE")
        val version = blendVersionProvider()
        val t = clockSecProvider()
        val c = blended.currentColors
        val dark = blended.currentDark
        val bloom = blended.currentBloom

        shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        shader.setFloatUniform("uTime", t)

        when (style) {
            FullscreenShaderStyle.MESH_GRADIENT -> {
                shader.setFloatUniform("uColor0", c[0].red, c[0].green, c[0].blue)
                shader.setFloatUniform("uColor1", c[1].red, c[1].green, c[1].blue)
                shader.setFloatUniform("uColor2", c[2].red, c[2].green, c[2].blue)
                shader.setFloatUniform("uColor3", c[3].red, c[3].green, c[3].blue)
                shader.setFloatUniform("uColor4", c[4].red, c[4].green, c[4].blue)
                shader.setFloatUniform("uColor5", c[5].red, c[5].green, c[5].blue)
                shader.setFloatUniform("uDistortion", 0.82f)
                shader.setFloatUniform("uSwirl", 0.36f)
                shader.setFloatUniform("uGrainOverlay", 0.08f)
            }

            FullscreenShaderStyle.AMLL_ISOLATION -> {
                val ok = blended.currentOkLab
                shader.setFloatUniform("uOk0", ok[0], ok[1], ok[2])
                shader.setFloatUniform("uOk1", ok[3], ok[4], ok[5])
                shader.setFloatUniform("uOk2", ok[6], ok[7], ok[8])
                shader.setFloatUniform("uOk3", ok[9], ok[10], ok[11])
                shader.setFloatUniform("uRandom", uRandom[0], uRandom[1], uRandom[2])
                shader.setFloatUniform("uFlowParams", uFlowParams[0], uFlowParams[1], uFlowParams[2], uFlowParams[3])
            }

            FullscreenShaderStyle.ECHO_RINGS -> {
                shader.setFloatUniform("uColorBack", dark.red, dark.green, dark.blue)
                shader.setFloatUniform("uColor0", c[0].red, c[0].green, c[0].blue)
                shader.setFloatUniform("uColor1", c[1].red, c[1].green, c[1].blue)
                shader.setFloatUniform("uColorBloom", bloom.red, bloom.green, bloom.blue)
            }

            FullscreenShaderStyle.SOFT_PASTEL -> {
                val ps = blended.currentPastel
                shader.setFloatUniform("uPastel0", ps[0].red, ps[0].green, ps[0].blue)
                shader.setFloatUniform("uPastel1", ps[1].red, ps[1].green, ps[1].blue)
                shader.setFloatUniform("uPastel2", ps[2].red, ps[2].green, ps[2].blue)
                shader.setFloatUniform("uPastel3", ps[3].red, ps[3].green, ps[3].blue)
            }

            FullscreenShaderStyle.GOD_RAYS -> {
                shader.setFloatUniform("uColorBack", dark.red, dark.green, dark.blue)
                shader.setFloatUniform("uColorBloom", bloom.red, bloom.green, bloom.blue)
                shader.setFloatUniform("uColor0", c[0].red, c[0].green, c[0].blue)
                shader.setFloatUniform("uColor1", c[1].red, c[1].green, c[1].blue)
                shader.setFloatUniform("uColor2", c[2].red, c[2].green, c[2].blue)
                shader.setFloatUniform("uColor3", c[3].red, c[3].green, c[3].blue)
                shader.setFloatUniform("uColor4", c[4].red, c[4].green, c[4].blue)
            }

            FullscreenShaderStyle.GRAIN_GRADIENT -> {
                shader.setFloatUniform("uColorBack", dark.red, dark.green, dark.blue)
                shader.setFloatUniform("uColor0", c[0].red, c[0].green, c[0].blue)
                shader.setFloatUniform("uColor1", c[1].red, c[1].green, c[1].blue)
                shader.setFloatUniform("uColor2", c[2].red, c[2].green, c[2].blue)
                shader.setFloatUniform("uColor3", c[3].red, c[3].green, c[3].blue)
                shader.setFloatUniform("uColor4", c[4].red, c[4].green, c[4].blue)
            }

            FullscreenShaderStyle.SMOKE_RING -> {
                shader.setFloatUniform("uColorBack", dark.red, dark.green, dark.blue)
                shader.setFloatUniform("uColor0", bloom.red, bloom.green, bloom.blue)
                shader.setFloatUniform("uColor1", c[1].red, c[1].green, c[1].blue)
                shader.setFloatUniform("uColor2", c[2].red, c[2].green, c[2].blue)
                shader.setFloatUniform("uColor3", c[3].red, c[3].green, c[3].blue)
                shader.setFloatUniform("uColor4", c[0].red, c[0].green, c[0].blue)
            }
        }

        nativePaint.shader = shader
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, nativePaint)
        }
    }
}

/**
 * 全端复用的 AMLL CIE LAB K-Means++ 真实封面取色状态钩子：
 * - 切歌瞬间立即清空旧曲位图色板，第 0 帧即回退新曲的 [AlbumPalette]，绝不滞留上一首的颜色；
 * - 位图拉取 `LaunchedEffect(coverUrl, isVisible)` 与 `albumPalette` 解耦，绝不会被 `albumPalette` 异步回传中途取消；
 * - 命中 32 首内存 LRU 缓存时 0ms 直出；并按设置页 `colorIntensity` 在 OkLab 空间调节浓郁度。
 */
@Composable
internal fun rememberAmllCoverPalette(
    coverUrl: String,
    albumPalette: AlbumPalette?,
    isVisible: Boolean,
    colorIntensity: Float = 1f,
): AmllCoverPalette {
    val context = LocalContext.current
    var extractedForUrl by remember { mutableStateOf<Pair<String, AmllCoverPalette>?>(null) }

    LaunchedEffect(coverUrl, isVisible) {
        if (!isVisible) return@LaunchedEffect
        if (coverUrl.isBlank()) {
            extractedForUrl = null
            return@LaunchedEffect
        }
        AmllPaletteMemoryCache.get(coverUrl)?.let { cached ->
            extractedForUrl = coverUrl to cached
            return@LaunchedEffect
        }
        val extracted = withContext(Dispatchers.Default) {
            runCatching {
                val req = ImageRequest.Builder(context)
                    .data(coverUrl)
                    .size(128)
                    .allowHardware(false)
                    .build()
                val res = context.imageLoader.execute(req)
                val bmp = ((res as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
                    ?: return@runCatching null
                extractAmllPaletteFromBitmap(bmp)
            }.getOrNull()
        }
        if (extracted != null) {
            AmllPaletteMemoryCache.put(coverUrl, extracted)
            extractedForUrl = coverUrl to extracted
        }
    }

    val activeBase = remember(coverUrl, albumPalette, extractedForUrl) {
        when {
            coverUrl.isBlank() -> deriveFallbackAmllPalette(albumPalette)
            extractedForUrl?.first == coverUrl -> extractedForUrl!!.second
            else -> AmllPaletteMemoryCache.get(coverUrl) ?: deriveFallbackAmllPalette(albumPalette)
        }
    }
    return remember(activeBase, colorIntensity) {
        applyPaletteColorIntensity(activeBase, colorIntensity)
    }
}

/**
 * 供常规竖屏 / 横屏 / 平板播放页直接复用的 Paper Design / AMLL GPU 流光背景层：
 * 完整支持「流动速度」(`flowSpeed`)、「色彩浓度」(`colorIntensity`)、常规歌词柔暗护眼(`behindLyrics`)、
 * 暂停缓呼吸(`0.12x`) 与隐藏休眠(`!isVisible`)。
 */
@Composable
fun PaperAmllShaderBackground(
    style: FullscreenShaderStyle,
    coverUrl: String,
    albumPalette: AlbumPalette?,
    songKey: String,
    flowSpeed: Float = 1f,
    colorIntensity: Float = 1f,
    isPlaying: Boolean = true,
    isVisible: Boolean = true,
    behindLyrics: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val amllPalette = rememberAmllCoverPalette(
        coverUrl = coverUrl,
        albumPalette = albumPalette,
        isVisible = isVisible,
        colorIntensity = colorIntensity,
    )
    val shaderClockSecState = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isVisible, isPlaying, flowSpeed) {
        if (!isVisible || flowSpeed <= 0.001f) return@LaunchedEffect
        var prevNanos = 0L
        while (isActive) {
            withFrameNanos { frameNanos ->
                if (prevNanos != 0L) {
                    val dt = ((frameNanos - prevNanos) / 1_000_000_000.0).toFloat().coerceIn(0f, 0.05f)
                    val playMul = if (isPlaying) 1.0f else 0.12f
                    shaderClockSecState.floatValue += dt * flowSpeed.coerceIn(0f, 2f) * playMul
                }
                prevNanos = frameNanos
            }
        }
    }
    val behindLyricsDimState = animateFloatAsState(
        targetValue = if (behindLyrics) 0.16f else 0f,
        animationSpec = tween(320),
        label = "PaperAmllBehindLyricsDim",
    )
    val shaderModifier = rememberPaperShaderBackdropModifier(
        style = style,
        targetPalette = amllPalette,
        seedKey = songKey.ifBlank { coverUrl },
        clockSecProvider = { shaderClockSecState.floatValue },
    )
    Box(
        modifier = modifier
            .fillMaxSize()
            .then(shaderModifier)
            .drawBehind {
                // 常规播放页始终白字，柔光浅彩若遇亮封面也施加轻纱护航白字可读性
                val baseVeil = when {
                    style == FullscreenShaderStyle.SOFT_PASTEL && amllPalette.isLightCover -> 0.42f
                    amllPalette.isLightCover -> 0.24f
                    else -> 0.12f
                }
                val totalVeil = (baseVeil + behindLyricsDimState.value).coerceIn(0f, 0.54f)
                drawRect(Color.Black.copy(alpha = totalVeil))
                val vr = size.maxDimension * 0.80f
                drawRect(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0f to Color.Transparent,
                            0.55f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.32f),
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.5f),
                        radius = vr,
                    ),
                )
            },
    )
}

/** API < 33 优雅回退：直接用相同的 AMLL K-Means 封面主色渲染对应风格的动态渐变与波纹。 */
private fun DrawScope.drawCanvasPaletteFallback(
    style: FullscreenShaderStyle,
    blended: BlendedAmllPaletteHolder,
    t: Float,
) {
    val w = size.width
    val h = size.height
    val r = max(w, h) * 0.68f
    if (style == FullscreenShaderStyle.SOFT_PASTEL) {
        drawRect(blended.currentPastel[0])
        for (i in 0 until 4) {
            val fi = i.toFloat()
            val cx = w * (0.2f + 0.6f * (i % 2) + 0.12f * sin(t * 0.2f + fi))
            val cy = h * (0.22f + 0.56f * (i / 2) + 0.12f * cos(t * 0.18f + fi))
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(blended.currentPastel[i].copy(alpha = 0.85f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = r,
                ),
                radius = r,
                center = Offset(cx, cy),
            )
        }
        return
    }
    drawRect(blended.currentDark)
    for (i in 0 until 4) {
        val fi = i.toFloat()
        val cx = w * (0.5f + 0.36f * sin(t * (0.28f + fi * 0.07f) + fi * 1.6f))
        val cy = h * (0.5f + 0.34f * cos(t * (0.24f + fi * 0.09f) + fi * 2.1f))
        drawCircle(
            brush = Brush.radialGradient(
                listOf(blended.currentColors[i].copy(alpha = 0.68f), Color.Transparent),
                center = Offset(cx, cy),
                radius = r,
            ),
            radius = r,
            center = Offset(cx, cy),
        )
    }
}
