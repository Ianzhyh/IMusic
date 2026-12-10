package com.ianmusica.android.di

import com.ianmusica.android.domain.AlbumArtistRepository
import com.ianmusica.android.domain.LyricEnhanceRepository
import com.ianmusica.android.domain.MvRepository
import com.ianmusica.android.domain.PlaylistRepository
import com.ianmusica.android.domain.QqLoginDataSource
import com.ianmusica.android.domain.SearchRepository
import com.ianmusica.android.domain.SheetMusicRepository
import com.ianmusica.android.domain.SongInsightRepository
import com.ianmusica.android.network.AlbumArtistProtocol
import com.ianmusica.android.network.LyricEnhanceProtocol
import com.ianmusica.android.network.MvProtocol
import com.ianmusica.android.network.PlaylistProtocol
import com.ianmusica.android.network.QqLoginDataSourceImpl
import com.ianmusica.android.network.SearchProtocol
import com.ianmusica.android.network.SheetMusicProtocol
import com.ianmusica.android.network.SongInsightProtocol
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds
    @Singleton
    abstract fun bindPlaylistRepository(impl: PlaylistProtocol): PlaylistRepository

    @Binds
    @Singleton
    abstract fun bindSearchRepository(impl: SearchProtocol): SearchRepository

    @Binds
    @Singleton
    abstract fun bindQqLoginDataSource(impl: QqLoginDataSourceImpl): QqLoginDataSource

    @Binds
    @Singleton
    abstract fun bindAlbumArtistRepository(impl: AlbumArtistProtocol): AlbumArtistRepository

    @Binds
    @Singleton
    abstract fun bindCommentRepository(impl: com.ianmusica.android.network.CommentProtocol): com.ianmusica.android.domain.CommentRepository

    @Binds
    @Singleton
    abstract fun bindSongInsightRepository(impl: SongInsightProtocol): SongInsightRepository

    @Binds
    @Singleton
    abstract fun bindMvRepository(impl: MvProtocol): MvRepository

    @Binds
    @Singleton
    abstract fun bindSheetMusicRepository(impl: SheetMusicProtocol): SheetMusicRepository

    @Binds
    @Singleton
    abstract fun bindLyricEnhanceRepository(impl: LyricEnhanceProtocol): LyricEnhanceRepository
}
