package com.lxc.musicplayer

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.media.MediaPlayer
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.viewpager2.widget.ViewPager2
import com.bumptech.glide.Glide
import com.lxc.musicplayer.adapters.MainPagerAdapter
import com.lxc.musicplayer.fragments.*
import com.lxc.musicplayer.services.DirectApiService
import com.lxc.musicplayer.services.MusicPlayerService
import com.google.android.material.bottomnavigation.BottomNavigationView
import kotlinx.coroutines.*

class MainActivity : AppCompatActivity() {
    private lateinit var viewPager: ViewPager2
    private lateinit var bottomNav: BottomNavigationView
    private lateinit var playerContainer: FrameLayout
    private lateinit var miniPlayer: LinearLayout
    private lateinit var ivMiniCover: ImageView
    private lateinit var tvMiniName: TextView
    private lateinit var tvMiniArtist: TextView
    private lateinit var btnMiniPlay: ImageButton
    private lateinit var btnMiniPrev: ImageButton
    private lateinit var btnMiniNext: ImageButton
    private lateinit var btnMiniMode: ImageButton
    private lateinit var btnMiniFavorite: ImageButton

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var playerFragment: PlayerFragment? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        viewPager = findViewById(R.id.viewPager)
        bottomNav = findViewById(R.id.bottomNav)
        playerContainer = findViewById(R.id.playerContainer)
        miniPlayer = findViewById(R.id.miniPlayer)
        ivMiniCover = findViewById(R.id.ivMiniCover)
        tvMiniName = findViewById(R.id.tvMiniSongName)
        tvMiniArtist = findViewById(R.id.tvMiniArtist)
        btnMiniPlay = findViewById(R.id.btnMiniPlayPause)
        btnMiniPrev = findViewById(R.id.btnMiniPrev)
        btnMiniNext = findViewById(R.id.btnMiniNext)
        btnMiniMode = findViewById(R.id.btnMiniMode)
        btnMiniFavorite = findViewById(R.id.btnMiniFavorite)

        val adapter = MainPagerAdapter(supportFragmentManager, lifecycle)
        adapter.addFragment(HomeFragment(), "首页")
        adapter.addFragment(LibraryFragment(), "音乐库")
        adapter.addFragment(FavoritesFragment(), "收藏")
        adapter.addFragment(SearchFragment(), "搜索")
        viewPager.adapter = adapter
        viewPager.isUserInputEnabled = false

        bottomNav.setOnItemSelectedListener { item ->
            hidePlayer()
            when (item.itemId) {
                R.id.nav_home -> viewPager.currentItem = 0
                R.id.nav_library -> viewPager.currentItem = 1
                R.id.nav_favorites -> viewPager.currentItem = 2
                R.id.nav_search -> viewPager.currentItem = 3
            }
            true
        }

        viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                bottomNav.menu.getItem(position).isChecked = true
            }
        })

        PlayerFragment.restorePlayState(this)
        setupMiniPlayer()
        playStartupSound()

        val targetTab = intent.getIntExtra("nav_tab", -1)
        if (targetTab in 0..3) viewPager.currentItem = targetTab
    }

    override fun onResume() {
        super.onResume()
        // 从外部返回时重新抢占回调
        MusicPlayerService.onStateChange = { playing ->
            runOnUiThread { btnMiniPlay.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play) }
        }
        MusicPlayerService.onSongInfoChange = { name, artist, cover ->
            runOnUiThread {
                tvMiniName.text = name
                tvMiniArtist.text = artist
                if (cover.isNotEmpty()) Glide.with(this@MainActivity).load(cover).placeholder(R.drawable.default_cover).into(ivMiniCover)
                else ivMiniCover.setImageResource(R.drawable.default_cover)
            }
        }
        refreshMiniPlayer()
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    // ====== 播放页 Fragment 管理 ======

    fun showPlayer(songId: String, songName: String, songArtist: String, songCover: String, songSource: String) {
        // 先展示 mini player，确保 playerContainer 的空间计算正确（不会被后来出现的 mini player 挤矮）
        miniPlayer.visibility = View.VISIBLE
        val frag = PlayerFragment.newInstance(songId, songName, songArtist, songCover, songSource)
        playerFragment = frag
        viewPager.visibility = View.GONE
        playerContainer.visibility = View.VISIBLE
        playerContainer.removeAllViews()
        supportFragmentManager.beginTransaction()
            .replace(R.id.playerContainer, frag)
            .commitNow()
    }

    fun hidePlayer() {
        playerFragment?.let {
            supportFragmentManager.beginTransaction().remove(it).commitNowAllowingStateLoss()
        }
        playerFragment = null
        playerContainer.visibility = View.GONE
        viewPager.visibility = View.VISIBLE
        refreshMiniPlayer()
    }

    // ====== Mini Player ======

    internal fun refreshMiniPlayer() {
        if (MusicPlayerService.playingState || MusicPlayerService.currentSongName.isNotEmpty()) {
            miniPlayer.visibility = View.VISIBLE
            tvMiniName.text = MusicPlayerService.currentSongName.ifEmpty { "未在播放" }
            tvMiniArtist.text = MusicPlayerService.currentSongArtist
            btnMiniPlay.setImageResource(
                if (MusicPlayerService.playingState) R.drawable.ic_pause else R.drawable.ic_play
            )
            if (MusicPlayerService.currentSongCover.isNotEmpty()) {
                Glide.with(this).load(MusicPlayerService.currentSongCover)
                    .placeholder(R.drawable.default_cover).into(ivMiniCover)
            }
            val song = PlayerFragment.playlist.getOrNull(PlayerFragment.currentPlayIndex)
            if (song != null) {
                val isFav = PlayerFragment.isFavorite(song.id, this)
                btnMiniFavorite.setImageResource(if (isFav) R.drawable.ic_favorite_filled else R.drawable.ic_favorite_outline)
                btnMiniFavorite.setColorFilter(if (isFav) 0xFF4DA8F0.toInt() else 0xFF8899BB.toInt())
            }
            val modeIcons = intArrayOf(R.drawable.ic_repeat, R.drawable.ic_repeat_one, R.drawable.ic_shuffle)
            btnMiniMode.setImageResource(modeIcons[PlayerFragment.playMode])
            btnMiniMode.setColorFilter(if (PlayerFragment.playMode > 0) 0xFF4DA8F0.toInt() else 0xFF8899BB.toInt())
        } else {
            miniPlayer.visibility = View.GONE
        }
    }

    private fun setupMiniPlayer() {
        refreshMiniPlayer()

        MusicPlayerService.onStateChange = { playing ->
            runOnUiThread { btnMiniPlay.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play) }
        }
        MusicPlayerService.onSongInfoChange = { name, artist, cover ->
            runOnUiThread {
                tvMiniName.text = name
                tvMiniArtist.text = artist
                if (cover.isNotEmpty()) Glide.with(this@MainActivity).load(cover).placeholder(R.drawable.default_cover).into(ivMiniCover)
                else ivMiniCover.setImageResource(R.drawable.default_cover)
            }
        }

        btnMiniPlay.setOnClickListener {
            if (MusicPlayerService.playingState) {
                MusicPlayerService.pause()
            } else if (MusicPlayerService.currentSongId.isNotEmpty()) {
                val song = PlayerFragment.playlist.getOrNull(PlayerFragment.currentPlayIndex) ?: return@setOnClickListener
                scope.launch {
                    val url = if (song.id.startsWith("/")) song.id
                    else withContext(Dispatchers.IO) { DirectApiService.getSongUrl(song.id) }
                    if (!url.isNullOrEmpty()) {
                        MusicPlayerService.playUrl(url, song.name, song.artist, song.coverUrl, song.id)
                    } else {
                        Toast.makeText(this@MainActivity, "获取播放链接失败", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        btnMiniPrev.setOnClickListener { playerFragment?.playPrevNext(-1) ?: playPrevNext(-1) }
        btnMiniNext.setOnClickListener { playerFragment?.playPrevNext(1) ?: playPrevNext(1) }

        btnMiniMode.setOnClickListener {
            PlayerFragment.playMode = (PlayerFragment.playMode + 1) % 3
            val icons = intArrayOf(R.drawable.ic_repeat, R.drawable.ic_repeat_one, R.drawable.ic_shuffle)
            val labels = arrayOf("顺序播放", "单曲循环", "随机播放")
            btnMiniMode.setImageResource(icons[PlayerFragment.playMode])
            btnMiniMode.setColorFilter(if (PlayerFragment.playMode > 0) 0xFF4DA8F0.toInt() else 0xFF8899BB.toInt())
            Toast.makeText(this, labels[PlayerFragment.playMode], Toast.LENGTH_SHORT).show()
            PlayerFragment.savePlayState(this)
        }

        btnMiniFavorite.setOnClickListener { toggleFavorite() }

        // 点击歌曲信息区域进入播放页
        findViewById<LinearLayout>(R.id.miniSongInfo).setOnClickListener {
            val song = PlayerFragment.playlist.getOrNull(PlayerFragment.currentPlayIndex) ?: return@setOnClickListener
            showPlayer(song.id, song.name, song.artist, song.coverUrl, song.source)
        }
    }

    private fun playPrevNext(direction: Int) {
        val playlist = PlayerFragment.playlist
        if (playlist.isEmpty()) return
        if (playlist.size == 1) { Toast.makeText(this, "只有一首歌曲", Toast.LENGTH_SHORT).show(); return }

        PlayerFragment.currentPlayIndex = when (PlayerFragment.playMode) {
            1 -> PlayerFragment.currentPlayIndex
            2 -> (0 until playlist.size).random()
            else -> (PlayerFragment.currentPlayIndex + direction + playlist.size) % playlist.size
        }
        val song = playlist[PlayerFragment.currentPlayIndex]

        scope.launch {
            val url = if (song.id.startsWith("/")) song.id
            else withContext(Dispatchers.IO) { DirectApiService.getSongUrl(song.id) }
            if (!url.isNullOrEmpty()) {
                MusicPlayerService.playUrl(url, song.name, song.artist, song.coverUrl, song.id)
            }
        }
        PlayerFragment.savePlayState(this)
    }

    private fun toggleFavorite() {
        val song = PlayerFragment.playlist.getOrNull(PlayerFragment.currentPlayIndex) ?: return
        val added = PlayerFragment.toggleFavorite(song, this)
        btnMiniFavorite.setImageResource(if (added) R.drawable.ic_favorite_filled else R.drawable.ic_favorite_outline)
        btnMiniFavorite.setColorFilter(if (added) 0xFF4DA8F0.toInt() else 0xFF8899BB.toInt())
        Toast.makeText(this, if (added) "已添加收藏" else "已取消收藏", Toast.LENGTH_SHORT).show()
    }

    private fun playStartupSound() {
        try {
            val mp = MediaPlayer.create(this, R.raw.startup_sound)
            mp?.apply {
                setVolume(0.3f, 0.3f)
                setOnCompletionListener { it.release() }
                start()
            }
        } catch (_: Exception) {}
    }
}
