# X播放器 (LXC Music Player) — 项目说明

## 基本信息

| 字段 | 内容 |
|------|------|
| 项目名 | X播放器 |
| 包名 | com.lxc.musicplayer |
| 版本 | 1.0 (versionCode=1, versionName="1.0") |
| 技术栈 | Kotlin + XML 布局 + Gradle (Kotlin DSL) |
| 最低SDK | 24 (Android 7.0) |
| 目标SDK | 34 (Android 14) |
| 编译SDK | 34 |
| 主题 | Material3 Dark NoActionBar |
| 签名密钥 | lxc-music-player.jks (项目根目录) |
| 签名别名 | lxc-music |
| 密钥密码 | android123 |

---

## 项目结构

```
android/
├── build.gradle.kts              # 根构建配置
├── settings.gradle.kts           # 项目设置
├── gradle.properties             # Gradle属性
├── local.properties              # SDK路径 (自动生成)
├── lxc-music-player.jks          # 签名密钥库
├── PROJECT.md                    # 本说明文件
└── app/
    ├── build.gradle.kts          # 模块构建 + 依赖 + 签名配置
    ├── proguard-rules.pro        # 混淆规则
    └── src/main/
        ├── AndroidManifest.xml
        ├── res/
        │   ├── layout/           # 布局文件
        │   ├── drawable/         # 图标/背景/形状
        │   ├── menu/             # 菜单 (底部导航)
        │   ├── values/           # 字符串/颜色/主题
        │   ├── mipmap/           # 启动图标
        │   ├── raw/              # 启动音效
        │   └── xml/              # 网络安全配置
        └── java/com/lxc/musicplayer/
            ├── MainActivity.kt           # 主Activity (底部导航 + mini播放栏 + Fragment管理)
            ├── PlayerFragment.kt         # 播放页Fragment (封面/歌词/进度条/查歌词)
            ├── adapters/
            │   └── MainPagerAdapter.kt   # ViewPager2适配器
            ├── fragments/
            │   ├── HomeFragment.kt       # 首页 (热歌榜 + 最近播放)
            │   ├── LibraryFragment.kt    # 音乐库 (本地MP3扫描)
            │   ├── FavoritesFragment.kt  # 收藏 (SharedPreferences持久化)
            │   └── SearchFragment.kt     # 搜索 (在线搜索 + 下载 + 历史)
            ├── models/
            │   ├── Song.kt              # 歌曲数据类
            │   ├── LyricLine.kt         # 歌词行数据类
            │   └── LyricParser.kt       # LRC歌词解析器
            └── services/
                ├── MusicPlayerService.kt  # 音频播放 (MediaPlayer单例)
                └── DirectApiService.kt    # 网络API (OkHttp)
```

---

## 架构设计

### Activity/Fragment 关系

```
MainActivity (始终运行)
├── BottomNavigationView         ← 统一底部导航 (首页/音乐库/收藏/搜索)
├── Mini Player Bar              ← 迷你播放控制栏 (Play/Prev/Next/Mode/Fav)
├── ViewPager2
│   ├── HomeFragment             ← 首页
│   ├── LibraryFragment          ← 音乐库
│   ├── FavoritesFragment        ← 收藏
│   └── SearchFragment           ← 搜索
└── playerContainer (覆盖ViewPager2)
    └── PlayerFragment           ← 播放页 (点击歌曲后显示)
```

- **只有一个 MainActivity**，播放页是 Fragment 而非独立 Activity
- **底部导航**和**mini播放栏**只在 MainActivity 中存在一份，所有页面共享
- PlayerFragment 通过 `MainActivity.showPlayer()` / `hidePlayer()` 管理显示/隐藏

### 数据流

1. 各 Fragment 调用 `PlayerFragment.setPlaylist()` 设置播放列表
2. 调用 `MainActivity.showPlayer()` 打开播放页
3. PlayerFragment 通过 `DirectApiService` 获取播放URL、歌词、封面
4. `MusicPlayerService` (单例) 管理 MediaPlayer 播放
5. 回调 (`onStateChange`, `onSongInfoChange` 等) 被前台 Activity 注册/注销

### 回调机制

- `MusicPlayerService` 使用**单一回调变量**（不是列表），防止回调累积
- MainActivity 在 `onCreate` 和 `onResume` 中注册回调
- PlayerFragment 在 `observePlayerState()` 中注册回调
- PlayerFragment 在 `onDestroyView()` 中清空回调
- MainActivity 在 `onResume()` 中重新注册回调

---

## 布局文件对应关系

| 布局文件 | 对应组件 | 说明 |
|----------|----------|------|
| activity_main.xml | MainActivity | LinearLayout > FrameLayout(内容区) + mini_player + BottomNav |
| activity_player.xml | PlayerFragment | FrameLayout(封面+歌词) + SeekBar + 时间标签 + 查歌词按钮 |
| layout_mini_player.xml | MainActivity | 迷你播放控制栏 (被include) |
| fragment_home.xml | HomeFragment | ScrollView > 热歌榜RecyclerView + 最近播放RecyclerView |
| fragment_library.xml | LibraryFragment | RecyclerView (本地音乐列表) |
| fragment_search.xml | SearchFragment | EditText + 搜索历史RecyclerView + 搜索结果RecyclerView |
| fragment_favorites.xml | FavoritesFragment | RecyclerView (收藏列表) |
| item_hot_song.xml | HotSongAdapter | CardView (封面110dp, 歌名16sp, 歌手10sp) |
| item_search_result.xml | SearchResultAdapter | 封面56dp + 歌名16sp + 歌手10sp + 下载按钮 |
| item_library_song.xml | LibraryAdapter | 同item_search_result + 播放图标 |
| item_favorite.xml | FavoritesAdapter | 同 + 取消收藏按钮 |
| item_recent_song.xml | RecentAdapter | 小封面32dp + 歌名16sp + 歌手10sp |

---

## API 接口

### DirectApiService (OkHttp + Gson)

| 方法 | URL | 说明 |
|------|-----|------|
| `searchNetease(keyword, page)` | music.163.com/api/cloudsearch/pc | 网易云搜索，返回 `List<Song>` |
| `getSongUrl(songId)` | music.3e0.cn (type=url) | 获取播放链接 |
| `getLyrics(songId)` | music.3e0.cn (type=lrc) | 获取歌词 (自动解析JSON提取lrc字段) |
| `getCover(songId)` | music.3e0.cn (type=song) | 获取封面URL |
| `loadHotSongs()` | 聚合搜索 | 搜索"热歌榜/新歌榜/抖音热歌/流行歌曲"合并前20首 |
| `downloadSong(url, filePath)` | 直接下载 | 下载MP3到本地，返回Boolean |

### 歌词解析 (LyricParser)

- 支持 `[mm:ss.xx]` 和 `[mm:ss.xxx]` 格式
- `getLyrics()` 先尝试解析JSON提取 `lrc` 字段（API返回JSON格式），失败时回退尝试纯LRC文本

---

## 功能清单

### 已实现

- [x] 在线搜索歌曲 (网易云API)
- [x] 在线播放 + 歌词同步滚动
- [x] 封面显示 (Glide加载)
- [x] 3种播放模式 (顺序/单曲循环/随机)
- [x] 本地MP3扫描 (/storage/emulated/0/Music/)
- [x] 收藏歌曲 (SharedPreferences JSON持久化)
- [x] 最近播放记录
- [x] 下载歌曲到本地
- [x] 热歌榜推荐
- [x] 搜索历史 (最近15条)
- [x] 手动查歌词 (播放页右下角)
- [x] 统一底部导航 (所有页面共享)
- [x] APK签名
- [x] 启动音效

---

## 编译方法

### 环境要求

- JDK 21
- Android SDK (compileSdk 34)
- Gradle 8.7

### 编译命令

```bash
# 设置环境变量
export JAVA_HOME=/path/to/jdk21
export ANDROID_HOME=/path/to/android-sdk

# Debug APK (已签名)
gradle assembleDebug
# 输出: app/build/outputs/apk/debug/app-debug.apk

# Release APK (已签名 + 混淆 + 压缩)
gradle assembleRelease
# 输出: app/build/outputs/apk/release/app-release.apk
```

### 签名配置

签名配置在 `app/build.gradle.kts` 中：
```kotlin
signingConfigs {
    create("release") {
        storeFile = rootProject.file("lxc-music-player.jks")
        storePassword = "android123"
        keyAlias = "lxc-music"
        keyPassword = "android123"
    }
}
```

---

## 持久化存储 (SharedPreferences)

| 存储名 | Key | 内容 |
|--------|-----|------|
| lxc_play_state | playlist_json, play_index, play_mode | 播放列表/当前索引/播放模式 |
| lxc_music_favorites | favorites_list | 收藏列表 (JSON数组) |
| lxc_music_recent | recent_list | 最近播放 (最多20条) |
| lxc_search_history | history | 搜索历史 (最多15条) |

---

## 修复记录

### 2026-05-22

1. **歌词不显示** — `getLyrics()` 直接返回API原始响应，但 music.3e0.cn 返回JSON格式 `{"lrc":"..."}`。修复：先解析JSON提取lrc字段，失败时回退尝试纯LRC文本。

2. **PlayerActivity → PlayerFragment** — 原播放页是独立Activity，导致底部导航和mini播放栏需要重复维护，出现"挤压"问题。改为Fragment共用MainActivity的底部导航。

3. **底部导航被挤压** — 曾添加 `setDecorFitsSystemWindows(false)` 导致内容突破状态栏边界，后移除恢复原始 `wrap_content` 高度。

4. **歌词Alpha渐变闪烁** — 回收的View残留旧alpha值导致闪白。修复：`onBindViewHolder` 中重置alpha；数据更新后用 `OnGlobalLayoutListener` 确保布局完成后计算渐变；滚动后用 `post` 延迟更新。

5. **回调累积** — 使用 `MutableList` 多监听器导致每次打开播放页累积回调。回退为单一 `var` 回调变量，Activity/Fragment 各自在 onResume/onDestroy 中注册/注销。

6. **搜索结果下载按钮不显示** — `ImageButton` 的 `android:tint` 对矢量图兼容性差，改为 `ImageView` 并添加已下载判断隐藏。

7. **搜索历史** — 新增搜索历史功能，SharedPreferences 存储最近15条，支持点击复用和清除。

8. **字体统一** — 全部列表项统一为歌名16sp bold、歌手10sp。

9. **APK签名** — 生成 `lxc-music-player.jks`，有效期36500天，Debug和Release均自动签名。

10. **手动查歌词** — 播放页右下角添加搜索按钮，弹窗可搜索并替换当前歌词。
