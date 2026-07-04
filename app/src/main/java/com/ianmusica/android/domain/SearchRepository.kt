package com.ianmusica.android.domain

interface SearchRepository {
    suspend fun search(query: String): List<Song>
}
