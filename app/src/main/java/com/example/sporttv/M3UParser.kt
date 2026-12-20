package com.example.sporttv

/**
 * Parseur M3U autonome gérant tvg-logo, group-title, nom de chaîne et URL.
 */
object M3UParser {
    private val attrRegex = Regex("""([\w-]+)="([^"]*)"""")

    /**
     * Analyse le contenu brut d'une playlist M3U et retourne les chaînes HTTPS valides.
     * Note : aucun usesCleartextTraffic n'est déclaré dans AndroidManifest.xml,
     * les flux HTTPS sont donc privilégiés par sécurité.
     */
    fun parse(rawPlaylist: String, allowHttpFallback: Boolean = false): List<Channel> {
        val channels = mutableListOf<Channel>()
        val seenUrls = mutableSetOf<String>()

        var currentLogo: String? = null
        var currentGroup = "Sports"
        var currentName = ""

        rawPlaylist.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach

            if (line.startsWith("#EXTINF:")) {
                currentLogo = null
                currentGroup = "Sports"
                currentName = ""

                attrRegex.findAll(line).forEach { match ->
                    val key = match.groupValues[1].lowercase()
                    val value = match.groupValues[2].trim()
                    when (key) {
                        "tvg-logo" -> {
                            if (value.startsWith("https://") || (allowHttpFallback && value.startsWith("http://"))) {
                                currentLogo = value
                            }
                        }
                        "group-title" -> {
                            if (value.isNotEmpty()) {
                                currentGroup = value.substringBefore(';').trim().ifEmpty { "Sports" }
                            }
                        }
                    }
                }

                val commaIndex = line.lastIndexOf(',')
                if (commaIndex in 0 until line.lastIndex) {
                    currentName = line.substring(commaIndex + 1).trim()
                }
                return@forEach
            }

            if (line.startsWith("#")) return@forEach

            val isValidScheme = line.startsWith("https://") ||
                (allowHttpFallback && line.startsWith("http://"))

            if (isValidScheme && seenUrls.add(line)) {
                val resolvedName = currentName.ifBlank { deriveNameFromUrl(line) }
                channels += Channel(
                    name = resolvedName,
                    url = line,
                    logoUrl = currentLogo,
                    groupTitle = currentGroup.ifBlank { "Sports" },
                )
            }

            currentLogo = null
            currentGroup = "Sports"
            currentName = ""
        }

        return channels
    }

    private fun deriveNameFromUrl(url: String): String {
        val segment = url.substringBefore('?')
            .substringAfterLast('/')
            .substringBeforeLast('.')
            .replace(Regex("[_-]+"), " ")
            .trim()
        return segment.ifEmpty { "Chaîne Sport" }
    }
}
