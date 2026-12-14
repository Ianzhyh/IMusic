package com.ianmusica.android.di

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import com.ianmusica.android.data.local.IanMusicDatabase
import com.ianmusica.android.data.local.MusicDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Named
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")
private val Context.playbackStateDataStore: DataStore<Preferences> by preferencesDataStore(name = "playback_state")

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDataStore(@ApplicationContext context: Context): DataStore<Preferences> {
        return context.dataStore
    }

    /** 独立播放状态 DataStore，与 `settings` 完全隔离，杜绝定时保存进度触发 Keystore 解密与全局设置重解析。 */
    @Provides
    @Singleton
    @Named("playback_state")
    fun providePlaybackStateDataStore(@ApplicationContext context: Context): DataStore<Preferences> {
        return context.playbackStateDataStore
    }

    @Provides
    @Singleton
    fun provideIanMusicDatabase(@ApplicationContext context: Context): IanMusicDatabase {
        return Room.databaseBuilder(
            context,
            IanMusicDatabase::class.java,
            "ianmusic_database"
        )
        .addMigrations(
                IanMusicDatabase.MIGRATION_4_5,
                IanMusicDatabase.MIGRATION_5_6,
                IanMusicDatabase.MIGRATION_6_7,
                IanMusicDatabase.MIGRATION_7_8,
                IanMusicDatabase.MIGRATION_8_9,
                IanMusicDatabase.MIGRATION_9_10,
                IanMusicDatabase.MIGRATION_10_11,
                IanMusicDatabase.MIGRATION_11_12,
                IanMusicDatabase.MIGRATION_12_13
            )
        .build()
    }

    @Provides
    @Singleton
    fun provideMusicDao(database: IanMusicDatabase): MusicDao {
        return database.musicDao()
    }

    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(): CoroutineScope {
        val handler = CoroutineExceptionHandler { _, throwable ->
            Log.e("ApplicationScope", "未捕获的后台协程异常", throwable)
        }
        return CoroutineScope(SupervisorJob() + Dispatchers.IO + handler)
    }
}
