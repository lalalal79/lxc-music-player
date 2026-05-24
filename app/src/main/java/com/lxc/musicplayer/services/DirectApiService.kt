package com.lxc.musicplayer.services

import com.lxc.musicplayer.models.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object DirectApiService {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private const val NETBASE = "https://music.163.com/api/cloudsearch/pc"

    // ─── 从 SharedPreferences 读取 API 配置 ──────────────────
    private fun getSettings(ctx: android.content.Context? = null): android.content.SharedPreferences? {
        return ctx?.getSharedPreferences("lxc_music_settings", android.content.Context.MODE_PRIVATE)
    }

    // ====== 搜索（支持多源）======
    // source: "netease" | "qqmusic" | "free"
    suspend fun searchSongs(keyword: String, source: String = "netease", page: Int = 1): List<Song> =
        withContext(Dispatchers.IO) {
            try {
                when (source) {
                    "qqmusic" -> searchQQMusicImpl(keyword, page)
                    "free"    -> searchFreeImpl(keyword, page)
                    else       -> searchNeteaseImpl(keyword, page)
                }
            } catch (e: Exception) {
                e.printStackTrace()
                emptyList()
            }
        }

    // 网易云搜索
    private fun searchNeteaseImpl(keyword: String, page: Int = 1): List<Song> {
        val offset = (page - 1) * 20
        val req = Request.Builder()
            .url("$NETBASE?s=${java.net.URLEncoder.encode(keyword, "UTF-8")}&type=1&limit=20&offset=$offset")
            .addHeader("User-Agent", "NeteaseMusic/9.0.0 (Android 14; Pixel 8)")
            .addHeader("Referer", "https://music.163.com/")
            .build()
        val resp = client.newCall(req).execute()
        val body = resp.body?.string() ?: return emptyList()
        val data = JSONObject(body)
        if (data.optInt("code", -1) != 200) return emptyList()
        val songs = data.optJSONObject("result")?.optJSONArray("songs") ?: return emptyList()
        val result = mutableListOf<Song>()
        for (i in 0 until songs.length()) {
            val obj = songs.optJSONObject(i) ?: continue
            val ar = obj.optJSONArray("ar") ?: obj.optJSONArray("artists")
            val artist = (0 until (ar?.length() ?: 0)).joinToString(", ") { ar!!.optJSONObject(it).optString("name") }
            val al = obj.optJSONObject("al") ?: obj.optJSONObject("album")
            result.add(Song(
                id       = obj.optString("id"),
                name     = obj.optString("name"),
                artist   = artist,
                album    = al?.optString("name") ?: "",
                coverUrl = al?.optString("picUrl") ?: "",
                duration = obj.optInt("dt") / 1000,
                source   = "netease"
            ))
        }
        return         return result
    }

    // QQ音乐搜索（通过聚合 API）
    private fun searchQQMusicImpl(keyword: String, page: Int = 1): List<Song> {
        val apiUrl = "https://music.3e0.cn/?server=qq&type=search&keyword=${java.net.URLEncoder.encode(keyword, "UTF-8")}"
        val req = Request.Builder().url(apiUrl).build()
        val resp = client.newCall(req).execute()
        val body = resp.body?.string()?.trim() ?: return emptyList()
        if (body.isEmpty() || body == "[]") return emptyList()
        val arr = JSONArray(body)
        val result = mutableListOf<Song>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            result.add(Song(
                id       = obj.optString("songmid", obj.optString("id")),
                name     = obj.optString("songname", obj.optString("name")),
                artist   = obj.optJSONArray("singer")?.optJSONObject(0)?.optString("name") ?: obj.optString("artist"),
                album    = obj.optString("albumname", obj.optString("album")),
                coverUrl = obj.optString("pic", obj.optString("coverUrl")),
                duration = obj.optInt("interval", 0),
                source   = "qqmusic"
            ))
        }
        return result
    }

    // 自由源：合并网易云 + QQ音乐
    private fun searchFreeImpl(keyword: String, page: Int = 1): List<Song> {
        val netease = try { searchNeteaseImpl(keyword, page) } catch (_: Exception) { emptyList() }
        val qq       = try { searchQQMusicImpl(keyword, page) } catch (_: Exception) { emptyList() }
        val all = mutableListOf<Song>().apply { addAll(netease) }
        for (s in qq) {
            if (!all.any { it.id == s.id }) all.add(s)
        }
        return all
    }

    // 保留兼容方法
    suspend fun searchNetease(keyword: String, page: Int = 1): List<Song> =
        searchSongs(keyword, "netease", page)

    // ====== 播放链接 ======
    suspend fun getSongUrl(songId: String, source: String = "netease"): String? = withContext(Dispatchers.IO) {
        try {
            val url = when (source) {
                "qqmusic" -> "https://music.3e0.cn/?server=qq&type=url&id=$songId"
                else       -> "https://music.3e0.cn/?server=netease&type=url&id=$songId"
            }
            val req = Request.Builder().url(url).build()
            val resp = client.newCall(req).execute()
            val ct = resp.header("Content-Type", "") ?: ""
            if (ct.startsWith("audio/")) return@withContext url
            val body = resp.body?.string()?.trim() ?: return@withContext null
            if (body.isEmpty() || body == "[]") return@withContext null
            try {
                val arr = JSONArray(body)
                if (arr.length() > 0) return@withContext arr.optJSONObject(0)?.optString("url")?.takeIf { it.isNotEmpty() }
            } catch (_: Exception) {
                if (body.startsWith("http")) return@withContext body
            }
            null
        } catch (e: Exception) { e.printStackTrace(); null }
    }

    // ====== 歌词 ======
    suspend fun getLyrics(songId: String, source: String = "netease"): String? = withContext(Dispatchers.IO) {
        try {
            val apiUrl = when (source) {
                "qqmusic" -> "https://music.3e0.cn/?server=qq&type=lrc&id=$songId"
                else       -> "https://music.3e0.cn/?server=netease&type=lrc&id=$songId"
            }
            val req = Request.Builder().url(apiUrl).build()
            val resp = client.newCall(req).execute()
            val body = resp.body?.string()?.trim() ?: return@withContext null
            if (!resp.isSuccessful || body.isEmpty() || body == "[]") return@withContext null
            try {
                val obj = JSONObject(body)
                val lrc = obj.optString("lrc").takeIf { it.isNotBlank() }
                if (!lrc.isNullOrBlank()) return@withContext lrc
            } catch (_: Exception) { /* 不是 JSON */ }
            if (body.contains("[") && body.contains("]")) body else null
        } catch (e: Exception) { e.printStackTrace(); null }
    }

    // ====== 封面 ======
    suspend fun getCover(songId: String, source: String = "netease"): String? = withContext(Dispatchers.IO) {
        try {
            val apiUrl = when (source) {
                "qqmusic" -> "https://music.3e0.cn/?server=qq&type=song&id=$songId"
                else       -> "https://music.3e0.cn/?server=netease&type=song&id=$songId"
            }
            val req = Request.Builder().url(apiUrl).build()
            val resp = client.newCall(req).execute()
            val body = resp.body?.string()?.trim() ?: return@withContext null
            if (body.isEmpty() || body == "[]") return@withContext null
            val arr = JSONArray(body)
            if (arr.length() > 0) return@withContext arr.optJSONObject(0)?.optString("pic")?.takeIf { it.isNotEmpty() }
            null
        } catch (_: Exception) { null }
    }

    // ====== 下载歌曲 ======
    suspend fun downloadSong(url: String, filePath: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url(url).build()
            val resp = client.newCall(req).execute()
            if (!resp.isSuccessful) return@withContext false
            val file = java.io.File(filePath)
            file.parentFile?.mkdirs()
            resp.body?.byteStream()?.use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
            true
        } catch (e: Exception) { e.printStackTrace(); false }
    }

    // ====== 热歌榜 ======
    suspend fun loadHotSongs(): List<Song> = withContext(Dispatchers.IO) {
        val all = mutableListOf<Song>()
        val keywords = listOf("热歌榜", "新歌榜", "抖音热歌", "流行歌曲")
        for (kw in keywords) {
            if (all.size >= 20) break
            try {
                val results = searchNetease(kw)
                for (s in results) {
                    if (all.size >= 20) break
                    if (!all.any { it.id == s.id }) all.add(s)
                }
            } catch (_: Exception) {}
        }
        all
    }
}
