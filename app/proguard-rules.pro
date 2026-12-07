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

# WebView @JavascriptInterface（防止 R8 混淆安全滑块回调桥接方法）
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
