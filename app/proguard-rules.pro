# Retrofit
-dontwarn retrofit2.**
-keep class retrofit2.** { *; }
-keepattributes Signature
-keepattributes Exceptions

# Gson (R8 Full Mode 必须显式保留 TypeToken 及其匿名子类泛型签名)
-keepattributes Signature
-keepattributes *Annotation*
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken
-keep class com.ianmusica.android.network.** { *; }
# 应用内更新清单（AppUpdateRepository 用 Gson 反射反序列化，R8 混淆字段名会让
# 「检查更新」永远返回「清单解析失败」）。字段名必须原样保留。
-keep class com.ianmusica.android.update.UpdateManifest { *; }
-keepclassmembers class com.ianmusica.android.update.UpdateManifest {
    <fields>;
}
-keep class com.ianmusica.android.playback.PlaylistItem { *; }
-keep class com.ianmusica.android.playback.PlaybackUiState { *; }
-keep class com.ianmusica.android.playback.RepeatMode { *; }

# ── Gson 反射序列化的领域模型（关键：防 R8 剥泛型签名 / 混淆字段名） ──
-keepattributes Signature,InnerClasses,EnclosingMethod
-keep,allowoptimization class com.ianmusica.android.domain.** { *; }
-keep,allowoptimization class com.ianmusica.android.playback.PlaybackStateData { *; }
-keepclassmembers class com.ianmusica.android.domain.** {
    <fields>;
}
-keepclassmembers class com.ianmusica.android.playback.PlaybackStateData {
    <fields>;
}

# Room
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**

# Hilt (Dagger) — 核心规则由 Hilt AAR 自带 consumer proguard 提供，此处仅保留应用入口与 ViewModel
-keep @dagger.hilt.android.HiltAndroidApp class * { *; }
-keep @dagger.hilt.android.AndroidEntryPoint class * { *; }
-keep @dagger.hilt.android.lifecycle.HiltViewModel class * { *; }
-keepclassmembers class * { @dagger.hilt.android.lifecycle.HiltViewModel <methods>; }
-keep,allowobfuscation,allowshrinking class * extends dagger.hilt.android.internal.lifecycle.HiltViewModelFactory$ViewModelFactoriesEntryPoint { *; }

# Kotlin Serialization
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-keepclassmembers @kotlinx.serialization.Serializable class ** {
    *** Companion;
}
-keepclasseswithmembers class ** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}

# Generic annotations
# 注意：严禁添加 `-keep class androidx.compose.** { *; }` / `media3.**` / `coil.**`，
# 它们已自带精确的 consumer proguard 规则，暴力全量 keep 会把 5000+ 未用 Material 图标锁进 DEX 暴涨 30MB+！
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# ── 例外（不是全量 keep）：ColorOS 锁屏歌词需要反射拿到平台 MediaSession ──
# media3-session 1.6.0 的 AAR 内不带 consumer proguard 规则，R8 full mode 会重命名这些方法，
# 反射按方法名取会抛 NoSuchMethodException。只保留反射链上的这几个方法，体积影响可忽略。
# 反射调用点见 playback/vendor/PlatformSessionBridge.kt。
-keepclassmembers class androidx.media3.session.MediaSession {
    androidx.media3.session.legacy.MediaSessionCompat getSessionCompat();
    androidx.media3.session.MediaSessionImpl getImpl();
}
-keepclassmembers class * implements androidx.media3.session.MediaSessionImpl {
    androidx.media3.session.legacy.MediaSessionCompat getSessionCompat();
}
-keepclassmembers class androidx.media3.session.legacy.MediaSessionCompat {
    public java.lang.Object getMediaSession();
}

# WebView @JavascriptInterface（防止 R8 混淆安全滑块回调桥接方法）
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
