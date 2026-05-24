package com.lxc.musicplayer.fragments

import android.content.Context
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
import org.json.JSONArray

class FavoritesFragment : Fragment() {

    private lateinit var recyclerView: RecyclerView
    private lateinit var adapter: FavoritesAdapter
    private val favorites = mutableListOf<Song>()

    companion object {
        const val PREFS_NAME = "lxc_music_favorites"
        const val KEY_FAVORITES = "favorites_list"
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val view = inflater.inflate(R.layout.fragment_favorites, container, false)

        recyclerView = view.findViewById(R.id.rvFavorites)
        recyclerView.layoutManager = LinearLayoutManager(requireContext())
        adapter = FavoritesAdapter(favorites, { song ->
            PlayerFragment.setPlaylist(favorites.toList(), favorites.indexOf(song), requireContext())
            playSong(song)
        }, { song ->
            removeFavorite(song)
        })
        recyclerView.adapter = adapter

        loadFavorites()

        return view
    }

    override fun onResume() {
        super.onResume()
        loadFavorites()
    }

    private fun loadFavorites() {
        val prefs = requireContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_FAVORITES, "[]") ?: "[]"
        try {
            val arr = JSONArray(raw)
            favorites.clear()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                favorites.add(Song(
                    id = obj.optString("id", ""),
                    name = obj.optString("name", ""),
                    artist = obj.optString("artist", ""),
                    album = obj.optString("album", ""),
                    coverUrl = obj.optString("coverUrl", ""),
                    duration = obj.optInt("duration", 0),
                    source = obj.optString("source", "netease")
                ))
            }
            adapter.notifyDataSetChanged()
        } catch (e: Exception) { e.printStackTrace() }
    }

    private fun saveFavorites() {
        val prefs = requireContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val arr = JSONArray()
        favorites.forEach { song ->
            arr.put(org.json.JSONObject().apply {
                put("id", song.id); put("name", song.name); put("artist", song.artist)
                put("album", song.album); put("coverUrl", song.coverUrl)
                put("duration", song.duration); put("source", song.source)
            })
        }
        prefs.edit().putString(KEY_FAVORITES, arr.toString()).apply()
    }

    private fun removeFavorite(song: Song) {
        favorites.removeAll { it.id == song.id }
        saveFavorites()
        adapter.notifyDataSetChanged()
        Toast.makeText(requireContext(), "已取消收藏: ${song.name}", Toast.LENGTH_SHORT).show()
    }

    private fun playSong(song: Song) {
        (requireActivity() as? com.lxc.musicplayer.MainActivity)?.showPlayer(
            song.id, song.name, song.artist, song.coverUrl, song.source
        )
    }
}

class FavoritesAdapter(
    private val songs: List<Song>,
    private val onItemClick: (Song) -> Unit,
    private val onRemoveClick: (Song) -> Unit
) : RecyclerView.Adapter<FavoritesAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvName: TextView = view.findViewById(R.id.tvSongName)
        val tvArtist: TextView = view.findViewById(R.id.tvArtist)
        val ivCover: ImageView = view.findViewById(R.id.ivCover)
        val btnRemove: TextView = view.findViewById(R.id.btnRemoveFavorite)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_favorite, parent, false)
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
        holder.btnRemove.setOnClickListener { onRemoveClick(song) }
    }

    override fun getItemCount(): Int = songs.size
}
