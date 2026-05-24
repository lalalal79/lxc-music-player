package com.lxc.musicplayer.fragments

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.RoundedCorners
import com.bumptech.glide.request.RequestOptions
import com.lxc.musicplayer.PlayerFragment
import com.lxc.musicplayer.R
import com.lxc.musicplayer.models.Song
import com.lxc.musicplayer.services.DirectApiService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

class HomeFragment : Fragment() {

    private lateinit var hotRecyclerView: RecyclerView
    private lateinit var hotAdapter: HotSongAdapter
    private val hotSongs = mutableListOf<Song>()

    private lateinit var recentRecyclerView: RecyclerView
    private lateinit var recentAdapter: RecentAdapter
    private val recentSongs = mutableListOf<Song>()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val view = inflater.inflate(R.layout.fragment_home, container, false)

        val titleView = view.findViewById<TextView>(R.id.tvTitle)
        titleView.text = "X播放器"

        // 最近播放 RecyclerView
        recentRecyclerView = view.findViewById(R.id.rvRecent)
        recentRecyclerView.layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.VERTICAL, false)
        recentAdapter = RecentAdapter(recentSongs) { song ->
            PlayerFragment.setPlaylist(recentSongs.toList(), recentSongs.indexOf(song), requireContext())
            navigateToPlayer(song)
        }
        recentRecyclerView.adapter = recentAdapter

        // 热歌榜横向 RecyclerView
        hotRecyclerView = view.findViewById(R.id.rvHotSongs)
        hotRecyclerView.layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        hotAdapter = HotSongAdapter(hotSongs) { song ->
            PlayerFragment.setPlaylist(hotSongs.toList(), hotSongs.indexOf(song), requireContext())
            navigateToPlayer(song)
        }
        hotRecyclerView.adapter = hotAdapter

        loadRecentSongs()
        loadHotSongs()

        view.findViewById<Button>(R.id.btnScan).setOnClickListener { scanLocalMusic() }
        view.findViewById<Button>(R.id.btnOnline).setOnClickListener { switchToTab(3) }
        view.findViewById<Button>(R.id.btnRandom).setOnClickListener { playRandomLocalSong() }

        // 设置按钮
        view.findViewById<android.widget.ImageButton>(R.id.btnSettings).setOnClickListener {
            startActivity(android.content.Intent(requireContext(), com.lxc.musicplayer.SettingsActivity::class.java))
        }

        return view
    }

    override fun onResume() {
        super.onResume()
        loadRecentSongs()
    }

    private fun loadRecentSongs() {
        try {
            val prefs = requireContext().getSharedPreferences("lxc_music_recent", Context.MODE_PRIVATE)
            val raw = prefs.getString("recent_list", "[]") ?: "[]"
            val arr = JSONArray(raw)
            recentSongs.clear()
            for (i in 0 until minOf(arr.length(), 15)) {
                val obj = arr.getJSONObject(i)
                recentSongs.add(Song(
                    id = obj.optString("id", ""),
                    name = obj.optString("name", ""),
                    artist = obj.optString("artist", ""),
                    album = obj.optString("album", ""),
                    coverUrl = obj.optString("coverUrl", ""),
                    duration = obj.optInt("duration", 0),
                    source = obj.optString("source", "netease")
                ))
            }
            recentAdapter.notifyDataSetChanged()
        } catch (e: Exception) { e.printStackTrace() }
    }

    private fun loadHotSongs() {
        GlobalScope.launch(Dispatchers.IO) {
            val songs = DirectApiService.loadHotSongs()
            withContext(Dispatchers.Main) {
                hotSongs.clear()
                if (songs.isNotEmpty()) hotSongs.addAll(songs)
                hotAdapter.notifyDataSetChanged()
            }
        }
    }

    private fun scanLocalMusic() {
        GlobalScope.launch(Dispatchers.IO) {
            val songs = scanLocalMp3Files()
            withContext(Dispatchers.Main) {
                Toast.makeText(requireContext(), "扫描到 ${songs.size} 首本地歌曲", Toast.LENGTH_SHORT).show()
                if (songs.isNotEmpty()) switchToTab(1)
            }
        }
    }

    private suspend fun scanLocalMp3Files(): List<Song> = withContext(Dispatchers.IO) {
        val songs = mutableListOf<Song>()
        val retriever = android.media.MediaMetadataRetriever()
        try {
            val root = java.io.File("/storage/emulated/0")
            val skipDirs = setOf("Android", "data", "obb", "Pictures", "DCIM", "Movies", "Notifications", "Ringtones", "Alarms", "Podcasts")
            root.walkTopDown()
                .maxDepth(8)
                .filter { it.isFile && it.extension.lowercase() == "mp3" && it.length() > 1024 * 100 }
                .forEach { file ->
                    try {
                        retriever.setDataSource(file.absolutePath)
                        val durationStr = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                        val duration = durationStr?.toLongOrNull() ?: 0L
                        if (duration < 60000) return@forEach
                        val name = file.nameWithoutExtension
                        val parts = name.split(Regex("[\\s]*[-–—][\\s]*"))
                        val artist = if (parts.size >= 2) parts[0].trim() else "未知艺术家"
                        val title = if (parts.size >= 2) parts.drop(1).joinToString(" - ").trim() else name.trim()
                        songs.add(Song(id = file.absolutePath, name = title, artist = artist, source = "local", duration = (duration / 1000).toInt()))
                    } catch (_: Exception) {}
                }
        } catch (e: Exception) { e.printStackTrace() }
        try { retriever.release() } catch (_: Exception) {}
        songs
    }

    private fun playRandomLocalSong() {
        GlobalScope.launch(Dispatchers.IO) {
            val songs = scanLocalMp3Files()
            withContext(Dispatchers.Main) {
                if (songs.isNotEmpty()) {
                    val song = songs.random()
                    PlayerFragment.setPlaylist(songs, songs.indexOf(song), requireContext())
                    navigateToPlayer(song)
                } else {
                    Toast.makeText(requireContext(), "没有找到本地音乐", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun navigateToPlayer(song: Song) {
        (requireActivity() as? com.lxc.musicplayer.MainActivity)?.showPlayer(
            song.id, song.name, song.artist, song.coverUrl, song.source
        )
    }

    private fun switchToTab(position: Int) {
        try {
            val activity = requireActivity()
            val viewPager = activity.findViewById<androidx.viewpager2.widget.ViewPager2>(R.id.viewPager)
            viewPager.currentItem = position
        } catch (e: Exception) { e.printStackTrace() }
    }
}

class HotSongAdapter(
    private val songs: List<Song>,
    private val onItemClick: (Song) -> Unit
) : RecyclerView.Adapter<HotSongAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvName: TextView = view.findViewById(R.id.tvSongName)
        val tvArtist: TextView = view.findViewById(R.id.tvArtist)
        val ivCover: android.widget.ImageView = view.findViewById(R.id.ivCover)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_hot_song, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val song = songs[position]
        holder.tvName.text = song.name
        holder.tvArtist.text = song.artist
        if (song.coverUrl.isNotEmpty()) {
            Glide.with(holder.itemView.context)
                .load(song.coverUrl)
                .apply(RequestOptions.bitmapTransform(RoundedCorners(8)))
                .placeholder(R.drawable.ic_music_note)
                .error(R.drawable.ic_music_note)
                .into(holder.ivCover)
        } else {
            holder.ivCover.setImageResource(R.drawable.ic_music_note)
        }
        holder.itemView.setOnClickListener { onItemClick(song) }
    }

    override fun getItemCount(): Int = songs.size
}

class RecentAdapter(
    private val songs: List<Song>,
    private val onItemClick: (Song) -> Unit
) : RecyclerView.Adapter<RecentAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvName: TextView = view.findViewById(R.id.tvSongName)
        val tvArtist: TextView = view.findViewById(R.id.tvArtist)
        val ivCover: android.widget.ImageView = view.findViewById(R.id.ivCover)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_recent_song, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val song = songs[position]
        holder.tvName.text = song.name
        holder.tvArtist.text = song.artist
        if (song.coverUrl.isNotEmpty()) {
            Glide.with(holder.itemView.context)
                .load(song.coverUrl)
                .apply(RequestOptions.bitmapTransform(RoundedCorners(8)))
                .placeholder(R.drawable.ic_music_note)
                .error(R.drawable.ic_music_note)
                .into(holder.ivCover)
        } else {
            holder.ivCover.setImageResource(R.drawable.ic_music_note)
        }
        holder.itemView.setOnClickListener { onItemClick(song) }
    }

    override fun getItemCount(): Int = songs.size
}
