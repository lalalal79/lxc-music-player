package com.lxc.musicplayer

import android.animation.ObjectAnimator
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.CountDownTimer
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.bumptech.glide.Glide
import com.lxc.musicplayer.models.Song
import com.lxc.musicplayer.services.DirectApiService
import com.lxc.musicplayer.services.MusicPlayerService
import com.lxc.musicplayer.widgets.LyricParseUtils
import com.lxc.musicplayer.widgets.PlayPauseView
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

class PlayerFragment : Fragment() {

    companion object {
        private const val TAG = "PlayerFragment"
        private const val PREFS_RECENT = "lxc_music_recent"
        private const val KEY_RECENT = "recent_list"
        private const val PREFS_PLAY = "lxc_play_state"
        private const val KEY_PLAYLIST = "playlist_json"
        private const val KEY_PLAY_INDEX = "play_index"
        private const val KEY_PLAY_MODE = "play_mode"
        private const val PREFS_LYRIC = "lxc_lyric_cache"
        private const val MAX_RECENT = 20

        var playlist = mutableListOf<Song>()
        var currentPlayIndex = -1
        var playMode = 0

        fun newInstance(songId: String, songName: String, songArtist: String, songCover: String, songSource: String): PlayerFragment {
            return PlayerFragment().apply {
                arguments = Bundle().apply {
                    putString("song_id", songId)
                    putString("song_name", songName)
                    putString("song_artist", songArtist)
                    putString("song_cover", songCover)
                    putString("song_source", songSource)
                }
            }
        }

        fun setPlaylist(songs: List<Song>, startIndex: Int = 0, context: Context? = null) {
            playlist.clear()
            playlist.addAll(songs)
            currentPlayIndex = startIndex.coerceIn(0, songs.size - 1)
            if (context != null) savePlayState(context)
        }

        fun savePlayState(context: Context) {
            try {
                val prefs = context.getSharedPreferences(PREFS_PLAY, Context.MODE_PRIVATE)
                val arr = JSONArray()
                playlist.forEach { arr.put(songToJson(it)) }
                prefs.edit()
                    .putString(KEY_PLAYLIST, arr.toString())
                    .putInt(KEY_PLAY_INDEX, currentPlayIndex)
                    .putInt(KEY_PLAY_MODE, playMode)
                    .apply()
            } catch (e: Exception) { Log.e(TAG, "savePlayState error", e) }
        }

        fun restorePlayState(context: Context) {
            val prefs = context.getSharedPreferences(PREFS_PLAY, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_PLAYLIST, null) ?: return
            try {
                val arr = JSONArray(raw)
                playlist.clear()
                for (i in 0 until arr.length()) {
                    playlist.add(jsonToSong(arr.getJSONObject(i)))
                }
                currentPlayIndex = prefs.getInt(KEY_PLAY_INDEX, -1)
                playMode = prefs.getInt(KEY_PLAY_MODE, 0)
                val song = playlist.getOrNull(currentPlayIndex)
                if (song != null) {
                    MusicPlayerService.currentSongName = song.name
                    MusicPlayerService.currentSongArtist = song.artist
                    MusicPlayerService.currentSongCover = song.coverUrl
                    MusicPlayerService.currentSongId = song.id
                }
            } catch (e: Exception) { Log.e(TAG, "restorePlayState error", e) }
        }

        // ─── JSON 辅助方法 ───────────────────────────────────
        private fun songToJson(song: Song): JSONObject = JSONObject().apply {
            put("id", song.id); put("name", song.name); put("artist", song.artist)
            put("album", song.album); put("coverUrl", song.coverUrl)
            put("duration", song.duration); put("source", song.source)
        }

        private fun jsonToSong(obj: JSONObject): Song = Song(
            id = obj.optString("id", ""), name = obj.optString("name", ""),
            artist = obj.optString("artist", ""), album = obj.optString("album", ""),
            coverUrl = obj.optString("coverUrl", ""),
            duration = obj.optInt("duration", 0),
            source = obj.optString("source", "netease")
        )

        private fun readJsonArray(prefs: android.content.SharedPreferences, key: String): JSONArray {
            val raw = prefs.getString(key, "[]") ?: "[]"
            return try { JSONArray(raw) } catch (_: Exception) { JSONArray() }
        }

        fun isFavorite(songId: String, context: Context): Boolean {
            return try {
                val arr = readJsonArray(
                    context.getSharedPreferences("lxc_music_favorites", Context.MODE_PRIVATE),
                    "favorites_list")
                (0 until arr.length()).any { arr.getJSONObject(it).optString("id") == songId }
            } catch (_: Exception) { false }
        }

        fun toggleFavorite(song: Song, context: Context): Boolean {
            return try {
                val prefs = context.getSharedPreferences("lxc_music_favorites", Context.MODE_PRIVATE)
                val arr = readJsonArray(prefs, "favorites_list")
                var found = -1
                for (i in 0 until arr.length()) {
                    if (arr.getJSONObject(i).optString("id") == song.id) { found = i; break }
                }
                if (found >= 0) {
                    arr.remove(found)
                    prefs.edit().putString("favorites_list", arr.toString()).apply()
                    false
                } else {
                    arr.put(songToJson(song))
                    prefs.edit().putString("favorites_list", arr.toString()).apply()
                    true
                }
            } catch (e: Exception) { Log.e(TAG, "toggleFavorite error", e); false }
        }

        fun saveRecentSong(context: Context, song: Song) {
            try {
                val prefs = context.getSharedPreferences(PREFS_RECENT, Context.MODE_PRIVATE)
                val arr = readJsonArray(prefs, KEY_RECENT)
                // 移除旧记录
                var i = 0
                while (i < arr.length()) {
                    if (arr.getJSONObject(i).optString("id") == song.id) { arr.remove(i) } else { i++ }
                }
                // 插入到最前面
                val newArr = JSONArray()
                newArr.put(songToJson(song))
                for (j in 0 until minOf(arr.length(), MAX_RECENT - 1)) {
                    newArr.put(arr.getJSONObject(j))
                }
                prefs.edit().putString(KEY_RECENT, newArr.toString()).apply()
            } catch (e: Exception) { Log.e(TAG, "saveRecentSong error", e) }
        }
    }

    private lateinit var ivCover: ImageView
    private lateinit var ivBgBlur: ImageView
    private lateinit var tvSongName: TextView
    private lateinit var tvArtist: TextView
    private lateinit var tvSource: TextView
    private lateinit var coverContainer: View
    private lateinit var lyricTopSpacer: View
    private lateinit var seekBar: SeekBar
    private lateinit var tvCurrentTime: TextView
    private lateinit var tvTotalTime: TextView
    private lateinit var lyricView: com.lxc.musicplayer.widgets.LyricView
    private lateinit var btnPlayPause: PlayPauseView
    private lateinit var btnFavorite: ImageButton
    private lateinit var btnMode: ImageButton
    private lateinit var btnDownload: ImageButton
    private lateinit var btnSearchLyric: ImageButton

    // 封面旋转动画
    private var coverRotateAnim: ObjectAnimator? = null
    private var coverAngle: Float = 0f

    // 歌词全屏标志
    private var lyricsFullscreen = false
    private var lyricBtn: ImageButton? = null

    // 定时关闭
    private var timer: CountDownTimer? = null
    private var timerRunning = false
    private var timerBtn: ImageButton? = null

    private var currentSong: Song? = null
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val view = inflater.inflate(R.layout.activity_player, container, false)

        ivCover = view.findViewById(R.id.ivCover)
        ivBgBlur = view.findViewById(R.id.ivBgBlur)
        tvSongName = view.findViewById(R.id.tvSongName)
        tvArtist = view.findViewById(R.id.tvArtist)
        tvSource = view.findViewById(R.id.tvSource)
        coverContainer = view.findViewById(R.id.coverContainer)
        lyricTopSpacer = view.findViewById(R.id.lyricTopSpacer)
        seekBar = view.findViewById(R.id.seekBar)
        tvCurrentTime = view.findViewById(R.id.tvCurrentTime)
        tvTotalTime = view.findViewById(R.id.tvTotalTime)
        lyricView = view.findViewById(R.id.lyricView)
        btnPlayPause = view.findViewById(R.id.btnPlayPause)
        btnFavorite = view.findViewById(R.id.btnFavorite)
        btnMode = view.findViewById(R.id.btnMode)
        btnDownload = view.findViewById(R.id.btnDownload)
        btnSearchLyric = view.findViewById(R.id.btnSearchLyric)
        val btnLyric = view.findViewById<ImageButton>(R.id.btnLyric)
        lyricBtn = btnLyric
        timerBtn = view.findViewById(R.id.btnTimer)

        // 音乐按钮 → 切换全屏歌词
        btnLyric.setOnClickListener {
            toggleLyricsFullscreen()
        }

        // 定时关闭按钮
        timerBtn!!.setOnClickListener { showTimerDialog() }

        // 返回按钮
        view.findViewById<ImageButton>(R.id.btnBack).setOnClickListener {
            (requireActivity() as? MainActivity)?.hidePlayer()
        }

        // 放大镜 → 搜索歌词下载匹配
        btnSearchLyric.setOnClickListener {
            showLyricSearchDialog()
        }

        // 播放/暂停按钮
        btnPlayPause.setOnClickListener {
            if (MusicPlayerService.playingState) {
                MusicPlayerService.pause()
                pauseCoverRotation()
            } else {
                MusicPlayerService.resume()
                startCoverRotation()
            }
            if (MusicPlayerService.playingState) btnPlayPause.play() else btnPlayPause.pause()
            (requireActivity() as? MainActivity)?.refreshMiniPlayer()
        }

        // 上一首
        view.findViewById<ImageButton>(R.id.btnPrev).setOnClickListener {
            playPrevNext(-1)
        }

        // 下一首
        view.findViewById<ImageButton>(R.id.btnNext).setOnClickListener {
            playPrevNext(1)
        }

        // 收藏按钮
        updateFavoriteIcon()
        btnFavorite.setOnClickListener {
            val song = currentSong ?: return@setOnClickListener
            val isFav = toggleFavorite(song, requireContext())
            updateFavoriteIcon(isFav)
            Toast.makeText(requireContext(), if (isFav) "已添加收藏" else "已取消收藏", Toast.LENGTH_SHORT).show()
        }

        // 播放模式按钮
        updateModeIcon()
        btnMode.setOnClickListener {
            playMode = (playMode + 1) % 3
            updateModeIcon()
            val modeNames = arrayOf("顺序播放", "单曲循环", "随机播放")
            Toast.makeText(requireContext(), modeNames[playMode], Toast.LENGTH_SHORT).show()
            savePlayState(requireContext())
        }

        // 下载按钮 — 智能判断在线/本地
        btnDownload.setOnClickListener {
            val song = currentSong ?: return@setOnClickListener
            if (song.source == "local" || song.id.startsWith("/")) {
                Toast.makeText(requireContext(), "本地歌曲无需下载", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            // 在线歌曲：获取直链并下载
            scope.launch {
                try {
                    Toast.makeText(requireContext(), "获取下载链接...", Toast.LENGTH_SHORT).show()
                    val url = withContext(Dispatchers.IO) { DirectApiService.getSongUrl(song.id) }
                    if (url.isNullOrEmpty()) {
                        Toast.makeText(requireContext(), "获取下载链接失败", Toast.LENGTH_SHORT).show()
                        return@launch
                    }
                    val fileName = "${song.artist} - ${song.name}.mp3"
                        .replace(Regex("""[/\\:*?"<>|]"""), "_")
                    val dir = java.io.File(android.os.Environment.getExternalStoragePublicDirectory(
                        android.os.Environment.DIRECTORY_MUSIC), "XPlayer")
                    dir.mkdirs()
                    val filePath = java.io.File(dir, fileName).absolutePath
                    Toast.makeText(requireContext(), "正在下载: ${song.name}", Toast.LENGTH_SHORT).show()
                    val ok = withContext(Dispatchers.IO) {
                        DirectApiService.downloadSong(url, filePath)
                    }
                    Toast.makeText(requireContext(),
                        if (ok) "已下载到 ${dir.name}/${fileName}" else "下载失败",
                        Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    Log.e(TAG, "download error", e)
                    Toast.makeText(requireContext(), "下载出错: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }

        // 播放列表按钮已移除
        // 进度条
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            private var tracking = false
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                if (fromUser && tracking && sb != null && MusicPlayerService.durationMs > 0) {
                    tvCurrentTime.text = fmtTime((p.toFloat() / sb.max * MusicPlayerService.durationMs).toInt())
                }
            }
            override fun onStartTrackingTouch(sb: SeekBar?) { tracking = true }
            override fun onStopTrackingTouch(sb: SeekBar?) {
                tracking = false
                if (sb != null && MusicPlayerService.durationMs > 0) {
                    MusicPlayerService.seekTo((sb.progress.toFloat() / sb.max * MusicPlayerService.durationMs).toInt())
                }
            }
        })

        val args = arguments ?: return view
        val songId = args.getString("song_id") ?: ""
        val songName = args.getString("song_name") ?: "未知歌曲"
        val songArtist = args.getString("song_artist") ?: "未知歌手"
        val songCover = args.getString("song_cover") ?: ""
        val songSource = args.getString("song_source") ?: "netease"

        currentSong = Song(id = songId, name = songName, artist = songArtist, coverUrl = songCover, source = songSource)

        val idx = playlist.indexOfFirst { it.id == songId }
        if (idx >= 0) currentPlayIndex = idx
        else { playlist.add(currentSong!!); currentPlayIndex = playlist.size - 1 }

        saveRecentSong(requireContext(), currentSong!!)
        displaySongInfo()

        val isSameSong = songId == MusicPlayerService.currentSongId && MusicPlayerService.playingState
        if (!isSameSong) loadAndPlay(songId)
        loadAllInfo(songId, songName, songCover, songSource)
        observePlayerState()

        // 初始化播放按钮状态
        if (MusicPlayerService.playingState) btnPlayPause.play() else btnPlayPause.pause()
        if (MusicPlayerService.playingState) startCoverRotation() else pauseCoverRotation()

        (requireActivity() as? MainActivity)?.refreshMiniPlayer()

        return view
    }

    // ─── 封面旋转动画 ───────────────────────────────────────────────

    private fun startCoverRotation() {
        coverRotateAnim?.cancel()
        coverRotateAnim = ObjectAnimator.ofFloat(ivCover, "rotation", coverAngle, coverAngle + 360f).apply {
            duration = 18000L
            interpolator = LinearInterpolator()
            repeatCount = ObjectAnimator.INFINITE
            addUpdateListener { coverAngle = ivCover.rotation }
            start()
        }
    }

    private fun pauseCoverRotation() {
        coverAngle = ivCover.rotation
        coverRotateAnim?.pause()
    }

    private fun resetCoverRotation() {
        coverRotateAnim?.cancel()
        coverAngle = 0f
        ivCover.rotation = 0f
    }

    // ─── 歌词全屏切换 ───────────────────────────────────────────

    private fun toggleLyricsFullscreen() {
        lyricsFullscreen = !lyricsFullscreen
        if (lyricsFullscreen) {
            coverContainer.visibility = View.GONE
            lyricTopSpacer.visibility = View.VISIBLE
            lyricBtn?.setColorFilter(0xFFB08CF0.toInt(), android.graphics.PorterDuff.Mode.SRC_IN)
            Toast.makeText(requireContext(), "歌词全屏模式", Toast.LENGTH_SHORT).show()
        } else {
            coverContainer.visibility = View.VISIBLE
            lyricTopSpacer.visibility = View.GONE
            lyricBtn?.clearColorFilter()
            lyricBtn?.setColorFilter(0xFF8877CC.toInt(), android.graphics.PorterDuff.Mode.SRC_IN)
        }
    }

    // ─── 收藏 & 播放模式图标 ───────────────────────────────────────

    private fun updateFavoriteIcon(isFav: Boolean = isFavorite(currentSong?.id ?: "", requireContext())) {
        if (isFav) {
            btnFavorite.setImageResource(R.drawable.ic_favorite_filled)
            btnFavorite.setColorFilter(0xFFFF6B9D.toInt(), android.graphics.PorterDuff.Mode.SRC_IN)
        } else {
            btnFavorite.setImageResource(R.drawable.ic_favorite_outline)
            btnFavorite.clearColorFilter()
            btnFavorite.setColorFilter(0xFF8877CC.toInt(), android.graphics.PorterDuff.Mode.SRC_IN)
        }
    }

    private fun updateModeIcon() {
        val (res, tint) = when (playMode) {
            1 -> Pair(R.drawable.ic_repeat_one, 0xFFB08CF0.toInt())
            2 -> Pair(R.drawable.ic_shuffle, 0xFFB08CF0.toInt())
            else -> Pair(R.drawable.ic_repeat, 0xFF8877CC.toInt())
        }
        btnMode.setImageResource(res)
        btnMode.setColorFilter(tint, android.graphics.PorterDuff.Mode.SRC_IN)
    }

    // ─── 歌曲信息显示 ─────────────────────────────────────────────

    private fun displaySongInfo() {
        val s = currentSong ?: return
        tvSongName.text = s.name
        tvArtist.text = s.artist

        // 显示歌曲来源标签
        val (sourceLabel, sourceColor) = when {
            s.source == "local" || s.id.startsWith("/") -> "本地歌曲" to 0xFF5BC0BE.toInt()
            s.source == "qqmusic" -> "QQ音乐" to 0xFF50C878.toInt()
            s.source == "free" -> "自由源" to 0xFFFF8C42.toInt()
            else -> "网易云音乐" to 0xFFE94560.toInt()
        }
        tvSource.text = sourceLabel
        tvSource.setTextColor(sourceColor)
        tvSource.visibility = View.VISIBLE

        // 本地歌曲隐藏下载按钮
        val isLocal = s.source == "local" || s.id.startsWith("/")
        btnDownload.visibility = if (isLocal) View.GONE else View.VISIBLE

        if (s.coverUrl.isNotEmpty()) {
            Glide.with(requireContext()).load(s.coverUrl)
                .placeholder(R.drawable.default_cover).error(R.drawable.default_cover).into(ivCover)
            Glide.with(requireContext()).load(s.coverUrl)
                .placeholder(R.drawable.default_cover).error(R.drawable.default_cover).into(ivBgBlur)
        } else {
            ivCover.setImageResource(R.drawable.default_cover)
            ivBgBlur.setImageResource(R.drawable.default_cover)
        }
        updateFavoriteIcon()
        resetCoverRotation()
        if (MusicPlayerService.playingState) startCoverRotation()
    }

    // ─── 播放控制 ─────────────────────────────────────────────────

    private fun loadAndPlay(songId: String) {
        val s = currentSong
        scope.launch {
            try {
                val url = if (songId.startsWith("/")) songId
                else withContext(Dispatchers.IO) { DirectApiService.getSongUrl(songId) }
                if (!url.isNullOrEmpty()) {
                    MusicPlayerService.playUrl(url, s?.name ?: "", s?.artist ?: "", s?.coverUrl ?: "", s?.id ?: "")
                    startCoverRotation()
                btnPlayPause.play()
                } else {
                    Toast.makeText(requireContext(), "获取播放链接失败", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) { Log.e(TAG, "loadAndPlay error", e) }
        }
    }

    private fun loadAllInfo(songId: String, songName: String, existingCover: String, source: String) {
        scope.launch {
            val cached = getCachedLyric(songId)
            if (!cached.isNullOrBlank()) {
                lyricView.setLyricContent(cached)
            }

            val artist = currentSong?.artist?.takeUnless { it == "未知歌手" || it == "未知艺术家" || it == "未知" } ?: ""
            var cover = existingCover
            var lrcText: String? = null
            val isLocal = source == "local" || songId.startsWith("/")

            if (isLocal) {
                // 本地歌曲：先检查同目录下的 .lrc 文件和 .jpg 封面
                val mp3File = java.io.File(songId)
                val lrcFile = java.io.File(mp3File.parent, "${mp3File.nameWithoutExtension}.lrc")
                val coverFile = java.io.File(mp3File.parent, "${mp3File.nameWithoutExtension}.jpg")
                
                // 已有本地歌词直接加载
                if (lrcFile.exists() && cached.isNullOrBlank()) {
                    lrcText = lrcFile.readText()
                    saveCachedLyric(songId, lrcText!!)
                }
                // 已有本地封面直接加载
                if (coverFile.exists() && cover.isEmpty()) {
                    cover = coverFile.absolutePath
                    currentSong = currentSong?.copy(coverUrl = cover)
                    Glide.with(requireContext()).load(coverFile).placeholder(R.drawable.default_cover).into(ivCover)
                    Glide.with(requireContext()).load(coverFile).placeholder(R.drawable.default_cover).into(ivBgBlur)
                }
                // 没有歌词或封面时在线搜索下载
                if (lrcText.isNullOrBlank() || cover.isEmpty()) {
                    val searchKeyword = listOfNotNull(songName.ifBlank { null }, artist.ifBlank { null }).joinToString(" ")
                    val results = withContext(Dispatchers.IO) { DirectApiService.searchNetease(searchKeyword) }
                    if (results.isNotEmpty()) {
                        val best = pickBestMatch(results, songName, artist)
                        // 下载歌词保存为 .lrc
                        if (lrcText.isNullOrBlank()) {
                            lrcText = withContext(Dispatchers.IO) { DirectApiService.getLyrics(best.id) }
                            if (!lrcText.isNullOrBlank()) {
                                try { lrcFile.writeText(lrcText!!) } catch (_: Exception) {}
                                saveCachedLyric(songId, lrcText!!)
                            }
                        }
                        // 下载封面保存为 .jpg
                        if (cover.isEmpty() && best.coverUrl.isNotEmpty()) {
                            cover = best.coverUrl
                            currentSong = currentSong?.copy(coverUrl = cover)
                            Glide.with(requireContext()).load(cover).placeholder(R.drawable.default_cover).into(ivCover)
                            Glide.with(requireContext()).load(cover).placeholder(R.drawable.default_cover).into(ivBgBlur)
                            // 异步下载封面到本地
                            launch(Dispatchers.IO) {
                                try {
                                    val client = okhttp3.OkHttpClient()
                                    val req = okhttp3.Request.Builder().url(best.coverUrl).build()
                                    val resp = client.newCall(req).execute()
                                    if (resp.isSuccessful) {
                                        coverFile.outputStream().use { out ->
                                            resp.body?.byteStream()?.use { it.copyTo(out) }
                                        }
                                    }
                                } catch (_: Exception) {}
                            }
                        }
                    }
                }
            } else {
                val coverJob = async(Dispatchers.IO) { if (cover.isEmpty()) DirectApiService.getCover(songId) else cover }
                val lrcJob = if (cached.isNullOrBlank()) async(Dispatchers.IO) { DirectApiService.getLyrics(songId) } else null
                cover = coverJob.await() ?: cover
                if (lrcJob != null) lrcText = lrcJob.await()
                if (cover.isNotEmpty() && cover != existingCover) {
                    currentSong = currentSong?.copy(coverUrl = cover)
                    Glide.with(requireContext()).load(cover).placeholder(R.drawable.default_cover).into(ivCover)
                    Glide.with(requireContext()).load(cover).placeholder(R.drawable.default_cover).into(ivBgBlur)
                }
                if (lrcText.isNullOrBlank() && cached.isNullOrBlank()) {
                    val searchKeyword = listOfNotNull(songName.ifBlank { null }, artist.ifBlank { null }).joinToString(" ")
                    val results = withContext(Dispatchers.IO) { DirectApiService.searchNetease(searchKeyword.ifEmpty { songName }) }
                    if (results.isNotEmpty()) {
                        val best = pickBestMatch(results, songName, artist)
                        lrcText = withContext(Dispatchers.IO) { DirectApiService.getLyrics(best.id) }
                        if (cover.isEmpty() && best.coverUrl.isNotEmpty()) {
                            cover = best.coverUrl
                            currentSong = currentSong?.copy(coverUrl = cover)
                            Glide.with(requireContext()).load(cover).placeholder(R.drawable.default_cover).into(ivCover)
                            Glide.with(requireContext()).load(cover).placeholder(R.drawable.default_cover).into(ivBgBlur)
                        }
                    }
                }
            }

            if (!lrcText.isNullOrBlank() && cached.isNullOrBlank()) {
                saveCachedLyric(songId, lrcText!!)
                lyricView.setLyricContent(lrcText)
            } else if (cached.isNullOrBlank()) {
                lyricView.setLyricContent(null)
            }
        }
    }

    private fun pickBestMatch(results: List<Song>, targetName: String, targetArtist: String): Song {
        if (results.size == 1) return results.first()
        val scored = results.map { song ->
            val nameSim = similarity(song.name, targetName)
            val artistSim = if (targetArtist.isNotEmpty()) similarity(song.artist, targetArtist) else 0f
            song to (nameSim * 0.6f + artistSim * 0.4f)
        }
        return scored.maxByOrNull { it.second }?.first ?: results.first()
    }

    private fun similarity(a: String, b: String): Float {
        if (a.isBlank() || b.isBlank()) return 0f
        val s = a.lowercase().replace(Regex("""\s+"""), "")
        val t = b.lowercase().replace(Regex("""\s+"""), "")
        if (s.contains(t) || t.contains(s)) return 1f
        val common = s.toSet().intersect(t.toSet()).size
        return common.toFloat() / maxOf(s.length, t.length)
    }

    private fun observePlayerState() {
        MusicPlayerService.onPositionChange = { pos ->
            if (!seekBar.isPressed) {
                seekBar.progress = if (MusicPlayerService.durationMs > 0)
                    (pos.toFloat() / MusicPlayerService.durationMs * seekBar.max).toInt() else 0
                tvCurrentTime.text = fmtTime(pos)
            }
            lyricView.setCurrentTimeMillis(pos.toLong())
        }
        MusicPlayerService.onDurationChange = { tvTotalTime.text = fmtTime(it) }
        MusicPlayerService.onStateChange = { isPlaying ->
            if (isPlaying) btnPlayPause.play() else btnPlayPause.pause()
            if (isPlaying) startCoverRotation() else pauseCoverRotation()
        }
        MusicPlayerService.onCompletion = {
            pauseCoverRotation()
            when (playMode) {
                0 -> playPrevNext(1)
                1 -> { currentSong?.let { loadAndPlay(it.id) } }
                2 -> playPrevNext(1)
            }
        }
        if (MusicPlayerService.durationMs > 0) tvTotalTime.text = fmtTime(MusicPlayerService.durationMs)
    }

    fun playPrevNext(direction: Int) {
        if (playlist.isEmpty()) return
        if (playlist.size == 1) { Toast.makeText(requireContext(), "只有一首歌曲", Toast.LENGTH_SHORT).show(); return }
        currentPlayIndex = when (playMode) {
            1 -> currentPlayIndex
            2 -> (0 until playlist.size).random()
            else -> (currentPlayIndex + direction + playlist.size) % playlist.size
        }
        val song = playlist[currentPlayIndex]
        currentSong = song
        displaySongInfo()
        loadAndPlay(song.id)
        loadAllInfo(song.id, song.name, song.coverUrl, song.source)
        savePlayState(requireContext())
        (requireActivity() as? MainActivity)?.refreshMiniPlayer()
    }

    private fun getCachedLyric(songId: String): String? {
        val prefs = requireContext().getSharedPreferences(PREFS_LYRIC, android.content.Context.MODE_PRIVATE)
        return prefs.getString(songId, null)
    }

    private fun saveCachedLyric(songId: String, lrc: String) {
        requireContext().getSharedPreferences(PREFS_LYRIC, android.content.Context.MODE_PRIVATE)
            .edit().putString(songId, lrc).apply()
    }

    private fun showLyricSearchDialog() {
        val song = currentSong ?: return
        val ctx = requireContext()
        val searchHint = if (song.artist.isNotEmpty() && song.artist != "未知歌手" && song.artist != "未知艺术家" && song.artist != "未知")
            "${song.name} ${song.artist}" else song.name
        val editText = EditText(ctx).apply {
            setText(searchHint)
            setTextColor(0xFFFFFFFF.toInt())
            hint = "输入歌曲名 歌手名搜索歌词"
            setHintTextColor(0x888877CC.toInt())
            setPadding(24, 24, 24, 24)
            textSize = 16f
        }
        val listView = android.widget.ListView(ctx).apply {
            setBackgroundColor(0xFF0F0B1E.toInt())
            divider = null
            visibility = View.GONE
        }
        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(editText)
            addView(listView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 500))
        }
        val dialog = androidx.appcompat.app.AlertDialog.Builder(ctx)
            .setTitle("查找歌词")
            .setView(layout)
            .setPositiveButton("搜索", null)
            .setNegativeButton("取消", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val keyword = editText.text.toString().trim()
                if (keyword.isEmpty()) return@setOnClickListener
                scope.launch {
                    val results = withContext(Dispatchers.IO) { DirectApiService.searchNetease(keyword) }
                    withContext(Dispatchers.Main) {
                        if (results.isNotEmpty()) {
                            listView.visibility = View.VISIBLE
                            val names = results.map { "${it.name} - ${it.artist}" }
                            listView.adapter = android.widget.ArrayAdapter(ctx, android.R.layout.simple_list_item_1, names)
                            listView.setOnItemClickListener { _, _, pos, _ ->
                                val selected = results[pos]
                                scope.launch {
                                    val lrc = withContext(Dispatchers.IO) { DirectApiService.getLyrics(selected.id) }
                                    withContext(Dispatchers.Main) {
                                        if (!lrc.isNullOrBlank()) {
                                            saveCachedLyric(song.id, lrc!!)
                                            lyricView.setLyricContent(lrc)
                                            Toast.makeText(ctx, "歌词已更新: ${selected.name}", Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(ctx, "未找到歌词", Toast.LENGTH_SHORT).show()
                                        }
                                        dialog.dismiss()
                                    }
                                }
                            }
                        } else {
                            Toast.makeText(ctx, "未找到相关歌曲", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
        dialog.show()
    }

    // ─── 定时关闭 ───────────────────────────────────────
    private fun showTimerDialog() {
        if (timerRunning) {
            // 正在计时：显示取消确认
            AlertDialog.Builder(requireContext())
                .setTitle("定时关闭")
                .setMessage("当前定时已开启，是否取消？")
                .setPositiveButton("取消定时") { _, _ -> cancelTimer() }
                .setNegativeButton("继续") { d, _ -> d.dismiss() }
                .show()
            return
        }
        val options = arrayOf("15 分钟后", "30 分钟后", "1 小时后", "当前歌曲播放完毕后")
        AlertDialog.Builder(requireContext())
            .setTitle("定时关闭")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> startTimer(15 * 60 * 1000L, "15 分钟")
                    1 -> startTimer(30 * 60 * 1000L, "30 分钟")
                    2 -> startTimer(60 * 60 * 1000L, "1 小时")
                    3 -> startTimer(-1L, "播完当前歌曲")
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun startTimer(durationMs: Long, label: String) {
        cancelTimer()
        if (durationMs == -1L) {
            // 播完当前歌曲
            timerRunning = true
            timerBtn?.setColorFilter(0xFFE94560.toInt(), android.graphics.PorterDuff.Mode.SRC_IN)
            Toast.makeText(requireContext(), "定时关闭：当前歌曲播完后停止", Toast.LENGTH_SHORT).show()
            // 监听播放完成
            MusicPlayerService.onCompletion = {
                pauseCoverRotation()
                MusicPlayerService.pause()
                timerRunning = false
                timerBtn?.clearColorFilter()
                Toast.makeText(requireContext(), "定时关闭：已停止播放", Toast.LENGTH_LONG).show()
                // 恢复默认 onCompletion
                MusicPlayerService.onCompletion = { playPrevNext(1) }
            }
            return
        }
        timer = object : CountDownTimer(durationMs, 1000L) {
            override fun onTick(remain: Long) {
                timerRunning = true
                val min = remain / 60000
                val sec = (remain % 60000) / 1000
                timerBtn?.setColorFilter(0xFFE94560.toInt(), android.graphics.PorterDuff.Mode.SRC_IN)
                timerBtn?.setImageAlpha((255 * (remain.toFloat() / durationMs)).toInt().coerceIn(80, 255))
            }
            override fun onFinish() {
                MusicPlayerService.pause()
                pauseCoverRotation()
                timerRunning = false
                timerBtn?.clearColorFilter()
                timerBtn?.setImageAlpha(255)
                Toast.makeText(requireContext(), "定时关闭：已停止播放", Toast.LENGTH_LONG).show()
            }
        }.start()
        Toast.makeText(requireContext(), "定时关闭：$label", Toast.LENGTH_SHORT).show()
    }

    private fun cancelTimer() {
        timer?.cancel()
        timer = null
        timerRunning = false
        timerBtn?.clearColorFilter()
        timerBtn?.setImageAlpha(255)
        // 恢复默认 onCompletion
        MusicPlayerService.onCompletion = {
            pauseCoverRotation()
            when (playMode) {
                0 -> playPrevNext(1)
                1 -> currentSong?.let { loadAndPlay(it.id) }
                2 -> playPrevNext(1)
            }
        }
    }

    // ─── 本地歌曲智能解析 ───────────────────────────────
    // 从文件名解析歌曲名和歌手名
    // 支持格式：歌手 - 歌曲名 / 歌曲名 - 歌手 / 歌手_歌曲名 等
    fun parseLocalSongName(fileName: String): Pair<String, String> {
        val nameNoExt = fileName.substringBeforeLast(".")
        // 去除常见垃圾信息
        val cleaned = nameNoExt
            .replace(Regex("""\s*[-–—]\s*"""), "-")
            .replace(Regex("""\[.*?\]|\(.*?\)|（.*?）|\{.*?\}|【.*?】"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        // 尝试 "歌手 - 歌曲名" 格式
        if (cleaned.contains("-")) {
            val parts = cleaned.split("-", limit = 2)
            if (parts.size == 2) {
                val a = parts[0].trim()
                val b = parts[1].trim()
                if (a.length in 1..20 && b.length in 1..50) {
                    return Pair(b, a)  // 歌曲名，歌手
                }
            }
        }
        // 尝试 "歌手_歌曲名"
        if (cleaned.contains("_")) {
            val parts = cleaned.split("_", limit = 2)
            if (parts.size == 2) {
                return Pair(parts[1].trim(), parts[0].trim())
            }
        }
        // 默认：整个文件名作为歌曲名，歌手为空
        return Pair(cleaned, "")
    }

    // ─── 本地歌曲自动匹配并保存歌词 ─────────────────────
    private fun ensureLocalLyric(song: Song) {
        if (song.source != "local" && !song.id.startsWith("/")) return
        val ctx = requireContext()
        val prefs = ctx.getSharedPreferences("lxc_music_settings", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("auto_lyric", true)) return

        val lyricDir = prefs.getString("lyric_dir", "")?.takeIf { it.isNotEmpty() }
            ?: android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MUSIC).absolutePath + "/XPlayer/Lyrics"
        val safeName = song.name.replace(Regex("""[\\/:*?"<>|]"""), "_")
        val lyricFile = java.io.File(lyricDir, "$safeName.lrc")
        if (lyricFile.exists()) {
            // 已有本地歌词，直接加载
            val cached = lyricFile.readText()
            lyricView.setLyricContent(cached)
            return
        }
        // 在线搜索歌词
        scope.launch {
            try {
                val searchKeyword = listOfNotNull(song.name.takeIf { it.isNotBlank() }, song.artist.takeIf { it.isNotBlank() }).joinToString(" ")
                val results = withContext(Dispatchers.IO) { DirectApiService.searchSongs(searchKeyword, "netease") }
                if (results.isNotEmpty()) {
                    val best = pickBestMatch(results, song.name, song.artist)
                    val lrc = withContext(Dispatchers.IO) { DirectApiService.getLyrics(best.id, best.source) }
                    if (!lrc.isNullOrBlank()) {
                        lyricFile.parentFile?.mkdirs()
                        lyricFile.writeText(lrc)
                        withContext(Dispatchers.Main) {
                            lyricView.setLyricContent(lrc)
                            Toast.makeText(ctx, "已自动匹配歌词并保存", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            } catch (e: Exception) { Log.e(TAG, "auto lyric error", e) }
        }
    }

    private fun fmtTime(ms: Int): String {
        val s = ms / 1000; return String.format("%02d:%02d", s / 60, s % 60)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        coverRotateAnim?.cancel()
        MusicPlayerService.onPositionChange = null
        MusicPlayerService.onDurationChange = null
        MusicPlayerService.onStateChange = null
        MusicPlayerService.onCompletion = null
        scope.cancel()
    }
}
