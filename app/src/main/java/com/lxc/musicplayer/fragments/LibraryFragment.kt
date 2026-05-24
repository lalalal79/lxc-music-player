package com.lxc.musicplayer.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LibraryFragment : Fragment() {

    private lateinit var recyclerView: RecyclerView
    private lateinit var adapter: LibraryAdapter
    private val localSongs = mutableListOf<Song>()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val view = inflater.inflate(R.layout.fragment_library, container, false)

        recyclerView = view.findViewById(R.id.rvLibrary)
        recyclerView.layoutManager = LinearLayoutManager(requireContext())
        adapter = LibraryAdapter(localSongs) { song ->
            PlayerFragment.setPlaylist(localSongs.toList(), localSongs.indexOf(song), requireContext())
            playSong(song)
        }
        recyclerView.adapter = adapter

        loadLocalMusic()

        return view
    }

    override fun onResume() {
        super.onResume()
        loadLocalMusic()
    }

    private fun loadLocalMusic() {
        GlobalScope.launch(Dispatchers.IO) {
            val songs = scanLocalMp3Files()
            withContext(Dispatchers.Main) {
                localSongs.clear()
                localSongs.addAll(songs)
                adapter.notifyDataSetChanged()
                if (songs.isEmpty()) {
                    Toast.makeText(requireContext(), "本地无音乐文件\n请将 mp3 文件放入 /storage/emulated/0/Music/", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun playSong(song: Song) {
        (requireActivity() as? com.lxc.musicplayer.MainActivity)?.showPlayer(
            song.id, song.name, song.artist, song.coverUrl, song.source
        )
    }
}

class LibraryAdapter(
    private val songs: List<Song>,
    private val onItemClick: (Song) -> Unit
) : RecyclerView.Adapter<LibraryAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvName: TextView = view.findViewById(R.id.tvSongName)
        val tvArtist: TextView = view.findViewById(R.id.tvArtist)
        val ivCover: ImageView = view.findViewById(R.id.ivCover)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_library_song, parent, false)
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

private fun scanLocalMp3Files(): List<Song> {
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
                    val (songName, artist) = parseLocalFileName(file.name)
                    songs.add(Song(id = file.absolutePath, name = songName, artist = artist, source = "local", duration = (duration / 1000).toInt()))
                } catch (_: Exception) {}
            }
    } catch (e: Exception) { e.printStackTrace() }
    try { retriever.release() } catch (_: Exception) {}
    return songs
}

// 智能解析本地文件名：支持 "歌手 - 歌曲名" / "歌曲名 - 歌手" / "歌手_歌曲名"
private fun parseLocalFileName(fileName: String): Pair<String, String> {
    val nameNoExt = fileName.substringBeforeLast(".")
    val cleaned = nameNoExt
        .replace(Regex("""\[.*?\]|\(.*?\)|（.*?）|\{.*?\}|【.*?】"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()
    // 尝试 "歌手 - 歌曲名"
    if (cleaned.contains("-")) {
        val parts = cleaned.split("-", limit = 2)
        if (parts.size == 2) {
            val a = parts[0].trim()
            val b = parts[1].trim()
            if (a.length in 1..20 && b.length in 1..50) {
                return Pair(b, a) // 歌曲名，歌手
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
    return Pair(cleaned, "")
}
