package com.lxc.musicplayer.services

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import com.lxc.musicplayer.models.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

object DirectApiService {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val gson = Gson()
    private const val NETBASE = "https://music.163.com/api/cloudsearch/pc"

    // ====== 搜索 ======
    suspend fun searchNetease(keyword: String, page: Int = 1): List<Song> = withContext(Dispatchers.IO) {
        try {
            val offset = (page - 1) * 20
            val req = Request.Builder()
                .url("$NETBASE?s=${java.net.URLEncoder.encode(keyword, "UTF-8")}&type=1&limit=20&offset=$offset")
                .addHeader("User-Agent", "NeteaseMusic/9.0.0 (Android 14; Pixel 8)")
                .addHeader("Referer", "https://music.163.com/")
                .build()
            val resp = client.newCall(req).execute()
            val body = resp.body?.string() ?: return@withContext emptyList()
            val data = JsonParser.parseString(body).asJsonObject
            if (data.get("code").asInt != 200) return@withContext emptyList()
            val songs = data.getAsJsonObject("result")?.getAsJsonArray("songs") ?: return@withContext emptyList()
            songs.map { s ->
                val obj = s.asJsonObject
                val ar = obj.getAsJsonArray("ar") ?: obj.getAsJsonArray("artists")
                val artist = ar?.map { it.asJsonObject.get("name").asString }?.joinToString(", ") ?: ""
                val al = obj.getAsJsonObject("al") ?: obj.getAsJsonObject("album")
                Song(
                    id = obj.get("id").asString,
                    name = obj.get("name").asString,
                    artist = artist,
                    album = al?.get("name")?.asString ?: "",
                    coverUrl = al?.get("picUrl")?.asString ?: "",
                    duration = obj.get("dt")?.asInt ?: 0
                )
            }
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    // ====== 播放链接 ======
    suspend fun getSongUrl(songId: String): String? = withContext(Dispatchers.IO) {
        try {
            val url = "https://music.3e0.cn/?server=netease&type=url&id=$songId"
            val req = Request.Builder().url(url).build()
            val resp = client.newCall(req).execute()
            val ct = resp.header("Content-Type", "") ?: ""
            if (ct.startsWith("audio/")) return@withContext url
            val body = resp.body?.string()?.trim() ?: return@withContext null
            if (body.isEmpty() || body == "[]") return@withContext null
            try {
                val arr = JsonParser.parseString(body).asJsonArray
                if (arr.size() > 0) return@withContext arr[0].asJsonObject.get("url")?.asString
            } catch (_: Exception) {
                if (body.startsWith("http")) return@withContext body
            }
            null
        } catch (e: Exception) { e.printStackTrace(); null }
    }

    // ====== 歌词 ======
    suspend fun getLyrics(songId: String): String? = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("https://music.3e0.cn/?server=netease&type=lrc&id=$songId")
                .build()
            val resp = client.newCall(req).execute()
            val body = resp.body?.string()?.trim() ?: return@withContext null
            if (!resp.isSuccessful || body.isEmpty() || body == "[]") return@withContext null
            // 尝试 JSON 解析，提取 lrc 字段（API 返回 {"lrc":"...", "tlyric":"..."} 格式）
            try {
                val obj = JsonParser.parseString(body).asJsonObject
                val lrc = obj.get("lrc")?.asString
                if (!lrc.isNullOrBlank()) return@withContext lrc
            } catch (_: Exception) { /* 不是 JSON，继续尝试原始文本 */ }
            // 回退：原始 LRC 文本
            if (body.contains("[") && body.contains("]")) body else null
        } catch (e: Exception) { e.printStackTrace(); null }
    }

    // ====== 封面 ======
    suspend fun getCover(songId: String): String? = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("https://music.3e0.cn/?server=netease&type=song&id=$songId")
                .build()
            val resp = client.newCall(req).execute()
            val body = resp.body?.string()?.trim() ?: return@withContext null
            if (body.isEmpty() || body == "[]") return@withContext null
            val arr = JsonParser.parseString(body).asJsonArray
            if (arr.size() > 0) return@withContext arr[0].asJsonObject.get("pic")?.asString
            null
        } catch (e: Exception) { e.printStackTrace(); null }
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

    // ====== 热歌榜（搜索聚合热门歌曲） ======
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
