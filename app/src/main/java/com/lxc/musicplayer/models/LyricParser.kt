package com.lxc.musicplayer.models

object LyricParser {

    /**
     * 解析 LRC 歌词文本
     *
     * 支持格式: [mm:ss.xx]歌词 或 [mm:ss]歌词
     *
     * @param lrcText 原始 LRC 文本
     * @return 按时间排序的歌词行列表
     */
    fun parse(lrcText: String): List<LyricLine> {
        if (lrcText.isBlank()) return emptyList()

        val regex = Regex("""\[(\d{1,3}):(\d{2})(?:\.(\d{2,3}))?\](.*)""")
        val result = mutableListOf<LyricLine>()

        lrcText.lines().forEach { line ->
            regex.matchEntire(line.trim())?.let { match ->
                val minutes = match.groupValues[1].toLongOrNull() ?: return@let
                val seconds = match.groupValues[2].toLongOrNull() ?: return@let
                val centiseconds = match.groupValues[3]

                val timeMs = minutes * 60_000 + seconds * 1_000 +
                        when (centiseconds.length) {
                            3 -> centiseconds.toLongOrNull() ?: 0L           // [mm:ss.xxx]
                            2 -> (centiseconds.toLongOrNull() ?: 0L) * 10     // [mm:ss.xx]
                            else -> 0L
                        }

                val text = match.groupValues[4]
                if (text.isNotBlank()) {
                    result.add(LyricLine(time = timeMs, text = text))
                }
            }
        }

        return result.sortedBy { it.time }
    }
}
