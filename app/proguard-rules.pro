# Retrofit
-dontwarn retrofit2.**
-keep class retrofit2.** { *; }
-keepattributes Signature
-keepattributes Exceptions

# Gson
-keepattributes Signature
-keepattributes *Annotation*
-keep class com.ianmusica.android.network.** { *; }
-keep class com.ianmusica.android.playback.PlaylistItem { *; }
-keep class com.ianmusica.android.playback.PlaybackUiState { *; }
-keep class com.ianmusica.android.playback.RepeatMode { *; }

# Media3
-keep class androidx.media3.** { *; }

# Room
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**
