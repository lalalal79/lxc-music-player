package com.lxc.musicplayer.models

data class Song(
    val id: String,
    val name: String,
    val artist: String,
    val album: String = "",
    val coverUrl: String = "",
    val duration: Int = 0,
    val source: String = "netease"
) {
    fun toJson(): Map<String, Any?> = mapOf(
        "id" to id,
        "name" to name,
        "artist" to artist,
        "album" to album,
        "coverUrl" to coverUrl,
        "duration" to duration,
        "source" to source
    )

    companion object {
        fun fromJson(json: Map<String, Any?>, source: String): Song {
            return Song(
                id = json["id"]?.toString() ?: "",
                name = json["name"]?.toString() ?: "",
                artist = json["artist"]?.toString() ?: "",
                album = json["album"]?.toString() ?: "",
                coverUrl = json["coverUrl"]?.toString() ?: "",
                duration = (json["duration"] as? Number)?.toInt() ?: 0,
                source = source
            )
        }
    }
}
