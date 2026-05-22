package com.lxc.musicplayer.services

import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper

object MusicPlayerService {

    private var mediaPlayer: MediaPlayer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var positionRunnable: Runnable? = null

    var playingState = false
        private set
    var positionMs = 0
        private set
    var durationMs = 0
        private set
    var completed = false
        private set

    // 当前歌曲信息（供 mini player 使用）
    var currentSongId: String = ""
    var currentSongName: String = ""
    var currentSongArtist: String = ""
    var currentSongCover: String = ""

    // 单一回调（两个 Activity 通过 onResume/onDestroy 互相覆盖，保证前台 Activity 独占回调）
    var onStateChange: ((Boolean) -> Unit)? = null
    var onPositionChange: ((Int) -> Unit)? = null
    var onDurationChange: ((Int) -> Unit)? = null
    var onCompletion: (() -> Unit)? = null
    var onSongInfoChange: ((String, String, String) -> Unit)? = null

    fun playUrl(url: String, name: String = "", artist: String = "", cover: String = "", id: String = "") {
        release()
        completed = false
        currentSongId = id
        currentSongName = name
        currentSongArtist = artist
        currentSongCover = cover
        onSongInfoChange?.invoke(name, artist, cover)

        mediaPlayer = MediaPlayer().apply {
            try {
                setDataSource(url)
                setOnPreparedListener { mp ->
                    durationMs = mp.duration
                    onDurationChange?.invoke(mp.duration)
                    mp.start()
                    playingState = true
                    onStateChange?.invoke(true)
                    startPositionPolling()
                }
                setOnCompletionListener {
                    playingState = false
                    onStateChange?.invoke(false)
                    completed = true
                    onCompletion?.invoke()
                }
                setOnErrorListener { _, _, _ ->
                    playingState = false
                    onStateChange?.invoke(false)
                    true
                }
                prepareAsync()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun pause() {
        mediaPlayer?.let { if (it.isPlaying) { it.pause(); playingState = false; onStateChange?.invoke(false) } }
    }

    fun resume() {
        mediaPlayer?.let { if (!it.isPlaying) { it.start(); playingState = true; onStateChange?.invoke(true) } }
    }

    fun togglePlayPause() {
        if (playingState) pause() else resume()
    }

    fun seekTo(ms: Int) {
        mediaPlayer?.seekTo(ms)
        positionMs = ms
        onPositionChange?.invoke(ms)
    }

    fun release() {
        positionRunnable?.let { handler.removeCallbacks(it) }
        positionRunnable = null
        try { mediaPlayer?.stop(); mediaPlayer?.release() } catch (_: Exception) {}
        mediaPlayer = null
        playingState = false
        positionMs = 0
        durationMs = 0
    }

    private fun startPositionPolling() {
        positionRunnable?.let { handler.removeCallbacks(it) }
        positionRunnable = Runnable {
            mediaPlayer?.let { mp ->
                if (mp.isPlaying) {
                    positionMs = mp.currentPosition
                    onPositionChange?.invoke(mp.currentPosition)
                    handler.postDelayed(positionRunnable!!, 500)
                }
            }
        }
        handler.postDelayed(positionRunnable!!, 500)
    }
}
