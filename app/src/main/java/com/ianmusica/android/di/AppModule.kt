package com.ianmusica.android.di

import android.content.Context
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDataStore(@ApplicationContext context: Context): DataStore<Preferences> {
        return context.dataStore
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
                IanMusicDatabase.MIGRATION_11_12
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
        return CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
