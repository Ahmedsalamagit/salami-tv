package com.salama.tv

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.salama.tv.data.Prefs
import com.salama.tv.data.Ratings
import com.salama.tv.data.XtreamRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class SalamaApp : Application(), ImageLoaderFactory {

    lateinit var prefs: Prefs
        private set
    lateinit var http: OkHttpClient
        private set
    lateinit var repo: XtreamRepository
        private set
    lateinit var ratings: Ratings
        private set

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    var userAgent: String = Prefs.DEFAULT_USER_AGENT
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = Prefs(this)
        http = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .addInterceptor { chain ->
                val req = chain.request()
                if (req.header("User-Agent") != null) chain.proceed(req)
                else chain.proceed(req.newBuilder().header("User-Agent", userAgent).build())
            }
            .build()
        repo = XtreamRepository(this, http)
        ratings = Ratings(this, http, prefs)
        appScope.launch { prefs.userAgent.collect { userAgent = it } }
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient { http.newBuilder().readTimeout(20, TimeUnit.SECONDS).build() }
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.20).build() }
        .diskCache {
            DiskCache.Builder()
                .directory(cacheDir.resolve("images"))
                .maxSizeBytes(300L * 1024 * 1024)
                .build()
        }
        .respectCacheHeaders(false)
        .crossfade(false) // posters appear instantly while scrolling
        .build()

    companion object {
        lateinit var instance: SalamaApp
            private set
    }
}
