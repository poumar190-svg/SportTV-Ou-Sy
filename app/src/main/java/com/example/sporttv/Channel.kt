package com.example.sporttv

/**
 * Modèle représentant une chaîne IPTV extraite d'une playlist M3U.
 */
data class Channel(
    val name: String,
    val url: String,
    val logoUrl: String? = null,
    val groupTitle: String = "Sports",
)
