import com.android.build.api.dsl.ApplicationExtension
import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  // AGP 9 compiles Kotlin itself; only Kotlin *compiler plugins* are applied here.
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.ksp)
  alias(libs.plugins.hilt.android)
  id("org.jetbrains.kotlin.plugin.parcelize")
}

// ── 敏感配置一律从环境变量 / local.properties 读取，仓库不留明文 ──
// local.properties 已 gitignore，本地开发在它里面配（或用同名环境变量）：
//   IMUSIC_STORE_PASSWORD / IMUSIC_KEY_PASSWORD / IMUSIC_KEY_ALIAS / IMUSIC_QQ_DES_KEY
// 环境变量优先于 local.properties。
fun secret(name: String, default: String = ""): String {
    System.getenv(name)?.takeIf { it.isNotBlank() }?.let { return it }
    val localProps = rootProject.file("local.properties")
    if (localProps.isFile) {
        val props = Properties()
        localProps.inputStream().use { props.load(it) }
        props.getProperty(name)?.takeIf { it.isNotBlank() }?.let { return it }
    }
    return default
}

android {
    namespace = "com.ianmusica.android"
    // Glasmio's AARs declare minCompileSdk=37 / minor 1 — 37.1 is required, not optional.
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }
    signingConfigs {
        create("release") {
            // 未配置签名时 storeFile 指向不存在的文件，assembleRelease 会失败并给出明确提示
            storeFile = file(secret("IMUSIC_STORE_FILE", "release.jks"))
            storePassword = secret("IMUSIC_STORE_PASSWORD")
            keyAlias = secret("IMUSIC_KEY_ALIAS", "key0")
            keyPassword = secret("IMUSIC_KEY_PASSWORD")
        }
    }
    defaultConfig {
        applicationId = "com.ianmusica.android"
        // Raised from 24: Glasmio ships minSdkVersion 31 (Android 12).
        minSdk = 31
        // Android 16 Live Updates（按进度提升的 ongoing 通知）要求 targetSdk >= 36。
        // 注意：36 起强制 edge-to-edge 且无法退出，UI 需回归手势条 inset 与底栏布局。
        targetSdk = 36
        versionCode = 8
        versionName = "1.0.7"
    }

    androidResources {
        noCompress += "flac"
    }

    // QQ 音乐 QRC 歌词解密密钥：未配置时留空，相关功能会降级而不是崩溃
    val qqDesKey = secret("IMUSIC_QQ_DES_KEY").replace("\\", "\\\\").replace("\"", "\\\"")

    buildTypes {
        create("dev") {
            applicationIdSuffix = ".dev"
            buildConfigField("String", "QQ_DES_KEY", "\"$qqDesKey\"")
        }
        debug {
            buildConfigField("String", "QQ_DES_KEY", "\"$qqDesKey\"")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            buildConfigField("String", "QQ_DES_KEY", "\"$qqDesKey\"")
        }
    }
    compileOptions {
        // Glasmio is published as Java 21 bytecode (class file major 65).
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    buildFeatures {
      compose = true
      aidl = false
      buildConfig = true
      shaders = false
    }

    packaging {
      // 直发 Release APK 优先压缩安装体积（同 MeiloX 标准）：压缩 DEX 与 JNI，节省 ~20MB+
      jniLibs.useLegacyPackaging = true
      dex.useLegacyPackaging = true
      resources {
        excludes += "/META-INF/{AL2.0,LGPL2.1}"
        excludes += "/META-INF/versions/**"
        excludes += "DebugProbesKt.bin"
      }
    }

    testOptions {
        unitTests {
            isReturnDefaultValues = true
        }
    }
}

kotlin {
    jvmToolchain(21)
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  // Core Android dependencies
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)

  // Arch Components
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // Compose
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material.icons.extended)
  // Window size class for adaptive layouts (managed by Compose BOM)
  implementation("androidx.compose.material3:material3-window-size-class")
  // Tooling
  debugImplementation(libs.androidx.compose.ui.tooling)
  // Instrumented tests
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  // Local tests: jUnit, coroutines, Android runner
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation("io.mockk:mockk:1.13.12")
  // 提供 org.json.JSONObject 的真实实现，替代 android.jar 的 stub
  // StreamProtocol 等使用 JSONObject 构建请求体的代码在单元测试中需要真实实现
  testImplementation("org.json:json:20240303")

  // Instrumented tests: jUnit rules and runners
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)

  // Navigation (custom Screen-based routing, no navigation3 dependency)

  // Media3 (ExoPlayer)
  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.androidx.media3.exoplayer.hls)
  implementation(libs.androidx.media3.datasource.okhttp)
  implementation(libs.androidx.media3.session)
  implementation(libs.androidx.media3.ui)

  // 小米 HyperOS 焦点通知 / 超级岛（类型安全构建库，非小米设备上自动降级）
  implementation(libs.xzakota.focus.api)

  // Networking (Retrofit + OkHttp)
  implementation(libs.retrofit)
  implementation(libs.retrofit.converter.gson)
  implementation(libs.okhttp.logging)

  // Image Loading & UI Utilities
  implementation(libs.coil.compose)
  implementation(libs.coil.gif)
  implementation(libs.androidx.palette.ktx)
  // HCT 色彩空间（用于主题色对比度修正与背景色生成）
  implementation(libs.material.color.utilities)

  // Local Storage
  implementation(libs.androidx.datastore.preferences)

  // Room Database
  implementation(libs.androidx.room.runtime)
  implementation(libs.androidx.room.ktx)
  ksp(libs.androidx.room.compiler)

  // Hilt Dependency Injection
  implementation(libs.hilt.android)
  ksp(libs.hilt.compiler)
  implementation(libs.androidx.hilt.navigation.compose)

  // Glance AppWidget
  implementation(libs.androidx.glance.appwidget)
  implementation(libs.androidx.glance.material3)

  // Google Cast & MediaRouter
  implementation(libs.androidx.media3.cast)
  implementation(libs.androidx.mediarouter)
  implementation(libs.play.services.cast.framework)

  // ── Glasmio: Liquid Glass / iOS 27 rendering + components ──
  // 取代原先 vendored 的 com.kyant.backdrop 源码（已删除）。
  // scaffold / preference 会传递 glass / ui / core / icons。
  implementation(libs.glasmio.scaffold)
  implementation(libs.glasmio.preference)
  implementation(libs.glasmio.icons)
}
