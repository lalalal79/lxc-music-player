package com.lxc.musicplayer.models

import android.os.Environment
import java.io.File

object LocalScanner {
    private const val MAX_DEPTH = 4
    private const val MAX_FILES = 5000

    private val skipNames = setOf(
        "Android", "data", "obb", "Pictures", "DCIM", "Movies",
        "Notifications", "Ringtones", "Alarms", "Podcasts",
        ".thumbnails", "cache"
    )

    fun scan(): List<Song> {
        val songs = mutableListOf<Song>()
        val roots = listOfNotNull(
            Environment.getExternalStorageDirectory(),
            File("/storage/emulated/0")
        ).distinct()
        for (root in roots) scanDir(root, 0, songs)
        return songs
    }

    private fun scanDir(dir: File, depth: Int, songs: MutableList<Song>) {
        if (depth > MAX_DEPTH || songs.size >= MAX_FILES) return
        val files = try { dir.listFiles() } catch (_: Exception) { null } ?: return
        for (f in files) {
            if (songs.size >= MAX_FILES) return
            when {
                f.isDirectory -> {
                    val name = f.name
                    if (name in skipNames || name.startsWith(".")) continue
                    scanDir(f, depth + 1, songs)
                }
                f.isFile && f.name.lowercase().endsWith(".mp3") -> {
                    val (songName, artist) = parseFileName(f.name)
                    songs.add(Song(
                        id = f.absolutePath,
                        name = songName,
                        artist = artist,
                        source = "local"
                    ))
                }
            }
        }
    }

    fun parseFileName(fileName: String): Pair<String, String> {
        val nameNoExt = fileName.substringBeforeLast(".")
        val cleaned = nameNoExt
            .replace(Regex("""\[.*?]|\(.*?\)|（.*?）|\{.*?}|【.*?】"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (cleaned.contains("-")) {
            val parts = cleaned.split("-", limit = 2)
            if (parts.size == 2) {
                val a = parts[0].trim()
                val b = parts[1].trim()
                if (a.length in 1..20 && b.length in 1..50) return Pair(b, a)
            }
        }
        if (cleaned.contains("_")) {
            val parts = cleaned.split("_", limit = 2)
            if (parts.size == 2) return Pair(parts[1].trim(), parts[0].trim())
        }
        return Pair(cleaned, "")
    }
}
