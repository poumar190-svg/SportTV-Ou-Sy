package com.example.sporttv

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

data class SportMatch(
    val id: String,
    val title: String,
    val league: String,
    val sport: String,
    val homeTeam: String,
    val awayTeam: String,
    val dateEvent: String,
    val timeText: String?,
    val venue: String?,
    val kickoffEpochMs: Long?,
)

/**
 * Client léger pour TheSportsDB (tier gratuit uniquement : max 3 matchs, pas de livescore).
 *
 * SÉCURITÉ : Aucune clé API privée ne doit être embarquée dans l'APK.
 * "123" correspond uniquement à l'identifiant public de démonstration TheSportsDB.
 * Pour une future migration vers un abonnement payant, remplacer cet appel direct
 * par un proxy serveur HTTPS (ex: https://votre-backend.example/api/matches) qui
 * conserve la vraie clé secrète dans les variables d'environnement du serveur.
 */
object SportsApi {
    private const val PUBLIC_DEMO_KEY = "123"
    private const val BASE_URL = "https://www.thesportsdb.com/api/v1/json"
    private const val FREE_TIER_MAX_MATCHES = 3

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(18, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Traduit une catégorie M3U (group-title) vers le nom de sport attendu par TheSportsDB.
     */
    fun mapCategoryToSport(groupTitle: String): String {
        val value = groupTitle.lowercase()
        return when {
            "foot" in value || "soccer" in value -> "Soccer"
            "basket" in value || "nba" in value -> "Basketball"
            "tennis" in value || "atp" in value || "wta" in value -> "Tennis"
            "rugby" in value -> "Rugby"
            "f1" in value || "motor" in value || "auto" in value -> "Motorsport"
            "hockey" in value || "nhl" in value -> "Ice Hockey"
            "baseball" in value || "mlb" in value -> "Baseball"
            "box" in value || "mma" in value || "fight" in value -> "Fighting"
            "volley" in value -> "Volleyball"
            "golf" in value -> "Golf"
            else -> "Soccer"
        }
    }

    /**
     * Récupère les matchs du jour pour un sport donné (limité à 3 matchs, sans livescore).
     */
    suspend fun todayMatches(
        sport: String = "Soccer",
        dateIso: String = LocalDate.now(ZoneOffset.UTC).format(DateTimeFormatter.ISO_LOCAL_DATE),
    ): Result<List<SportMatch>> = withContext(Dispatchers.IO) {
        runCatching {
            val encodedSport = URLEncoder.encode(sport, StandardCharsets.UTF_8.name())
            val encodedDate = URLEncoder.encode(dateIso, StandardCharsets.UTF_8.name())
            val url = "$BASE_URL/$PUBLIC_DEMO_KEY/eventsday.php?d=$encodedDate&s=$encodedSport"

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "SportTV-Android/1.0")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("Erreur TheSportsDB HTTP ${response.code}")
                }

                val body = response.body?.string()
                    ?: throw IOException("Réponse vide de TheSportsDB.")

                parseMatches(body, sport, dateIso)
            }
        }
    }

    private fun parseMatches(jsonText: String, fallbackSport: String, fallbackDate: String): List<SportMatch> {
        val root = JSONObject(jsonText)
        val eventsArray = root.optJSONArray("events") ?: return emptyList()
        val result = mutableListOf<SportMatch>()

        val limit = minOf(eventsArray.length(), FREE_TIER_MAX_MATCHES)
        for (i in 0 until limit) {
            val item = eventsArray.optJSONObject(i) ?: continue
            val home = item.optString("strHomeTeam").ifBlank { "À déterminer" }
            val away = item.optString("strAwayTeam").ifBlank { "À déterminer" }
            val title = item.optString("strEvent").ifBlank { "$home vs $away" }
            val dateEvent = item.optString("dateEvent").ifBlank { fallbackDate }
            val timeRaw = item.optString("strTime").takeIf { it.isNotBlank() && it != "null" }
            val timestampRaw = item.optString("strTimestamp").takeIf { it.isNotBlank() && it != "null" }

            result += SportMatch(
                id = item.optString("idEvent").ifBlank { "$dateEvent-$i" },
                title = title,
                league = item.optString("strLeague").ifBlank { fallbackSport },
                sport = item.optString("strSport").ifBlank { fallbackSport },
                homeTeam = home,
                awayTeam = away,
                dateEvent = dateEvent,
                timeText = timeRaw,
                venue = item.optString("strVenue").takeIf { it.isNotBlank() && it != "null" },
                kickoffEpochMs = parseKickoffEpochMs(dateEvent, timeRaw, timestampRaw),
            )
        }

        return result
    }

    private fun parseKickoffEpochMs(
        dateEvent: String,
        timeRaw: String?,
        timestampRaw: String?,
    ): Long? {
        if (!timestampRaw.isNullOrBlank()) {
            runCatching {
                val normalized = if (timestampRaw.contains("T")) {
                    if (timestampRaw.endsWith("Z")) timestampRaw else "${timestampRaw}Z"
                } else {
                    timestampRaw.replace(" ", "T") + "Z"
                }
                return Instant.parse(normalized).toEpochMilli()
            }
        }

        if (timeRaw.isNullOrBlank()) return null

        return runCatching {
            val cleanedTime = timeRaw.removeSuffix("Z").removeSuffix("+00:00").trim()
            val localDate = LocalDate.parse(dateEvent)
            val localTime = if (cleanedTime.length == 5) {
                LocalTime.parse("$cleanedTime:00")
            } else {
                LocalTime.parse(cleanedTime)
            }
            LocalDateTime.of(localDate, localTime).toInstant(ZoneOffset.UTC).toEpochMilli()
        }.getOrNull()
    }
}
