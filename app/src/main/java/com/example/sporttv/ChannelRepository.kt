package com.example.sporttv

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

data class PlaylistResult(
    val channels: List<Channel>,
    val sourceUrl: String,
    val usedFallback: Boolean,
)

/**
 * Dépôt réseau chargé de récupérer la playlist M3U publique via OkHttp avec timeouts.
 */
class ChannelRepository(
    private val client: OkHttpClient = defaultHttpClient(),
) {
    companion object {
        const val PRIMARY_PLAYLIST_URL = "https://iptv-org.github.io/iptv/categories/sports.m3u"
        const val FALLBACK_PLAYLIST_URL = "https://iptv-org.github.io/iptv/index.m3u"

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    suspend fun loadChannels(): Result<PlaylistResult> = withContext(Dispatchers.IO) {
        val primaryAttempt = runCatching {
            val raw = fetchText(PRIMARY_PLAYLIST_URL)
            val parsed = M3UParser.parse(raw)
            if (parsed.isEmpty()) throw IOException("La playlist principale ne contient aucune chaîne HTTPS.")
            PlaylistResult(
                channels = parsed,
                sourceUrl = PRIMARY_PLAYLIST_URL,
                usedFallback = false,
            )
        }

        if (primaryAttempt.isSuccess) {
            return@withContext primaryAttempt
        }

        // Bascule automatique vers index.m3u en cas d'indisponibilité de sports.m3u.
        runCatching {
            val rawFallback = fetchText(FALLBACK_PLAYLIST_URL)
            val allParsed = M3UParser.parse(rawFallback)
            val sportOnly = allParsed.filter { channel ->
                channel.groupTitle.contains("sport", ignoreCase = true) ||
                    channel.name.contains("sport", ignoreCase = true)
            }
            val finalList = if (sportOnly.isNotEmpty()) sportOnly else allParsed.take(150)
            if (finalList.isEmpty()) throw IOException("La playlist de secours est vide.")
            PlaylistResult(
                channels = finalList,
                sourceUrl = FALLBACK_PLAYLIST_URL,
                usedFallback = true,
            )
        }
    }

    private fun fetchText(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "SportTV-Android/1.0")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Erreur HTTP ${response.code} pour $url")
            }
            return response.body?.string()
                ?: throw IOException("Réponse vide du serveur IPTV.")
        }
    }
}
