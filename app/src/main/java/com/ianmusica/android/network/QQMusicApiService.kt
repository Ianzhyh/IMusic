package com.ianmusica.android.network

import okhttp3.ResponseBody
import retrofit2.http.*

interface QQMusicApiService {
    @GET("soso/fcgi-bin/client_search_cp")
    suspend fun search(
        @Query("w") keyword: String,
        @Query("format") format: String = "json",
        @Query("p") page: Int = 1,
        @Query("n") num: Int = 30
    ): QQMusicSearchResponse

    @GET("v8/fcg-bin/fcg_play_single_song.fcg")
    suspend fun getPlaySingleSong(
        @Query("songmid") songmid: String,
        @Query("platform") platform: String = "yqq",
        @Query("format") format: String = "json"
    ): PlaySingleSongResponse

    @GET
    suspend fun getVKey(
        @Url url: String,
        @Query("data") data: String
    ): MusicuResponse

    @GET
    suspend fun getLyric(
        @Url url: String,
        @Query("data") data: String
    ): LyricResponse

    /**
     * 通用 musicu.fcg 接口（返回原始 JSON，手动解析）
     * 用于推荐歌单、排行榜、新歌、歌单详情等
     */
    @GET
    suspend fun getMusicuRaw(
        @Url url: String,
        @Query("data") data: String
    ): ResponseBody
}
