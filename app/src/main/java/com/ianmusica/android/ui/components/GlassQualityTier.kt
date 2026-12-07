package com.ianmusica.android.ui.components

import android.app.ActivityManager
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * 玻璃质量分级(对应 REFERENCE.md 章节 6.1 三档质量分级)。
 *
 * - Full: API 31+ 且非 isLowRamDevice 且 可用内存 ≥ 3GB → vibrancy + blur 24dp + lens 折射
 * - Medium: API 31+ 但 isLowRamDevice 或 内存 2-3GB → vibrancy + blur 16dp,无 lens
 * - Fallback: API < 31 或 内存 < 2GB → 零模糊,半透明背景色 + 1dp 边框
 */
enum class GlassQualityTier {
    Full,
    Medium,
    Fallback
}

/** 2GB 阈值(字节)。 */
private const val TWO_GB_BYTES = 2147483648L

/** 3GB 阈值(字节)。 */
private const val THREE_GB_BYTES = 3221225472L

/**
 * 设备能力不会在运行时变化,用 remember {} 缓存计算结果,无需监听。
 *
 * 决策逻辑(REFERENCE.md 章节 6.1 + 6.3):
 * 1. SDK_INT < 31 → Fallback
 * 2. isLowRamDevice == true → Fallback(硬约束:低端设备不分配离屏缓冲)
 * 3. availMem < 2GB → Fallback
 * 4. isLowRamDevice == false 且 2GB ≤ availMem < 3GB → Medium
 * 5. isLowRamDevice == false 且 availMem ≥ 3GB → Full
 */
/**
 * 纯函数分级逻辑（可单测）：低端设备强制 Fallback，否则按 SDK_INT 分级。
 *
 * 落实 REFERENCE.md 章节 6.1 硬约束——低端设备（isLowRamDevice=true）不分配
 * 离屏缓冲，直接降级 Fallback，避免 OOM/卡死。
 *
 * 注意：availMem 内存阈值（章节 6.1 的 2GB/3GB 划分）暂未启用，当前仅
 * 落实 isLowRamDevice 硬约束；后续如需启用，在此扩展入参与分支。
 */
internal fun resolveGlassQualityTier(
    sdkInt: Int,
    isLowRamDevice: Boolean
): GlassQualityTier {
    if (isLowRamDevice) {
        return GlassQualityTier.Fallback
    }
    return when {
        sdkInt >= Build.VERSION_CODES.TIRAMISU -> GlassQualityTier.Full
        sdkInt >= Build.VERSION_CODES.S -> GlassQualityTier.Medium
        else -> GlassQualityTier.Fallback
    }
}

@Composable
fun rememberGlassQualityTier(): GlassQualityTier {
    val context = LocalContext.current
    return remember {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        resolveGlassQualityTier(Build.VERSION.SDK_INT, am.isLowRamDevice)
    }
}

/**
 * 无障碍覆盖参数(对应 REFERENCE.md 章节 7.1 / 7.2 / 7.3)。
 *
 * @param reduceTransparency 降低透明度:blur→0,alpha→实色(0.92 Regular / 0.85 Clear),改用 surface 实色背景
 * @param increasedContrast  增强对比度:边框 width×2,玻璃层 alpha+0.3
 * @param reduceMotion       减少动效:禁用弹簧,改 200ms 线性动画,禁用按压形变
 */
data class AccessibilityOverrides(
    val reduceTransparency: Boolean,
    val increasedContrast: Boolean,
    val reduceMotion: Boolean
)

/**
 * 读取并监听安卓系统无障碍相关开关。
 *
 * Android 无原生 Reduce Transparency 开关,用 TRANSITION_ANIMATION_SCALE == 0 近似检测。
 * - reduceTransparency: Settings.Global.TRANSITION_ANIMATION_SCALE == 0f(Float)
 * - increasedContrast:  "high_text_contrast_enabled" == "1"(String,Settings.Secure 该常量为 @hide,用字面量)
 * - reduceMotion:       Settings.Global.ANIMATOR_DURATION_SCALE == 0f(Float)
 *
 * ContentObserver 注册到对应 Uri,开关变化时触发重组;DisposableEffect onDispose 注销避免泄漏。
 */
@Composable
fun rememberAccessibilityOverrides(): AccessibilityOverrides {
    val context = LocalContext.current
    val resolver = context.contentResolver

    var reduceTransparency by remember {
        mutableStateOf(
            Settings.Global.getFloat(resolver, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f) == 0f
        )
    }
    var increasedContrast by remember {
        mutableStateOf(
            Settings.Secure.getString(resolver, "high_text_contrast_enabled") == "1"
        )
    }
    var reduceMotion by remember {
        mutableStateOf(
            Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        )
    }

    DisposableEffect(Unit) {
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                when (uri) {
                    Settings.Global.getUriFor(Settings.Global.TRANSITION_ANIMATION_SCALE) ->
                        reduceTransparency = Settings.Global.getFloat(
                            resolver, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f
                        ) == 0f

                    Settings.Secure.getUriFor("high_text_contrast_enabled") ->
                        increasedContrast = Settings.Secure.getString(
                            resolver, "high_text_contrast_enabled"
                        ) == "1"

                    Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE) ->
                        reduceMotion = Settings.Global.getFloat(
                            resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f
                        ) == 0f
                }
            }
        }
        resolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.TRANSITION_ANIMATION_SCALE),
            false,
            observer
        )
        resolver.registerContentObserver(
            Settings.Secure.getUriFor("high_text_contrast_enabled"),
            false,
            observer
        )
        resolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            false,
            observer
        )
        onDispose {
            resolver.unregisterContentObserver(observer)
        }
    }

    return AccessibilityOverrides(reduceTransparency, increasedContrast, reduceMotion)
}

/**
 * 玻璃渲染总配置:质量分级 + 无障碍覆盖。
 * 玻璃组件应以此为单一来源,决定 blur 半径、alpha、是否启用 lens、动画时长等。
 */
data class GlassRenderConfig(
    val tier: GlassQualityTier,
    val reduceTransparency: Boolean,
    val increasedContrast: Boolean,
    val reduceMotion: Boolean,
    val isDarkTheme: Boolean = false
)

@Composable
fun rememberGlassRenderConfig(): GlassRenderConfig {
    val tier = rememberGlassQualityTier()
    val accessibility = rememberAccessibilityOverrides()
    // 同 isLightThemeNow 的理由：要按 App **实际生效**的主题取玻璃参数，
    // 不能用系统深色开关（App 内有独立的主题三态设置）。
    val isDarkTheme = !com.ianmusica.android.theme.isLightThemeNow()
    return GlassRenderConfig(
        tier = tier,
        reduceTransparency = accessibility.reduceTransparency,
        increasedContrast = accessibility.increasedContrast,
        reduceMotion = accessibility.reduceMotion,
        isDarkTheme = isDarkTheme
    )
}
