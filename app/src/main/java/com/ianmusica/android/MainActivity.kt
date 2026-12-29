@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.ianmusica.android

import android.app.ActivityManager
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.view.WindowInsetsController
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.domain.SheetGlassQuality
import com.ianmusica.android.theme.IanMusicTheme
import com.ianmusica.android.theme.ThemeColorController
import com.ianmusica.android.ui.main.MainScreen
import com.ianmusica.android.utils.ShareLinkClipboardGuard
import com.ianmusica.android.utils.ShareLinkParser
import dagger.hilt.android.AndroidEntryPoint
import io.github.neoruaa.glasmio.glass.render.configureGlassDynamicRange
import io.github.neoruaa.glasmio.ui.LocalGlasmioRealtimeSheetGlass
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject

/** 允许全屏播放页或彩色深色页临时覆盖状态栏深浅图标。 */
val LocalStatusBarDarkSetter = staticCompositionLocalOf<(Boolean?) -> Unit> { {} }

/** 允许全屏横屏沉浸舞台临时隐藏顶部状态栏与底部小白条（边缘轻滑可随时呼出，切回竖屏自动恢复）。 */
val LocalImmersiveSystemBarsSetter = staticCompositionLocalOf<(Boolean) -> Unit> { {} }

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
  @Inject lateinit var appPreferences: AppPreferences
  @Inject lateinit var themeColorController: ThemeColorController
  @Inject lateinit var floatingLyricsManager: com.ianmusica.android.playback.floating.FloatingLyricsManager

  private val pendingShareTextFlow = MutableStateFlow<String?>(null)
  private val pendingClipboardShareFlow = MutableStateFlow<String?>(null)
  private var lastPromptedClipText: String? = null
  private var immersiveSystemBarsActive: Boolean = false

  private fun applyImmersiveSystemBars(hidden: Boolean) {
    immersiveSystemBarsActive = hidden
    val controller = WindowInsetsControllerCompat(window, window.decorView)
    controller.systemBarsBehavior =
      WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    if (hidden) {
      controller.hide(WindowInsetsCompat.Type.systemBars())
    } else {
      controller.show(WindowInsetsCompat.Type.systemBars())
    }
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    extractShareText(intent)?.let { pendingShareTextFlow.value = it }
    requestHighRefreshRate()
    requestNotificationPermissionIfNeeded()

    // 配置 Glasmio 光学动态范围（标准 SDR 玻璃，防止高光过曝）
    runCatching { configureGlassDynamicRange(window, hdrEnabled = false) }

    val transparent = AndroidColor.TRANSPARENT
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.auto(transparent, transparent),
      navigationBarStyle = SystemBarStyle.auto(transparent, transparent),
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      window.attributes = window.attributes.apply {
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
      }
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      window.attributes = window.attributes.apply {
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
      }
    }

    setContent {
      val themeMode by appPreferences.themeModeFlow.collectAsStateWithLifecycle(initialValue = "system")
      val systemDark = isSystemInDarkTheme()
      val darkTheme = when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> systemDark
      }

      var statusBarDarkOverride by remember { mutableStateOf<Boolean?>(null) }
      val statusBarDark = statusBarDarkOverride ?: darkTheme
      val configuration = LocalConfiguration.current
      val insetsController = remember(window) {
        WindowInsetsControllerCompat(window, window.decorView)
      }

      DisposableEffect(window, configuration, darkTheme) {
        enableEdgeToEdge(
          statusBarStyle = SystemBarStyle.auto(transparent, transparent) { statusBarDark },
          navigationBarStyle = SystemBarStyle.auto(transparent, transparent) { darkTheme },
        )
        @Suppress("DEPRECATION")
        run {
          window.statusBarColor = transparent
          window.navigationBarColor = transparent
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.navigationBarDividerColor = transparent
          }
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
          }
        }
        if (immersiveSystemBarsActive) {
          applyImmersiveSystemBars(true)
        }
        onDispose {}
      }

      DisposableEffect(window, insetsController, configuration, darkTheme, statusBarDark) {
        insetsController.isAppearanceLightStatusBars = !statusBarDark
        insetsController.isAppearanceLightNavigationBars = !darkTheme
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          val lightMask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
          window.insetsController?.setSystemBarsAppearance(
            if (statusBarDark) 0 else lightMask,
            lightMask,
          )
        }
        onDispose {}
      }

      // 动态主色与全局玻璃材质：由封面调色板与设置实时驱动
      val themeColor by themeColorController.themeColorFlow.collectAsStateWithLifecycle()
      val glassEffectMode by appPreferences.glassEffectModeFlow.collectAsStateWithLifecycle(
        initialValue = com.ianmusica.android.domain.GlassEffectMode.DEFAULT,
      )
      val sheetGlassQuality by appPreferences.sheetGlassQualityFlow.collectAsStateWithLifecycle(
        initialValue = SheetGlassQuality.AUTO,
      )
      val isLowRamDevice = remember {
        (getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true
      }
      val realtimeSheetGlass = remember(sheetGlassQuality, isLowRamDevice) {
        sheetGlassQuality.resolveRealtime(Build.VERSION.SDK_INT, isLowRamDevice)
      }
      val pendingShareText by pendingShareTextFlow.collectAsStateWithLifecycle()
      val pendingClipboardShareText by pendingClipboardShareFlow.collectAsStateWithLifecycle()
      val glassAppearance = remember(glassEffectMode) { glassEffectMode.toGlassAppearance() }

      val setStatusBarDark = remember { { override: Boolean? -> statusBarDarkOverride = override } }
      val setImmersiveSystemBars = remember(window) {
        { hidden: Boolean -> applyImmersiveSystemBars(hidden) }
      }
      CompositionLocalProvider(
        LocalStatusBarDarkSetter provides setStatusBarDark,
        LocalImmersiveSystemBarsSetter provides setImmersiveSystemBars,
        LocalGlasmioRealtimeSheetGlass provides realtimeSheetGlass,
      ) {
        IanMusicTheme(
          darkTheme = darkTheme,
          themeColor = themeColor,
          glassAppearance = glassAppearance,
        ) {
          MainScreen(
            pendingShareText = pendingShareText,
            onShareTextConsumed = { pendingShareTextFlow.value = null },
            pendingClipboardShareText = pendingClipboardShareText,
            onClipboardShareConsumed = { pendingClipboardShareFlow.value = null },
          )
        }
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    extractShareText(intent)?.let { pendingShareTextFlow.value = it }
  }

  private fun extractShareText(intent: Intent?): String? {
    if (intent == null) return null
    return when (intent.action) {
      Intent.ACTION_VIEW -> intent.dataString?.takeIf { it.isNotBlank() }
      Intent.ACTION_SEND -> if (intent.type?.startsWith("text/") == true) {
        intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }
      } else null
      else -> null
    }
  }

  // 性能:onCreate 时机太早 window 尚未 attach,preferredDisplayModeId 不生效。
  // onResume 重新请求,确保 120Hz 被应用。
  override fun onWindowFocusChanged(hasFocus: Boolean) {
    super.onWindowFocusChanged(hasFocus)
    if (hasFocus) {
      if (immersiveSystemBarsActive) {
        applyImmersiveSystemBars(true)
      }
      checkClipboardForShareLink()
    }
  }

  private fun checkClipboardForShareLink() {
    if (!appPreferences.clipboardLinkAutoDetectStateFlow.value) return
    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    val desc = cm.primaryClipDescription ?: return
    if (!desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) &&
      !desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML)
    ) return
    val clipText = runCatching {
      cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim()
    }.getOrNull().orEmpty()
    if (clipText.isEmpty() || clipText.length > 2_000) return
    if (clipText == lastPromptedClipText) return
    if (ShareLinkClipboardGuard.isSelfShared(clipText)) {
      lastPromptedClipText = clipText
      return
    }
    if (ShareLinkParser.extractTarget(clipText) != null) {
      lastPromptedClipText = clipText
      pendingClipboardShareFlow.value = clipText
    }
  }

  override fun onResume() {
    super.onResume()
    requestHighRefreshRate()
    if (immersiveSystemBarsActive) {
      applyImmersiveSystemBars(true)
    }
    floatingLyricsManager.recheckPermissionAndSync()
  }

  /**
   * Android 13+ 播放通知需要 POST_NOTIFICATIONS 运行时授权，
   * 否则系统通知栏完全不显示媒体控制卡片（targetSdk 35 下必然触发）。
   */
  private fun requestNotificationPermissionIfNeeded() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val granted = androidx.core.content.ContextCompat.checkSelfPermission(
      this,
      android.Manifest.permission.POST_NOTIFICATIONS
    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    if (granted) return
    notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
  }

  private val notificationPermissionLauncher =
    registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) {
      // 结果不影响播放
    }

  private fun requestHighRefreshRate() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      val display = this.display ?: return
      val targetMode = display.supportedModes
        .filter { it.refreshRate >= 119f }
        .minByOrNull { it.refreshRate }
        ?: display.supportedModes.maxByOrNull { it.refreshRate }
        ?: return
      window.attributes = window.attributes.apply {
        preferredDisplayModeId = targetMode.modeId
      }
    }
  }
}
