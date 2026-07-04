package com.ianmusica.android.network

import com.ianmusica.android.BuildConfig
import com.ianmusica.android.data.AppPreferences
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 传输层：负责 OkHttpClient / Retrofit / apiService 的构建与 cookie/header 拦截。
 * 不包含任何业务协议逻辑。
 */
@Singleton
class HttpTransport @Inject constructor(
    private val appPreferences: AppPreferences
) {
    companion object {
        private const val QQ_BASE_URL = "https://c.y.qq.com/"
    }

    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BODY
               else HttpLoggingInterceptor.Level.NONE
    }

    val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor(loggingInterceptor)
            .addInterceptor { chain ->
                val requestBuilder = chain.request().newBuilder()
                    .addHeader("Referer", "https://y.qq.com/")
                    .addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/114.0.0.0 Safari/537.36")

                val currentCookie = appPreferences.cookieStateFlow.value.replace("\n", "").replace("\r", "").trim()
                if (currentCookie.isNotEmpty()) {
                    requestBuilder.addHeader("Cookie", currentCookie)
                }

                chain.proceed(requestBuilder.build())
            }
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val retrofit: Retrofit by lazy {
        Retrofit.Builder()
            .baseUrl(QQ_BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
    }

    val apiService: QQMusicApiService by lazy {
        retrofit.create(QQMusicApiService::class.java)
    }
}
