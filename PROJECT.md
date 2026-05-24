# X播放器 (LXC Music Player) — 项目说明

## 基本信息

| 字段 | 内容 |
|------|------|
| 项目名 | X播放器 |
| 包名 | com.lxc.musicplayer |
| 路径 | I:/LxcMusicPlayer |
| 版本 | v3 美化版 |
| 技术栈 | Kotlin + XML 布局 + Gradle (Kotlin DSL) |
| 最低SDK | 24 (Android 7.0) |
| 目标SDK | 34 (Android 14) |
| 编译SDK | 34 |
| 主题 | Material3 Dark NoActionBar（深紫调 #0F0B1E） |
| 签名密钥 | lxc-music-player.jks（别名 lxc-music，密码 android123） |
| 编译命令 | `./gradlew assembleRelease`（已配置自动签名，输出 app-release.apk） |
| 本机 JDK | `D:/Program Files/Eclipse Adoptium/jdk-21.0.11.10-hotspot` |
| 本机 SDK | `C:/Android` (build-tools 34.0.0, platforms android-34) |

---

## 项目结构

```
I:/LxcMusicPlayer/
├── build.gradle.kts
├── settings.gradle.kts
├── gradle.properties
├── local.properties          # sdk.dir=C:/Android
├── lxc-music-player.jks      # 签名密钥
├── app/
│   ├── build.gradle.kts      # 依赖 + 签名配置
│   ├── proguard-rules.pro    # -keep class com.lxc.musicplayer.** { *; }
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── res/
│       │   ├── layout/        # 布局文件
│       │   ├── drawable/      # 图标/背景/形状（紫色调）
│       │   ├── menu/          # bottom_nav_menu.xml
│       │   ├── values/        # colors / strings / themes
│       │   ├── raw/           # startup_sound（启动音效）
│       │   └── xml/           # network_security_config.xml
│       └── java/com/lxc/musicplayer/
│           ├── MainActivity.kt            # 唯一Activity
│           ├── PlayerFragment.kt          # 播放页Fragment
│           ├── SettingsActivity.kt        # 设置页Activity
│           ├── adapters/
│           │   └── MainPagerAdapter.kt    # ViewPager2适配器
│           ├── fragments/
│           │   ├── HomeFragment.kt        # 首页
│           │   ├── LibraryFragment.kt     # 音乐库
│           │   ├── FavoritesFragment.kt   # 收藏
│           │   └── SearchFragment.kt      # 搜索
│           ├── models/
│           │   ├── Song.kt               # 歌曲数据类
│           │   ├── LocalScanner.kt       # 本地文件扫描器
│           │   ├── LyricLine.kt          # 歌词行
│           │   └── LyricParser.kt        # LRC解析器
│           ├── services/
│           │   ├── MusicPlayerService.kt  # 音频播放
│           │   └── DirectApiService.kt    # 网络API
│           └── widgets/
│               ├── LyricView.kt          # 歌词自定义View
│               ├── PlayPauseView.kt      # 播放/暂停动画按钮
│               ├── DepthPageTransformer.kt # ViewPager切换动画
│               ├── LyricInfo.kt          # 歌词数据
│               └── LyricParseUtils.kt    # 歌词解析工具
```

---

## 架构设计

### 单 Activity 多 Fragment

```
MainActivity (唯一Activity，始终运行)
├── BottomNavigationView     ← 首页 / 音乐库 / 收藏 / 搜索
├── Mini Player Bar          ← 迷你播放栏（进度条+封面+上/下/播放暂停）
├── ViewPager2
│   ├── [0] HomeFragment     ← 热歌榜 + 最近播放 + 扫描/随机/在线按钮
│   ├── [1] LibraryFragment  ← 本地音乐列表
│   ├── [2] FavoritesFragment ← 收藏列表
│   └── [3] SearchFragment   ← 在线搜索 + 下载 + 搜索历史
└── playerContainer（覆盖ViewPager2）
    └── PlayerFragment       ← 播放页（点击歌曲后显示）
```

- 播放页是 Fragment 而非独立 Activity
- 底部导航和 mini 播放栏所有页面共享
- PlayerFragment 通过 `MainActivity.showPlayer()` / `hidePlayer()` 切换

### 数据流

1. 各 Fragment 调用 `PlayerFragment.setPlaylist()` 设置播放列表
2. 调用 `MainActivity.showPlayer()` 打开播放页
3. PlayerFragment 通过 `DirectApiService` 获取 URL/歌词/封面
4. `MusicPlayerService`（单例）管理 MediaPlayer 播放
5. 回调（单一 var，非列表）防止累积

---

## 布局对应关系

| 布局文件 | 组件 | 说明 |
|----------|------|------|
| activity_main.xml | MainActivity | FrameLayout + mini_player + BottomNav |
| activity_player.xml | PlayerFragment | 模糊背景 + 圆形旋转封面 + LyricView + 进度条 + 控制按钮 |
| activity_settings.xml | SettingsActivity | 音源/歌词来源 RadioGroup + API地址配置 + 目录配置 |
| layout_mini_player.xml | MainActivity | 迷你播放栏（include） |
| fragment_home.xml | HomeFragment | 顶部背景 + 设置按钮(右上) + 热歌榜 + 最近播放 |
| fragment_library.xml | LibraryFragment | RecyclerView 本地音乐列表 |
| fragment_search.xml | SearchFragment | 搜索框 + 历史 + 结果列表 |
| fragment_favorites.xml | FavoritesFragment | 收藏列表 |
| item_hot_song.xml | 热歌榜 | 封面110dp |
| item_search_result.xml | 搜索结果 | 封面56dp + 下载按钮 |
| item_library_song.xml | 音乐库 | 封面56dp + 播放按钮 |
| item_favorite.xml | 收藏 | 封面56dp + 取消收藏 |
| item_recent_song.xml | 最近播放 | 小封面32dp |

---

## 播放页布局（activity_player.xml）

### 顶部栏
`[返回]` — `歌名 / 歌手 / 来源标签` — `[音符图标]` `[时钟图标]` `[放大镜图标]`

| 按钮 | id | 功能 |
|------|-----|------|
| 返回 | btnBack | 关闭播放页回到列表 |
| 音符 | btnLyric | 切换全屏歌词（封面隐藏 + 歌词居中） |
| 时钟 | btnTimer | 定时关闭：15/30/60分钟 / 播完当前 |
| 放大镜 | btnSearchLyric | 搜索歌词弹窗，匹配下载到当前歌曲 |

### 中部区域
- 圆形旋转封面（240dp，播放时旋转 18s/圈，暂停缓停）
- 模糊背景层（alpha 0.18）
- LyricView：自定义歌词滚动视图（当前行高亮红色 #E94560，fadeInFadeOut）

### 控制栏
`[循环模式]` — `[上一首]` — `[播放暂停]` — `[下一首]` — `[收藏]`

### 底部
`[下载]` — 在线歌曲下载为"歌手 - 歌名.mp3"到 /Music 目录

---

## 功能清单

### 在线功能
- [x] 网易云搜索 + 播放 + 歌词同步
- [x] 封面显示（Glide 加载）
- [x] 3 种播放模式（顺序/单曲循环/随机）
- [x] 热歌榜推荐（周杰伦/林俊杰/陈奕迅/热门聚合）
- [x] 下载歌曲到本地（mp3 + lrc 歌词同目录）
- [x] 手动搜歌词（播放页放大镜按钮弹窗搜索替换）

### 本地功能
- [x] 全局递归扫描（/storage/emulated/0，4 层深度，跳过系统/隐藏目录）
- [x] 智能文件名解析（"歌手 - 歌名" / "歌名 - 歌手" / "歌手_歌名"）
- [x] 自动下载匹配歌词和封面到 mp3 同目录
- [x] 本地歌曲直接用文件路径播放

### 通用功能
- [x] 收藏（SharedPreferences JSON 持久化）
- [x] 最近播放（最多 20 条）
- [x] 搜索历史（最多 15 条，支持点击复用和清除）
- [x] 设置页面（首页右上角齿轮图标）
- [x] 迷你播放栏（进度细线 + 圆形封面 + 上下/播放）
- [x] 启动音效
- [x] 定时关闭
- [x] 全屏歌词切换
- [x] 本地歌曲无封面/歌词时自动在线搜索匹配
- [x] 播放状态持久化（重启恢复播放进度）

---

## API 接口（DirectApiService）

| 方法 | 接口 | 说明 |
|------|------|------|
| searchNetease(keyword, page) | music.163.com/api/cloudsearch/pc | 网易云搜索 |
| getSongUrl(songId) | music.3e0.cn (type=url) | 播放链接 |
| getLyrics(songId) | music.3e0.cn (type=lrc) | 歌词（JSON提取lrc字段） |
| getCover(songId) | music.3e0.cn (type=song) | 封面URL |
| loadHotSongs() | 聚合搜索 | 多关键词合并去重取前20 |
| downloadSong(url, path) | 直链下载 | 下载MP3到本地 |

---

## 持久化存储

| SharedPreferences | Key | 内容 |
|-------------------|-----|------|
| lxc_play_state | playlist_json, play_index, play_mode | 播放列表/索引/模式 |
| lxc_music_favorites | favorites_list | 收藏（JSON数组） |
| lxc_music_recent | recent_list | 最近播放（20条） |
| lxc_search_history | history | 搜索历史（15条） |
| lxc_lyric_cache | <songId> | 歌词缓存 |
| lxc_music_settings | audio_source, lyric_source, api_url... | 设置配置 |

---

## LocalScanner 扫描器

**文件：** `models/LocalScanner.kt`

- 递归扫描 `/storage/emulated/0`（最大 4 层，5000 文件上限）
- 跳过目录：Android, data, obb, Pictures, DCIM, Movies, Notifications, Ringtones, Alarms, Podcasts, cache, .开头
- 文件名智能解析：支持 "歌手 - 歌名" / "歌名 - 歌手" / "歌手_歌名"，自动去括号信息
- 下载文件命名格式："歌手 - 歌名.mp3"

---

## 编译命令

```bash
# 本机完整编译命令
cd "I:/LxcMusicPlayer"
export ANDROID_HOME="C:/Android"
export JAVA_HOME="D:/Program Files/Eclipse Adoptium/jdk-21.0.11.10-hotspot"
./gradlew assembleRelease

# 输出：app/build/outputs/apk/release/app-release.apk（自动jks签名）
```

**注意：代码改动前必须先备份**
```bash
cp -r I:/LxcMusicPlayer I:/LxcMusicPlayer_backup_YYYYMMDD_HHMM
```
