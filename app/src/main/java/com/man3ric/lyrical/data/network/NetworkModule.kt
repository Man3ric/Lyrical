package com.man3ric.lyrical.data.network

import com.google.gson.GsonBuilder
import com.man3ric.lyrical.data.storage.SessionStore
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object NetworkModule {

    fun provideOkHttp(sessionStore: SessionStore): OkHttpClient {
        val cookieInterceptor = Interceptor { chain ->
            val builder = chain.request().newBuilder()
            sessionStore.getCookie()?.let { cookie ->
                builder.addHeader("Cookie", cookie)
            }
            // Identify ourselves politely (LRCLIB requires a UA; good practice everywhere)
            builder.addHeader("User-Agent", "Lyrical-Android/0.1 (personal lyrics fetcher)")
            chain.proceed(builder.build())
        }
        return OkHttpClient.Builder()
            .addInterceptor(cookieInterceptor)
            .addInterceptor(HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
            })
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    fun provideRetrofit(): Retrofit {
        return Retrofit.Builder()
            .baseUrl("https://lrclib.net/")
            .addConverterFactory(GsonConverterFactory.create(GsonBuilder().create()))
            .build()
    }
}
