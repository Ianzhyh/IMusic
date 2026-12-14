package com.ianmusica.android.network

import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.http.*

interface QQMusicApiService {
    /**
     * 搜索。
     *
     * 注意用的是 `search_for_qq_cp` 而不是 `client_search_cp`：
     * 后者已被腾讯关停，任何 `t` 取值都会返回 **HTTP 500**。
     * `t` 只在搜专辑时传 8；单曲/歌手搜索不传（对齐桌面端）。
     */
    @GET("soso/fcgi-bin/search_for_qq_cp")
    suspend fun search(
        @Query("w") keyword: String,
        @Query("format") format: String = "json",
        @Query("p") page: Int = 1,
        @Query("n") num: Int = 30,
        /** 8=专辑；单曲搜索不传 */
        @Query("t") type: Int? = null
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

    /** 经典 LRC / 译文兜底接口（Base64 编码，无 QRC 时补齐完整歌词）。 */
    @GET("https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg")
    suspend fun getClassicLyricRaw(
        @Query("songmid") songmid: String,
        @Query("g_tk") gtk: Int = 5381,
        @Query("format") format: String = "json",
        @Query("inCharset") inCharset: String = "utf8",
        @Query("outCharset") outCharset: String = "utf-8",
        @Header("Referer") referer: String = "https://y.qq.com/",
    ): ResponseBody

    /**
     * 通用 musicu.fcg GET 接口（返回原始 JSON，手动解析）。
     */
    @GET
    suspend fun getMusicuRaw(
        @Url url: String,
        @Query("data") data: String
    ): ResponseBody

    /**
     * 通用 musicu.fcg POST 接口（用于个性化推荐、登录、云端歌单/收藏读写等接口）。
     */
    @POST
    suspend fun postMusicuRaw(
        @Url url: String,
        @Body body: RequestBody,
    ): ResponseBody
}
