package com.example.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

object AdhanAudioCache {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    fun getCachedFile(context: Context, muezzinId: String): File? {
        if (muezzinId.isBlank()) return null
        val dir = File(context.applicationContext.filesDir, "adhan_audio")
        val target = File(dir, "$muezzinId.mp3")
        return target.takeIf { it.exists() && it.length() > 8192L }
    }

    fun deleteCachedFile(context: Context, muezzinId: String) {
        if (muezzinId.isBlank()) return
        runCatching {
            val dir = File(context.applicationContext.filesDir, "adhan_audio")
            File(dir, "$muezzinId.mp3").delete()
            File(dir, "$muezzinId.mp3.tmp").delete()
        }
    }

    fun isNetworkConnected(context: Context): Boolean {
        return runCatching {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(false)
    }

    suspend fun prefetchMuezzin(
        context: Context,
        muezzinId: String,
        audioUrl: String?
    ): File? = withContext(Dispatchers.IO) {
        if (audioUrl.isNullOrBlank() || muezzinId.isBlank()) return@withContext null
        getCachedFile(context, muezzinId)?.let { return@withContext it }
        if (!isNetworkConnected(context)) return@withContext null

        val dir = File(context.applicationContext.filesDir, "adhan_audio").apply { mkdirs() }
        val target = File(dir, "$muezzinId.mp3")
        val temp = File(dir, "$muezzinId.mp3.tmp")

        runCatching {
            val request = Request.Builder().url(audioUrl).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use
                val contentType = response.header("Content-Type")?.lowercase().orEmpty()
                if (contentType.startsWith("text/") || contentType.contains("html") || contentType.contains("json")) {
                    return@use
                }
                val body = response.body ?: return@use
                temp.outputStream().use { out ->
                    body.byteStream().copyTo(out)
                }
                if (temp.length() > 8192L) {
                    if (target.exists()) target.delete()
                    temp.renameTo(target)
                } else {
                    temp.delete()
                }
            }
        }.onFailure {
            runCatching { temp.delete() }
        }

        target.takeIf { it.exists() && it.length() > 8192L }
    }
}
