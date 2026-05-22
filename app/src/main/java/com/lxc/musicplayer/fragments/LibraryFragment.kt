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
    try {
        val musicDir = java.io.File("/storage/emulated/0/Music")
        if (musicDir.exists() && musicDir.isDirectory) {
            musicDir.listFiles()?.forEach { file ->
                if (file.name.endsWith(".mp3", ignoreCase = true)) {
                    val name = file.nameWithoutExtension
                    val parts = name.split(" - ")
                    val songName = if (parts.size >= 2) parts.drop(1).joinToString(" - ") else name
                    val artist = if (parts.size >= 2) parts[0] else "未知"
                    songs.add(Song(id = file.absolutePath, name = songName, artist = artist, source = "local"))
                }
            }
        }
    } catch (e: Exception) { e.printStackTrace() }
    return songs
}
