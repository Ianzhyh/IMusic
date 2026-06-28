# Retrofit
-dontwarn retrofit2.**
-keep class retrofit2.** { *; }
-keepattributes Signature
-keepattributes Exceptions

# Gson
-keepattributes Signature
-keepattributes *Annotation*
-keep class com.example.ianmusic.network.** { *; }
-keep class com.example.ianmusic.playback.PlaylistItem { *; }
-keep class com.example.ianmusic.playback.PlaybackUiState { *; }
-keep class com.example.ianmusic.playback.RepeatMode { *; }

# Media3
-keep class androidx.media3.** { *; }

# Room
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**
