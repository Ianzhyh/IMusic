package com.ianmusica.android.di

import com.ianmusica.android.domain.PlaylistRepository
import com.ianmusica.android.domain.QqLoginDataSource
import com.ianmusica.android.domain.SearchRepository
import com.ianmusica.android.network.PlaylistProtocol
import com.ianmusica.android.network.QqLoginDataSourceImpl
import com.ianmusica.android.network.SearchProtocol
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
}
