package com.lxc.musicplayer.widgets

data class LyricInfo(
    var songLines: MutableList<LineInfo> = mutableListOf(),
    var songArtist: String? = null,
    var songTitle: String? = null,
    var songAlbum: String? = null,
    var songOffset: Long = 0
) {
    data class LineInfo(
        var content: String = "",
        var start: Long = 0
    )
}
