package com.lxc.musicplayer

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.lxc.musicplayer.models.LyricLine
import com.lxc.musicplayer.models.LyricParser
import com.lxc.musicplayer.models.Song
import com.lxc.musicplayer.services.DirectApiService
import com.lxc.musicplayer.services.MusicPlayerService
import kotlinx.coroutines.*

class PlayerFragment : Fragment() {

    companion object {
        private const val TAG = "PlayerFragment"
        private const val PREFS_RECENT = "lxc_music_recent"
        private const val KEY_RECENT = "recent_list"
        private const val PREFS_PLAY = "lxc_play_state"
        private const val KEY_PLAYLIST = "playlist_json"
        private const val KEY_PLAY_INDEX = "play_index"
        private const val KEY_PLAY_MODE = "play_mode"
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
                val gson = Gson()
                prefs.edit()
                    .putString(KEY_PLAYLIST, gson.toJson(playlist.map { it.toJson() }))
                    .putInt(KEY_PLAY_INDEX, currentPlayIndex)
                    .putInt(KEY_PLAY_MODE, playMode)
                    .apply()
            } catch (e: Exception) { Log.e(TAG, "savePlayState error", e) }
        }

        fun restorePlayState(context: Context) {
            val prefs = context.getSharedPreferences(PREFS_PLAY, Context.MODE_PRIVATE)
            val gson = Gson()
            val json = prefs.getString(KEY_PLAYLIST, null) ?: return
            try {
                val type = object : TypeToken<List<Map<String, Any?>>>() {}.type
                val list: List<Map<String, Any?>> = gson.fromJson(json, type)
                playlist.clear()
                list.forEach { map ->
                    playlist.add(Song(
                        id = map["id"]?.toString() ?: "",
                        name = map["name"]?.toString() ?: "",
                        artist = map["artist"]?.toString() ?: "",
                        album = map["album"]?.toString() ?: "",
                        coverUrl = map["coverUrl"]?.toString() ?: "",
                        duration = (map["duration"] as? Number)?.toInt() ?: 0,
                        source = map["source"]?.toString() ?: "netease"
                    ))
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

        fun isFavorite(songId: String, context: Context): Boolean {
            return try {
                val prefs = context.getSharedPreferences("lxc_music_favorites", Context.MODE_PRIVATE)
                val json = prefs.getString("favorites_list", "[]") ?: "[]"
                val type = object : TypeToken<List<Map<String, Any?>>>() {}.type
                val list: List<Map<String, Any?>> = Gson().fromJson(json, type)
                list.any { it["id"]?.toString() == songId }
            } catch (_: Exception) { false }
        }

        fun toggleFavorite(song: Song, context: Context): Boolean {
            val prefs = context.getSharedPreferences("lxc_music_favorites", Context.MODE_PRIVATE)
            val json = prefs.getString("favorites_list", "[]") ?: "[]"
            val gson = Gson()
            val type = object : TypeToken<MutableList<Map<String, Any?>>>() {}.type
            val list: MutableList<Map<String, Any?>> = try { gson.fromJson(json, type) } catch (_: Exception) { mutableListOf() }
            val existing = list.indexOfFirst { it["id"]?.toString() == song.id }
            if (existing >= 0) { list.removeAt(existing); prefs.edit().putString("favorites_list", gson.toJson(list)).apply(); return false }
            else { list.add(song.toJson()); prefs.edit().putString("favorites_list", gson.toJson(list)).apply(); return true }
        }

        fun saveRecentSong(context: Context, song: Song) {
            try {
                val prefs = context.getSharedPreferences(PREFS_RECENT, Context.MODE_PRIVATE)
                val gson = Gson()
                val json = prefs.getString(KEY_RECENT, "[]") ?: "[]"
                val type = object : TypeToken<List<Map<String, Any?>>>() {}.type
                val rawList: List<Map<String, Any?>> = gson.fromJson(json, type)
                val list = rawList.toMutableList()
                list.removeAll { it["id"]?.toString() == song.id }
                list.add(0, song.toJson())
                if (list.size > MAX_RECENT) list.subList(MAX_RECENT, list.size).clear()
                prefs.edit().putString(KEY_RECENT, gson.toJson(list)).apply()
            } catch (e: Exception) { Log.e(TAG, "saveRecentSong error", e) }
        }
    }

    private lateinit var ivCover: ImageView
    private lateinit var tvSongName: TextView
    private lateinit var tvArtist: TextView
    private lateinit var seekBar: SeekBar
    private lateinit var tvCurrentTime: TextView
    private lateinit var tvTotalTime: TextView
    private lateinit var rvLyrics: RecyclerView

    private var currentSong: Song? = null
    private var lyricLines: List<LyricLine> = emptyList()
    private var currentLyricIndex = -1

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var lyricHandler: Handler? = null
    private var lyricRunnable: Runnable? = null
    private lateinit var lyricsAdapter: LyricsAdapter

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val view = inflater.inflate(R.layout.activity_player, container, false)

        ivCover = view.findViewById(R.id.ivCover)
        tvSongName = view.findViewById(R.id.tvSongName)
        tvArtist = view.findViewById(R.id.tvArtist)
        seekBar = view.findViewById(R.id.seekBar)
        tvCurrentTime = view.findViewById(R.id.tvCurrentTime)
        tvTotalTime = view.findViewById(R.id.tvTotalTime)
        rvLyrics = view.findViewById(R.id.rvLyrics)

        view.findViewById<ImageButton>(R.id.btnBack).setOnClickListener {
            (requireActivity() as? MainActivity)?.hidePlayer()
        }

        view.findViewById<ImageButton>(R.id.btnSearchLyric).setOnClickListener {
            showLyricSearchDialog()
        }

        lyricsAdapter = LyricsAdapter()
        rvLyrics.layoutManager = LinearLayoutManager(requireContext())
        rvLyrics.adapter = lyricsAdapter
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

        // 通知 MainActivity 刷新 mini player
        (requireActivity() as? MainActivity)?.refreshMiniPlayer()

        return view
    }

    private fun displaySongInfo() {
        val s = currentSong ?: return
        tvSongName.text = s.name
        tvArtist.text = s.artist
        if (s.coverUrl.isNotEmpty()) {
            Glide.with(requireContext()).load(s.coverUrl).placeholder(R.drawable.default_cover).error(R.drawable.default_cover).into(ivCover)
        } else {
            ivCover.setImageResource(R.drawable.default_cover)
        }
    }

    private fun loadAndPlay(songId: String) {
        val s = currentSong
        scope.launch {
            try {
                val url = if (songId.startsWith("/")) songId
                else withContext(Dispatchers.IO) { DirectApiService.getSongUrl(songId) }
                if (!url.isNullOrEmpty()) {
                    MusicPlayerService.playUrl(url, s?.name ?: "", s?.artist ?: "", s?.coverUrl ?: "", s?.id ?: "")
                } else {
                    Toast.makeText(requireContext(), "获取播放链接失败", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) { Log.e(TAG, "loadAndPlay error", e) }
        }
    }

    private fun loadAllInfo(songId: String, songName: String, existingCover: String, source: String) {
        scope.launch {
            var cover = existingCover
            var lrcText: String? = null
            val isLocal = source == "local" || songId.startsWith("/")

            if (isLocal) {
                val searchKeyword = songName.replace(Regex("""[-–—].*"""), "").trim().ifEmpty { songName }
                val results = withContext(Dispatchers.IO) { DirectApiService.searchNetease(searchKeyword) }
                if (results.isNotEmpty()) {
                    val best = results.first()
                    lrcText = withContext(Dispatchers.IO) { DirectApiService.getLyrics(best.id) }
                    if (cover.isEmpty() && best.coverUrl.isNotEmpty()) {
                        cover = best.coverUrl
                        currentSong = currentSong?.copy(coverUrl = cover)
                        Glide.with(requireContext()).load(cover).placeholder(R.drawable.default_cover).into(ivCover)
                    }
                }
            } else {
                val coverJob = async(Dispatchers.IO) { if (cover.isEmpty()) DirectApiService.getCover(songId) else cover }
                val lrcJob = async(Dispatchers.IO) { DirectApiService.getLyrics(songId) }
                cover = coverJob.await() ?: cover
                lrcText = lrcJob.await()
                if (cover.isNotEmpty() && cover != existingCover) {
                    currentSong = currentSong?.copy(coverUrl = cover)
                    Glide.with(requireContext()).load(cover).placeholder(R.drawable.default_cover).into(ivCover)
                }
                if (lrcText.isNullOrBlank()) {
                    val results = withContext(Dispatchers.IO) { DirectApiService.searchNetease(songName) }
                    if (results.isNotEmpty()) {
                        lrcText = withContext(Dispatchers.IO) { DirectApiService.getLyrics(results.first().id) }
                        if (cover.isEmpty() && results.first().coverUrl.isNotEmpty()) {
                            cover = results.first().coverUrl
                            currentSong = currentSong?.copy(coverUrl = cover)
                            Glide.with(requireContext()).load(cover).placeholder(R.drawable.default_cover).into(ivCover)
                        }
                    }
                }
            }

            lyricLines = LyricParser.parse(lrcText ?: "")
            lyricsAdapter.updateLyrics(lyricLines)
            rvLyrics.viewTreeObserver.addOnGlobalLayoutListener(object : android.view.ViewTreeObserver.OnGlobalLayoutListener {
                override fun onGlobalLayout() {
                    rvLyrics.viewTreeObserver.removeOnGlobalLayoutListener(this)
                    applyLyricAlpha()
                }
            })
        }
    }

    private fun observePlayerState() {
        MusicPlayerService.onPositionChange = { pos ->
            if (!seekBar.isPressed) {
                seekBar.progress = if (MusicPlayerService.durationMs > 0) (pos.toFloat() / MusicPlayerService.durationMs * seekBar.max).toInt() else 0
                tvCurrentTime.text = fmtTime(pos)
            }
        }
        MusicPlayerService.onDurationChange = { tvTotalTime.text = fmtTime(it) }
        MusicPlayerService.onCompletion = {
            when (playMode) {
                0 -> playPrevNext(1)
                1 -> { currentSong?.let { loadAndPlay(it.id) } }
                2 -> playPrevNext(1)
            }
        }
        if (MusicPlayerService.durationMs > 0) tvTotalTime.text = fmtTime(MusicPlayerService.durationMs)
        startLyricPolling()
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
        // 通知 MainActivity 刷新 mini player
        (requireActivity() as? MainActivity)?.refreshMiniPlayer()
    }

    private fun startLyricPolling() {
        lyricHandler = Handler(Looper.getMainLooper())
        lyricRunnable = Runnable {
            updateCurrentLyric()
            lyricHandler?.postDelayed(lyricRunnable!!, 300)
        }
        lyricHandler?.post(lyricRunnable ?: Runnable { })
    }

    private fun updateCurrentLyric() {
        if (lyricLines.isEmpty()) return
        if (rvLyrics.height <= 0) return

        val pos = MusicPlayerService.positionMs
        var idx = -1
        for (i in lyricLines.indices) { if (pos >= lyricLines[i].time) idx = i else break }
        if (idx != currentLyricIndex && idx >= 0) {
            currentLyricIndex = idx
            lyricsAdapter.setCurrentIndex(currentLyricIndex)
            val offset = rvLyrics.height / 2
            (rvLyrics.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(currentLyricIndex, offset)
            rvLyrics.post { applyLyricAlpha() }
        }
        applyLyricAlpha()
    }

    private fun applyLyricAlpha() {
        val fadeTop = (rvLyrics.height * 0.35f).toInt()
        val fadeBottom = (rvLyrics.height * 0.35f).toInt()
        for (i in 0 until rvLyrics.childCount) {
            val child = rvLyrics.getChildAt(i) ?: continue
            val cy = (child.top + child.bottom) / 2f
            val rvH = rvLyrics.height.toFloat()
            val alpha = when {
                cy < fadeTop -> (cy / fadeTop).coerceIn(0f, 1f)
                cy > rvH - fadeBottom -> ((rvH - cy) / fadeBottom).coerceIn(0f, 1f)
                else -> 1f
            }
            child.alpha = alpha
        }
    }

    private fun showLyricSearchDialog() {
        val song = currentSong ?: return
        val ctx = requireContext()
        val editText = EditText(ctx).apply {
            setText(song.name)
            setTextColor(0xFFFFFFFF.toInt())
            hint = "输入歌曲名搜索歌词"
            setHintTextColor(0x886699BB.toInt())
            setPadding(24, 24, 24, 24)
            textSize = 16f
        }
        val listView = android.widget.ListView(ctx).apply {
            setBackgroundColor(0xFF0D1B2A.toInt())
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
                                            lyricLines = LyricParser.parse(lrc)
                                            lyricsAdapter.updateLyrics(lyricLines)
                                            rvLyrics.viewTreeObserver.addOnGlobalLayoutListener(object : android.view.ViewTreeObserver.OnGlobalLayoutListener {
                                                override fun onGlobalLayout() {
                                                    rvLyrics.viewTreeObserver.removeOnGlobalLayoutListener(this)
                                                    applyLyricAlpha()
                                                }
                                            })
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

    private fun fmtTime(ms: Int): String {
        val s = ms / 1000; return String.format("%02d:%02d", s / 60, s % 60)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        lyricHandler?.removeCallbacksAndMessages(null)
        lyricRunnable = null
        MusicPlayerService.onPositionChange = null
        MusicPlayerService.onDurationChange = null
        MusicPlayerService.onCompletion = null
        scope.cancel()
    }

    inner class LyricsAdapter : RecyclerView.Adapter<LyricsAdapter.VH>() {
        private var lyrics = listOf<LyricLine>()
        private var curIdx = -1
        fun updateLyrics(l: List<LyricLine>) { lyrics = l; curIdx = -1; notifyDataSetChanged() }
        fun setCurrentIndex(i: Int) { val old = curIdx; curIdx = i; if (old in 0 until itemCount) notifyItemChanged(old); if (curIdx in 0 until itemCount) notifyItemChanged(curIdx) }
        override fun getItemCount() = lyrics.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val tv = TextView(parent.context).apply {
                layoutParams = ViewGroup.MarginLayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                gravity = android.view.Gravity.CENTER; setPadding(24, 8, 24, 8); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            }; return VH(tv)
        }
        override fun onBindViewHolder(h: VH, pos: Int) {
            val line = lyrics[pos]; h.tv.text = line.text
            if (pos == curIdx) { h.tv.setTextColor(0xFF4DA8F0.toInt()); h.tv.textSize = 20f }
            else { h.tv.setTextColor(0x88FFFFFF.toInt()); h.tv.textSize = 13f }
        }
        inner class VH(val tv: TextView) : RecyclerView.ViewHolder(tv)
    }
}
