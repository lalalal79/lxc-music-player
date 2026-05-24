package com.lxc.musicplayer.fragments

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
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

class SearchFragment : Fragment() {

    private lateinit var searchEditText: EditText
    private lateinit var searchButton: Button
    private lateinit var resultRecyclerView: RecyclerView
    private lateinit var searchContainer: LinearLayout
    private lateinit var tvTitle: TextView
    private lateinit var searchAdapter: SearchResultAdapter
    private lateinit var rvHistory: RecyclerView
    private lateinit var historyHeader: LinearLayout
    private lateinit var btnClearHistory: TextView
    private val searchResults = mutableListOf<Song>()
    private val searchHistory = mutableListOf<String>()
    private lateinit var historyAdapter: HistoryAdapter

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val view = inflater.inflate(R.layout.fragment_search, container, false)

        searchEditText = view.findViewById(R.id.etSearch)
        searchButton = view.findViewById(R.id.btnSearch)
        resultRecyclerView = view.findViewById(R.id.rvSearchResults)
        searchContainer = view.findViewById(R.id.searchContainer)
        tvTitle = view.findViewById(R.id.tvTitle)
        rvHistory = view.findViewById(R.id.rvHistory)
        historyHeader = view.findViewById(R.id.historyHeader)
        btnClearHistory = view.findViewById(R.id.btnClearHistory)

        resultRecyclerView.layoutManager = LinearLayoutManager(requireContext())
        searchAdapter = SearchResultAdapter(searchResults, { song ->
            PlayerFragment.setPlaylist(searchResults.toList(), searchResults.indexOf(song), requireContext())
            playSong(song)
        }, { song ->
            downloadSong(song)
        })
        resultRecyclerView.adapter = searchAdapter

        rvHistory.layoutManager = LinearLayoutManager(requireContext())
        historyAdapter = HistoryAdapter(searchHistory) { keyword ->
            searchEditText.setText(keyword)
            performSearch(keyword)
        }
        rvHistory.adapter = historyAdapter

        btnClearHistory.setOnClickListener {
            searchHistory.clear()
            saveHistory()
            refreshHistoryVisibility()
        }

        loadHistory()
        refreshHistoryVisibility()

        searchEditText.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus && searchHistory.isNotEmpty() && resultRecyclerView.visibility != View.VISIBLE) {
                historyHeader.visibility = View.VISIBLE
                rvHistory.visibility = View.VISIBLE
            }
        }

        searchButton.setOnClickListener {
            val keyword = searchEditText.text.toString().trim()
            if (keyword.isNotEmpty()) performSearch(keyword)
            else Toast.makeText(requireContext(), "请输入搜索关键词", Toast.LENGTH_SHORT).show()
        }

        return view
    }

    override fun onResume() {
        super.onResume()
        loadHistory()
        refreshHistoryVisibility()
    }

    private fun loadHistory() {
        val prefs = requireContext().getSharedPreferences("lxc_search_history", Context.MODE_PRIVATE)
        val raw = prefs.getString("history", "[]") ?: "[]"
        try {
            searchHistory.clear()
            val arr = org.json.JSONArray(raw)
            for (i in 0 until minOf(arr.length(), 15)) {
                searchHistory.add(arr.getString(i))
            }
            historyAdapter.notifyDataSetChanged()
        } catch (_: Exception) {}
    }

    private fun saveHistory() {
        val prefs = requireContext().getSharedPreferences("lxc_search_history", Context.MODE_PRIVATE)
        val arr = org.json.JSONArray()
        for (s in searchHistory) arr.put(s)
        prefs.edit().putString("history", arr.toString()).apply()
        historyAdapter.notifyDataSetChanged()
    }

    private fun addHistory(keyword: String) {
        searchHistory.removeAll { it.equals(keyword, ignoreCase = true) }
        searchHistory.add(0, keyword)
        if (searchHistory.size > 15) searchHistory.removeAt(searchHistory.size - 1)
        saveHistory()
    }

    private fun refreshHistoryVisibility() {
        val show = searchHistory.isNotEmpty() && resultRecyclerView.visibility != View.VISIBLE
        historyHeader.visibility = if (show) View.VISIBLE else View.GONE
        rvHistory.visibility = if (show) View.VISIBLE else View.GONE
    }

    private fun performSearch(keyword: String) {
        searchButton.isEnabled = false
        searchButton.text = "搜索中..."
        addHistory(keyword)
        historyHeader.visibility = View.GONE
        rvHistory.visibility = View.GONE

        GlobalScope.launch(Dispatchers.IO) {
            val results = DirectApiService.searchNetease(keyword)
            withContext(Dispatchers.Main) {
                searchButton.isEnabled = true
                searchButton.text = "搜索"
                if (results.isNotEmpty()) {
                    searchResults.clear()
                    searchResults.addAll(results)
                    searchAdapter.notifyDataSetChanged()
                    // 有结果：搜索栏置顶，列表显示
                    val lp = searchContainer.layoutParams as FrameLayout.LayoutParams
                    lp.gravity = android.view.Gravity.TOP
                    searchContainer.layoutParams = lp
                    tvTitle.visibility = View.GONE
                    resultRecyclerView.visibility = View.VISIBLE
                } else {
                    Toast.makeText(requireContext(), "未找到相关歌曲", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun downloadSong(song: Song) {
        GlobalScope.launch(Dispatchers.IO) {
            try {
                val url = DirectApiService.getSongUrl(song.id)
                if (url.isNullOrEmpty()) {
                    withContext(Dispatchers.Main) { Toast.makeText(requireContext(), "获取下载链接失败", Toast.LENGTH_SHORT).show() }
                    return@launch
                }
                withContext(Dispatchers.Main) { Toast.makeText(requireContext(), "正在下载 ${song.name}...", Toast.LENGTH_SHORT).show() }
                val fileName = "${song.artist} - ${song.name}.mp3"
                    .replace(Regex("""[\\/:*?"<>|]"""), "_")
                val dir = java.io.File("/storage/emulated/0/Music")
                val file = java.io.File(dir, fileName)
                val ok = DirectApiService.downloadSong(url, file.absolutePath)
                withContext(Dispatchers.Main) {
                    Toast.makeText(requireContext(), if (ok) "下载完成: $fileName" else "下载失败", Toast.LENGTH_SHORT).show()
                    if (ok) searchAdapter.notifyDataSetChanged()
                }
            } catch (e: Exception) {
                Log.e("SearchFragment", "download error", e)
                withContext(Dispatchers.Main) { Toast.makeText(requireContext(), "下载失败", Toast.LENGTH_SHORT).show() }
            }
        }
    }

    private fun isSongDownloaded(song: Song): Boolean {
        val fileName = "${song.artist} - ${song.name}.mp3"
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
        return java.io.File("/storage/emulated/0/Music", fileName).exists()
    }

    private fun playSong(song: Song) {
        (requireActivity() as? com.lxc.musicplayer.MainActivity)?.showPlayer(
            song.id, song.name, song.artist, song.coverUrl, song.source
        )
    }
}

class SearchResultAdapter(
    private val songs: List<Song>,
    private val onItemClick: (Song) -> Unit,
    private val onDownloadClick: (Song) -> Unit
) : RecyclerView.Adapter<SearchResultAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvName: TextView = view.findViewById(R.id.tvSongName)
        val tvArtist: TextView = view.findViewById(R.id.tvArtist)
        val ivCover: ImageView = view.findViewById(R.id.ivCover)
        val btnDownload: ImageView = view.findViewById(R.id.btnDownload)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_search_result, parent, false)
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

        // 检查是否已下载，已下载则隐藏下载按钮
        val fileName = "${song.artist} - ${song.name}.mp3"
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
        val downloaded = java.io.File("/storage/emulated/0/Music", fileName).exists()
        holder.btnDownload.visibility = if (downloaded) View.GONE else View.VISIBLE
        holder.btnDownload.setOnClickListener { onDownloadClick(song) }
    }

    override fun getItemCount(): Int = songs.size
}

class HistoryAdapter(
    private val items: List<String>,
    private val onItemClick: (String) -> Unit
) : RecyclerView.Adapter<HistoryAdapter.VH>() {

    inner class VH(val tv: TextView) : RecyclerView.ViewHolder(tv)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val tv = TextView(parent.context).apply {
            layoutParams = RecyclerView.LayoutParams(
                RecyclerView.LayoutParams.MATCH_PARENT,
                RecyclerView.LayoutParams.WRAP_CONTENT
            )
            setPadding(8, 10, 8, 10)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setTextColor(0xFF8899BB.toInt())
            textSize = 13f
            background = parent.context.getDrawable(R.drawable.bg_card_rounded)
            val lp = layoutParams as RecyclerView.LayoutParams
            lp.bottomMargin = 6
        }
        return VH(tv)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.tv.text = items[position]
        holder.tv.setOnClickListener { onItemClick(items[position]) }
    }

    override fun getItemCount(): Int = items.size
}
