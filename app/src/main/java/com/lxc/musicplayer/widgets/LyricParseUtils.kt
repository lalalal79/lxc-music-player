package com.lxc.musicplayer.widgets

import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader

object LyricParseUtils {

    fun parseFile(file: File): LyricInfo? {
        return try {
            parse(FileInputStream(file))
        } catch (_: Exception) {
            null
        }
    }

    fun parseText(lyricText: String): LyricInfo? {
        if (lyricText.isBlank()) return null
        return parse(ByteArrayInputStream(lyricText.toByteArray()))
    }

    private fun parse(inputStream: java.io.InputStream): LyricInfo? {
        val lyricInfo = LyricInfo()
        val reader = BufferedReader(InputStreamReader(inputStream, "UTF-8"))
        var line: String?
        while (reader.readLine().also { line = it } != null) {
            analyzeLine(lyricInfo, line!!)
        }
        lyricInfo.songLines.sortBy { it.start }
        reader.close()
        inputStream.close()
        return lyricInfo
    }

    private fun analyzeLine(lyricInfo: LyricInfo, line: String) {
        try {
            val index = line.indexOf("]")
            if (index < 0) return

            when {
                line.startsWith("[offset:") -> {
                    lyricInfo.songOffset = line.substring(8, index).trim().toLongOrNull() ?: 0
                }
                line.startsWith("[ti:") -> {
                    lyricInfo.songTitle = line.substring(4, index).trim()
                }
                line.startsWith("[ar:") -> {
                    lyricInfo.songArtist = line.substring(4, index).trim()
                }
                line.startsWith("[al:") -> {
                    lyricInfo.songAlbum = line.substring(4, index).trim()
                }
                line.startsWith("[by:") || line.startsWith("[total:") -> {
                    return // skip metadata
                }
                // [01:23.45]lyric text
                line[0] == '[' && line[1].isDigit() && !line.endsWith("]") -> {
                    val lastBracket = line.lastIndexOf("]")
                    var content = line.substring(lastBracket + 1).trim()
                    // Remove TRC per-character timing tags like <123>
                    content = content.replace(Regex("<[0-9]{1,5}>"), "")
                    if (content.isEmpty()) content = "......"

                    val timesSection = line.substring(0, lastBracket + 1)
                    val timeStrings = timesSection.replace("[", "-").replace("]", "-").split("-")
                    for (ts in timeStrings) {
                        if (ts.trim().isEmpty()) continue
                        val lineInfo = LyricInfo.LineInfo(
                            content = content,
                            start = parseTime(ts)
                        )
                        lyricInfo.songLines.add(lineInfo)
                    }
                }
            }
        } catch (_: Exception) { }
    }

    private fun parseTime(timeString: String): Long {
        // mm:ss.xx → milliseconds
        val parts = timeString.replace('.', ':').split(":")
        if (parts.size < 2) return 0
        val minutes = parts[0].trim().toIntOrNull() ?: 0
        val seconds = parts[1].trim().toIntOrNull() ?: 0
        val millis = if (parts.size >= 3) parts[2].trim().toIntOrNull() ?: 0 else 0
        return minutes * 60_000L + seconds * 1000L + millis
    }
}
