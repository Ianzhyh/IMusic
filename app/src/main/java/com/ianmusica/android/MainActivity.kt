@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.ianmusica.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.theme.IanMusicTheme
import com.ianmusica.android.ui.main.MainScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.foundation.isSystemInDarkTheme

import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
  @Inject lateinit var appPreferences: AppPreferences

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    requestHighRefreshRate()

    enableEdgeToEdge()

    setContent {
      val themeMode by appPreferences.themeModeFlow.collectAsStateWithLifecycle(initialValue = "system")
      val darkTheme = when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
      }

      IanMusicTheme(darkTheme = darkTheme) {
        MainScreen()
      }
    }
  }

  // 性能:onCreate 时机太早 window 尚未 attach,preferredDisplayModeId 不生效。
  // onResume 重新请求,确保 120Hz 被应用。
  override fun onResume() {
    super.onResume()
    requestHighRefreshRate()
  }

  private fun requestHighRefreshRate() {
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
      val display = this.display ?: return
      // 优先选 >=120Hz 中刷新率最低的模式(省电),否则选最高刷新率模式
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
