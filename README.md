# SportTV — Android (Kotlin + Jetpack Compose)

Application Android native (`com.example.sporttv`) combinant streaming HLS public, calendrier des matchs du jour et rappels programmés.

## Architecture (7 fichiers Kotlin)
- `Channel.kt` — modèle `data class Channel`
- `M3UParser.kt` — parseur M3U (`tvg-logo`, `group-title`, nom, URL)
- `ChannelRepository.kt` — chargement OkHttp avec timeouts + secours vers `index.m3u`
- `SportsApi.kt` — `todayMatches()` + `mapCategoryToSport()` (TheSportsDB tier gratuit, max 3 matchs, sans livescore)
- `NotificationHelper.kt` — canal Android O+ et `show()` sécurisé
- `MatchReminderWorker.kt` — `CoroutineWorker` déclenché 15 min avant un match
- `MainActivity.kt` — UI Compose complète avec ExoPlayer Media3 `1.11.1`, recherche, filtres et gestion de `POST_NOTIFICATIONS`

## Lancer dans Android Studio
1. Décompresser `SportTV-Android.zip`
2. Ouvrir le dossier `SportTV` dans Android Studio (JDK 17 requis)
3. Synchroniser Gradle puis exécuter sur un émulateur ou téléphone Android 8.0+ (API 26+)

## Notes sécurité & API
- Aucune clé API privée n'est embarquée dans l'APK. `"123"` est la clé publique de démonstration TheSportsDB (tier gratuit limité à 3 matchs, sans livescore).
- Pour la production, migrer `SportsApi.kt` vers un proxy backend HTTPS conservant votre clé privée côté serveur.
- `usesCleartextTraffic` n'est **pas** activé dans `AndroidManifest.xml`.
