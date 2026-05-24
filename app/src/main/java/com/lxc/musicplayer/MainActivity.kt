package com.lxc.musicplayer

import android.animation.ObjectAnimator
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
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
import com.lxc.musicplayer.widgets.DepthPageTransformer
import com.lxc.musicplayer.widgets.PlayPauseView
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
    private lateinit var btnMiniPlay: PlayPauseView
    private lateinit var btnMiniPrev: ImageButton
    private lateinit var btnMiniNext: ImageButton
    private lateinit var miniProgressBar: View

    // 迷你封面旋转动画
    private var miniCoverAnim: ObjectAnimator? = null
    private var miniCoverAngle: Float = 0f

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
        miniProgressBar = findViewById(R.id.miniProgressBar)

        val adapter = MainPagerAdapter(supportFragmentManager, lifecycle)
        adapter.addFragment(HomeFragment(), "首页")
        adapter.addFragment(LibraryFragment(), "音乐库")
        adapter.addFragment(FavoritesFragment(), "收藏")
        adapter.addFragment(SearchFragment(), "搜索")
        viewPager.adapter = adapter
        viewPager.setPageTransformer(DepthPageTransformer())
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
        MusicPlayerService.onStateChange = { playing ->
            runOnUiThread {
                if (playing) { btnMiniPlay.play(); startMiniCoverRotation() }
                else { btnMiniPlay.pause(); pauseMiniCoverRotation() }
            }
        }
        MusicPlayerService.onSongInfoChange = { name, artist, cover ->
            runOnUiThread {
                tvMiniName.text = name
                tvMiniArtist.text = artist
                if (cover.isNotEmpty()) {
                    Glide.with(this@MainActivity).load(cover).placeholder(R.drawable.default_cover).into(ivMiniCover)
                } else {
                    ivMiniCover.setImageResource(R.drawable.default_cover)
                }
            }
        }
        MusicPlayerService.onPositionChange = { pos ->
            runOnUiThread { updateMiniProgress(pos) }
        }
        refreshMiniPlayer()
    }

    override fun onDestroy() {
        super.onDestroy()
        miniCoverAnim?.cancel()
        scope.cancel()
    }

    // ====== 迷你封面旋转动画 ======

    private fun startMiniCoverRotation() {
        miniCoverAnim?.cancel()
        miniCoverAnim = ObjectAnimator.ofFloat(ivMiniCover, "rotation", miniCoverAngle, miniCoverAngle + 360f).apply {
            duration = 18000L
            interpolator = android.view.animation.LinearInterpolator()
            repeatCount = ObjectAnimator.INFINITE
            addUpdateListener { miniCoverAngle = ivMiniCover.rotation }
            start()
        }
    }

    private fun pauseMiniCoverRotation() {
        miniCoverAngle = ivMiniCover.rotation
        miniCoverAnim?.pause()
    }

    // ====== 迷你进度线更新 ======

    private fun updateMiniProgress(posMs: Int) {
        val total = MusicPlayerService.durationMs
        if (total <= 0) return
        val ratio = posMs.toFloat() / total
        miniProgressBar.post {
            val parentWidth = (miniProgressBar.parent as? View)?.width ?: return@post
            val params = miniProgressBar.layoutParams
            params.width = (parentWidth * ratio).toInt()
            miniProgressBar.layoutParams = params
        }
    }

    // ====== 播放页 Fragment 管理 ======

    fun showPlayer(songId: String, songName: String, songArtist: String, songCover: String, songSource: String) {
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
            if (MusicPlayerService.playingState) {
                btnMiniPlay.play()
                startMiniCoverRotation()
            } else {
                btnMiniPlay.pause()
                pauseMiniCoverRotation()
            }
            if (MusicPlayerService.currentSongCover.isNotEmpty()) {
                Glide.with(this).load(MusicPlayerService.currentSongCover)
                    .placeholder(R.drawable.default_cover).into(ivMiniCover)
            }
        } else {
            miniPlayer.visibility = View.GONE
        }
    }

    private fun setupMiniPlayer() {
        refreshMiniPlayer()

        MusicPlayerService.onStateChange = { playing ->
            runOnUiThread {
                if (playing) { btnMiniPlay.play(); startMiniCoverRotation() }
                else { btnMiniPlay.pause(); pauseMiniCoverRotation() }
            }
        }
        MusicPlayerService.onSongInfoChange = { name, artist, cover ->
            runOnUiThread {
                tvMiniName.text = name
                tvMiniArtist.text = artist
                // 切歌时重置封面旋转
                miniCoverAngle = 0f
                ivMiniCover.rotation = 0f
                if (cover.isNotEmpty()) {
                    Glide.with(this@MainActivity).load(cover).placeholder(R.drawable.default_cover).into(ivMiniCover)
                } else {
                    ivMiniCover.setImageResource(R.drawable.default_cover)
                }
            }
        }
        MusicPlayerService.onPositionChange = { pos ->
            runOnUiThread { updateMiniProgress(pos) }
        }

        btnMiniPlay.setPlayPauseListener(object : PlayPauseView.PlayPauseListener {
            override fun onPlay() {
                if (MusicPlayerService.currentSongId.isNotEmpty()) {
                    MusicPlayerService.resume()
                } else {
                    val song = PlayerFragment.playlist.getOrNull(PlayerFragment.currentPlayIndex) ?: return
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
            override fun onPause() {
                MusicPlayerService.pause()
            }
        })

        btnMiniPrev.setOnClickListener { playerFragment?.playPrevNext(-1) ?: playPrevNext(-1) }
        btnMiniNext.setOnClickListener { playerFragment?.playPrevNext(1) ?: playPrevNext(1) }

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
