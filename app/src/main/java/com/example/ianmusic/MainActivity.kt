package com.example.ianmusic

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
import com.example.ianmusic.data.AppPreferences
import com.example.ianmusic.data.local.IanMusicDatabase
import com.example.ianmusic.network.RetrofitClient
import com.example.ianmusic.theme.IanMusicTheme
import com.example.ianmusic.ui.main.MainScreen
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.foundation.isSystemInDarkTheme
import kotlinx.coroutines.launch

import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
@kotlin.OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
class MainActivity : ComponentActivity() {
  @Inject lateinit var appPreferences: AppPreferences
  @Inject lateinit var retrofitClient: RetrofitClient

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    // 请求最高刷新率 (e.g. 120Hz)
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
        val display = this@MainActivity.display
        val maxRefreshRateMode = display?.supportedModes?.maxByOrNull { it.refreshRate }
        maxRefreshRateMode?.let {
            window.attributes = window.attributes.apply {
                preferredDisplayModeId = it.modeId
            }
        }
    }

    enableEdgeToEdge()



    setContent {
      val themeMode by appPreferences.themeModeFlow.collectAsState(initial = "system")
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
}
