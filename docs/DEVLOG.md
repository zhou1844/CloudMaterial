# 网易云音乐 MD3（CloudMusicMD3）开发日志

> 本文档按迭代版本严格记录每次更新内容、累计已实现功能与详细代码实现细节，便于追踪架构演进与独立模块调试。

---

## v0.1.0 — 阶段 1：工程骨架、日志系统与独立协议内核（2026-12-18）

### 1. 本次更新内容（Changelog）
- **新增 Gradle 多模块工程骨架**：完成 `settings.gradle.kts`、`build.gradle.kts`、`gradle.properties`、`gradle/libs.versions.toml` 与 GitHub Actions CI 工作流（`.github/workflows/android-ci.yml`）。
- **新增 `:core:model` 纯 Kotlin 领域模型模块**：定义歌曲、音质、高潮点、账户画像（含 VIP/等级/听歌时长/关注/粉丝/网盘）、歌单、同步歌词、评论、搜索、10 段 EQ 音效预设及全局播放器状态模型。
- **新增 `:core:logger` 结构化日志模块**：实现分级日志（`V/D/I/W/E`）、敏感数据自动脱敏（Cookie/手机号/验证码）、多输出目标（控制台、7 天轮转日志文件、供应用内调试抽屉消费的 `StateFlow` 内存环形缓冲区）及按模块前缀动态调级能力。
- **新增 `:core:ncm-api` 独立网易云直连协议引擎**：完全独立实现 EAPI AES-128-ECB + MD5 加解密、OkHttp 4 传输层、设备 ID 与 Cookie 持久化抽象，以及涵盖认证、账户、推荐、精选、歌曲/高潮点/歌词、评论/发评、搜索、漫游的全套分域接口。
- **新增 JVM 单元测试**：补充 `NcmCoreUnitTest`（加密块对齐与歌词合并测试）与 `LogSanitizerTest`（敏感字段脱敏测试）。

### 2. 当前累计已实现功能总览
- [x] 多模块 Gradle 工程与版本目录（Kotlin 2.1 + AGP 8.7 + Compose/Media3/Room/Haze 依赖基线）
- [x] 全链路结构化日志系统（自动脱敏 + 文件轮转 + 内存实时流）
- [x] 网易云直连协议引擎（零第三方服务器，独立 EAPI 加密）
  - [x] 扫码登录 / 手机验证码登录 / 手动导入 Cookie / 刷新会话 / 退出登录
  - [x] 账户档案（VIP、等级、听歌时长、关注/粉丝）、喜欢音乐列表、账户级红心喜欢、歌单、音乐网盘
  - [x] 每日推荐、推荐歌单、精选分类歌单、精品歌单、排行榜
  - [x] 歌曲多音质播放地址（含自动降级回落）、歌曲高潮点（Chorus）、逐行/翻译歌词解析
  - [x] 歌曲评论拉取、应用内发表评论、回复评论、评论点赞
  - [x] 全网搜索（单曲/歌单/歌手/专辑）、热搜、搜索建议
  - [x] 私人漫游（FM）、不喜欢（Trash）、心动模式
- [ ] 本地持久化层（Room + 加密 DataStore）与 MD3 × Liquid Glass 设计系统（阶段 2）
- [ ] Media3 音频引擎、10 段原生 EQ 音效与歌曲/封面下载器（阶段 3）
- [ ] 五大业务模块 UI 与账户登录交互（阶段 4）
- [ ] 沉浸式播放页（封面↔左上角歌词形变）、评论/音效面板与应用内调试台（阶段 5）

### 3. 详细代码实现细节
| 模块 | 关键文件 | 核心职责与设计细节 |
| :--- | :--- | :--- |
| 工程根配置 | `settings.gradle.kts`, `gradle/libs.versions.toml` | 采用分阶段模块化接入策略，当前启用 3 个纯 Kotlin 核心模块，确保每阶段均可独立构建与测试。 |
| `:core:model` | `Track.kt`, `UserProfile.kt`, `PlaylistAndLyric.kt`, `CommentAndSearch.kt`, `AudioEffectAndPlayerState.kt` | 所有跨模块传输实体均标注 `@Serializable`；`AudioQuality` 内置降级排序权重 `fallbackOrder`；`LyricDocument.activeIndexAt()` 使用二分查找实现 $O(\log N)$ 歌词行定位；`EqPreset` 内置 8 套 10 段预设音效（31Hz–16kHz）。 |
| `:core:logger` | `LogModels.kt`, `LogSinks.kt`, `CloudLogger.kt` | `LogSanitizer` 通过正则屏蔽 `MUSIC_U`、`__csrf`、手机号中间四位与验证码；`InMemoryRingBufferSink` 维护 1500 条线程安全环形缓冲并暴露 `StateFlow<List<LogEntry>>` 供阶段 5 的应用内调试抽屉实时渲染与导出；`RollingFileLogSink` 按日切分文件并自动清理超过 7 天的旧日志。 |
| `:core:ncm-api` | `crypto/NcmCrypto.kt` | 使用 JDK 标准 `javax.crypto.Cipher("AES/ECB/PKCS5Padding")` 与 `MessageDigest("MD5")` 独立实现 EAPI 签名加密，输出大写 Hex 表单参数。 |
| `:core:ncm-api` | `client/SessionStore.kt`, `client/NcmHttpClient.kt` | `SessionStore` 解耦凭证存储（支持内存/文件/Android 加密存储）；首次运行自动生成并持久化 52 位十六进制 `deviceId`；`postEapi()` 注入统一请求头、自动捕获 `Set-Cookie`、记录接口耗时并将业务码 `301/302` 与 `-460/-462` 映射为强类型 `NcmException`。 |
| `:core:ncm-api` | `api/AuthApi.kt`, `AccountApi.kt`, `RecommendAndDiscoverApi.kt`, `SongAndLyricApi.kt`, `CommentSearchRoamApi.kt`, `NcmClient.kt` | 按业务领域拆分为 7 个独立 API 类并由 `NcmClient` 统一聚合。`SongAndLyricApi.fetchPlaybackUrl()` 实现从目标音质向下自动回落；`fetchChorusSegments()` 拉取副歌高潮时间戳；`LyricParser` 支持毫秒/百分秒时间戳与 ±150ms 容差翻译匹配。 |

### 4. 下一步计划
进入**阶段 2**：落地 `:core:database`（Room 持久化）、`:core:datastore`（加密 Cookie 与偏好设置）、`:core:designsystem`（MD3 封面动态取色引擎 + iOS 26 Liquid Glass 硬件毛玻璃组件）以及 `:app` 悬浮五标签底栏与状态感知悬浮迷你播放横框骨架。

---

## v0.2.0 — 阶段 2：本地持久化层、MD3 × iOS 26 液态毛玻璃设计系统与应用悬浮框架（2026-12-18）

> 注：项目目录已迁移至 `/storage/emulated/0/Download/Cloudmusic1/`。

### 1. 本次更新内容（Changelog）
- **新增 `:core:datastore` 加密会话与偏好设置模块**：
  - 实现 `AndroidEncryptedSessionStore`（基于 Android Keystore `EncryptedSharedPreferences`，含安全降级策略），安全持久化网易云 Cookie 与 52 位设备指纹。
  - 实现 `UserPreferencesRepository`（Jetpack DataStore），持久化音质偏好、播放模式、动态取色开关、10 段 EQ 音效配置及最近登录 UID。
  - 通过 Hilt 装配 `SessionStore` 与全局单例 `NcmClient`。
- **新增 `:core:database` Room 持久化数据库模块**：
  - 建立 6 张核心数据表：`user_profiles`（账户全量档案）、`user_playlists`（用户歌单）、`liked_track_ids`（红心喜欢索引）、`search_history`（搜索历史）、`custom_eq_presets`（自定义音效预设）、`download_records`（歌曲下载记录），并提供响应式 `Flow` DAO 与 Hilt 模块。
- **新增 `:core:designsystem`（Google MD3 × iOS 26 Liquid Glass 设计系统）**：
  - `DynamicColorEngine`：基于 `androidx.palette` 从封面 `Bitmap` 提取主色与氛围光，实时生成深浅两套 MD3 `ColorScheme`。
  - `CloudMusicMd3Theme`：内置平滑色彩动画过渡与全局 `LocalHazeState`、`LocalAlbumPalette` 上下文。
  - `LiquidGlassSurface`：集成 `Haze` 硬件级实时背景模糊（API 31+ `RenderEffect`，API 29–30 优雅降级）、半透明多层流光底色与 1dp 镜面高光折射描边。
  - 沉淀通用业务 UI 组件：`TrackRowItem`、`PlaylistCoverCard`、`SectionHeader`、`VipBadgePill`、`QualityBadgePill` 及可复用的歌单内实时搜索栏 `PlaylistLocalSearchBar`。
- **新增 `:app` 主应用壳与悬浮导航体系**：
  - `CloudMusicApplication`：初始化 Hilt 与 `CloudLogger`（同步挂载 `AndroidLogcatSink` + 7 天自动清理的 `RollingFileLogSink`）。
  - `FloatingGlassBottomBar`：iOS 26 液态毛玻璃悬浮五标签底栏，从左到右固定为 **推荐｜精选｜搜索｜漫游｜我的**，带弹性缩放与触感反馈，五模块采用独立状态保活切换（`saveState/restoreState`）。
  - `FloatingMiniPlayerBar`：状态感知悬浮迷你播放横框，置于底栏正上方；只要存在活跃曲目（**播放或暂停状态**）即平滑升起，支持微缩进度条、播放/暂停、下一曲及点击展开全屏播放页。
- **升级 CI 工作流**：`.github/workflows/android-ci.yml` 增加 `:app:assembleDebug` 构建与 Debug APK 自动归档。

### 2. 当前累计已实现功能总览
- [x] 多模块 Gradle 工程、版本目录与 GitHub Actions APK 自动构建
- [x] 全链路结构化日志系统（Logcat + 本地 7 天轮转文件 + 内存流 + 自动脱敏）
- [x] 独立网易云直连协议引擎（EAPI 加密 + 7 大领域 API）
- [x] 加密 Cookie 持久化、偏好设置 DataStore 与 Room 本地数据库（账户/歌单/喜欢/历史/EQ/下载）
- [x] MD3 封面动态取色引擎 + iOS 26 Liquid Glass 原生毛玻璃组件库
- [x] 五大独立模块悬浮底栏 + 状态感知悬浮迷你播放横框框架
- [ ] Media3 后台音频播放引擎、高潮点加载、10 段原生 EQ 音效与歌曲/封面下载器（阶段 3）
- [ ] 五大业务模块完整页面与三合一账户登录（阶段 4）
- [ ] 全屏沉浸播放页（封面↔左上角持久歌词切换、评论发评、音质/红心/二级音效菜单）与应用内调试台（阶段 5）

### 3. 详细代码实现细节
| 模块 | 关键文件 | 核心职责与设计细节 |
| :--- | :--- | :--- |
| `:core:datastore` | `AndroidEncryptedSessionStore.kt`, `UserPreferencesRepository.kt`, `DataStoreModule.kt` | 使用 AES256-GCM MasterKey 加密保存 Cookie JSON，读写锁保证线程安全；Hilt `@Singleton` 绑定至 `:core:ncm-api` 的 `SessionStore` 接口。 |
| `:core:database` | `Entities.kt`, `Daos.kt`, `CloudMusicDatabase.kt` | `AccountDao.replacePlaylists()` 与 `replaceLikedTrackIds()` 使用 `@Transaction` 保证离线缓存原子刷新；`CustomEqPresetEntity` 以 CSV 存储 10 段频点增益并映射回 `EqPreset`。 |
| `:core:designsystem` | `DynamicColorEngine.kt`, `CloudMusicTheme.kt`, `LiquidGlass.kt`, `CommonUi.kt` | `animateColorScheme()` 以 550ms 渐变平滑切换歌曲主题色；`LiquidGlassSurface` 叠加 `hazeEffect(blurRadius, noiseFactor)` 与双线性渐变高光边框。 |
| `:app` | `CloudMusicApplication.kt`, `TopLevelDestination.kt`, `FloatingGlassBottomBar.kt`, `FloatingMiniPlayerBar.kt`, `CloudMusicAppRoot.kt` | `NavHost` 绑定 `Modifier.hazeSource(hazeState)`，使底层滚动列表实时穿透模糊于悬浮底栏与悬浮迷你播放横框之后。 |

### 4. 下一步计划
进入**阶段 3**：实现 `:core:audio`（Media3 `ExoPlayer` + `MediaLibraryService` 后台播放服务 + 队列/模式管理 + 音质切换回落 + 歌曲高潮点加载 + `DynamicsProcessing` 10 段原生 EQ/低音/环绕音效引擎）与 `:core:download`（歌曲多音质下载至 `Music/CloudMusicMD3` + 高清封面下载至系统相册）。

---

## v0.3.0 — 阶段 3：Media3 原生音频引擎、10 段 EQ 音效系统与歌曲/封面下载器（2026-12-18）

### 1. 本次更新内容（Changelog）
- **新增 `:core:audio` 原生播放与音效引擎模块**：
  - `AudioModule`：基于 Media3 `ExoPlayer` + `OkHttpDataSource` 构建音频管线，配置 `USAGE_MEDIA` 音频焦点自动处理与耳机拔出自动暂停（`handleAudioBecomingNoisy`）。
  - `CloudMusicPlaybackService`：继承 Media3 `MediaSessionService`，在 `AndroidManifest.xml` 中注册 `mediaPlayback` 前台服务，支持锁屏封面、通知栏播控与蓝牙线控。
  - `AudioEffectsController`：基于 Android 原生 `DynamicsProcessing`（API 28+）实现**真 10 段参量均衡器（31Hz–16kHz）**，并叠加 `BassBoost` 低音增强与 `Virtualizer` 声场环绕，动态绑定至 ExoPlayer `audioSessionId`。
  - `PlayerController`：统一维护 `PlayerState`、`LyricDocument` 与 `AudioEffectConfig` 响应式状态流；支持播放队列、列表循环/随机/单曲循环、**无缝音质热切换**（保持当前播放进度秒切音质）、切歌并行加载**高潮点（Chorus）与歌词**、优先命中本地已下载音频离线播放、自定义 EQ 预设保存。
- **新增 `:core:download` 歌曲与高清封面下载器模块**：
  - `MediaDownloadManager`：基于 Android Scoped Storage（`MediaStore` + `IS_PENDING` 原子写入）实现多音质歌曲下载至 `Music/CloudMusicMD3` 并落库 Room，支持实时下载进度流 `StateFlow`；同时实现高清原图封面一键保存至系统相册 `Pictures/CloudMusicMD3`。
- **升级 `:app` 主入口**：
  - `MainActivity` 接入 `PlayerController`，实时监听当前播放歌曲封面并通过 Coil 3 + `DynamicColorEngine` 异步提取主色，驱动全局 MD3 动态主题色随曲而变。

### 2. 当前累计已实现功能总览
- [x] 多模块 Gradle 工程与 GitHub Actions Debug APK 自动构建
- [x] 全链路结构化日志系统（Logcat + 本地 7 天轮转文件 + 内存流 + 自动脱敏）
- [x] 独立网易云直连协议引擎（EAPI 加密 + 7 大领域 API）
- [x] 加密 Cookie 持久化、偏好设置 DataStore 与 Room 本地数据库
- [x] MD3 封面实时动态取色主题 + iOS 26 Liquid Glass 原生毛玻璃组件库
- [x] 悬浮五标签底栏 + 状态感知悬浮迷你播放横框
- [x] Media3 后台播放服务、队列管理、无缝音质热切换、高潮点与歌词并行加载
- [x] Android 原生 `DynamicsProcessing` 10 段均衡器 + 8 套预设音效 + 自定义 EQ 持久化
- [x] 多音质歌曲下载（`Music/CloudMusicMD3`）与高清封面下载（`Pictures/CloudMusicMD3`）
- [ ] 五大业务模块完整页面（推荐、精选、搜索含歌单内搜索、漫游、我的含三合一登录与全量账户资料）（阶段 4）
- [ ] 全屏沉浸播放页（封面↔左上角持久歌词切换、高潮点进度条、评论发评、二级音效菜单）与应用内调试台（阶段 5）

### 3. 详细代码实现细节
| 模块 | 关键文件 | 核心职责与设计细节 |
| :--- | :--- | :--- |
| `:core:audio` | `fx/AudioEffectsController.kt` | 创建 10 频段 `DynamicsProcessing.Config`，在 `onAudioSessionIdChanged` 时安全绑定；支持 -12dB ~ +12dB 实时调节，异常时自动降级并写入 `core:audio:fx` 日志。 |
| `:core:audio` | `service/CloudMusicPlaybackService.kt`, `di/AudioModule.kt` | 单例 `ExoPlayer` 由 Hilt 注入服务与控制器共享，保证前后台无缝衔接；`OkHttpDataSource` 携带网易云标准 Referer/UA 避免 CDN 403。 |
| `:core:audio` | `PlayerController.kt` | `loadAndPlay()` 使用协程并发拉取 `fetchChorusSegments` 与 `fetchLyrics`，同时优先检查 `DownloadDao` 离线缓存；`setPreferredQuality()` 记录 `exoPlayer.currentPosition` 后无缝切换高音质流。 |
| `:core:download` | `MediaDownloadManager.kt` | 采用 16KB 流式拷贝 + `IS_PENDING = 1 -> 0` 事务写入 `MediaStore`，失败自动清理残留占位文件；`downloadCoverImage()` 将封面直接写入系统相册。 |

### 4. 下一步计划
进入**阶段 4**：落地五大独立业务功能模块（`:feature:recommend`、`:feature:discover`、`:feature:search`、`:feature:roam`、`:feature:profile`），包含三合一登录、账户全量档案与持久化、歌单详情页 + 歌单内实时搜索、全网多维搜索与私人漫游 FM。

---

## v0.4.0 — 阶段 4：五大独立业务模块、三合一登录与全量账户持久化（2026-12-18）

### 1. 本次更新内容（Changelog）
- **新增 `:feature:recommend` 推荐模块与通用歌单详情页**：
  - 实现每日推荐 Hero 卡片、专属雷达歌单、宝藏推荐歌单与每日精选单曲预览；
  - 实现通用 `PlaylistDetailScreen`（兼容普通歌单、每日推荐 `-1L`、音乐网盘 `-2L`），内置**歌单内实时搜索栏**（按歌名/歌手/专辑本地瞬时筛选，不中断当前播放）。
- **新增 `:feature:discover` 精选模块**：
  - 实现官方排行榜横向卡片与 10 大场景分类筛选（`FilterChip`）+ 双列精选歌单网格。
- **新增 `:feature:search` 全网搜索模块**：
  - 实现热搜榜、输入防抖联想词、Room 持久化搜索历史（支持一键清空）以及「单曲 / 专辑 / 歌手 / 歌单」四维 Tab 搜索。
- **新增 `:feature:roam` 私人漫游模块**：
  - 实现沉浸式流光背景私人 FM 卡片，支持自动续拉歌单队列、不喜欢（移入垃圾桶）、账户级红心喜欢与播控切换。
- **新增 `:feature:profile` 我的与账户中心模块**：
  - 实现 Offline-First `AccountRepository`：启动即读 Room 本地缓存，后台静默同步全量账户档案、歌单与喜欢列表；
  - 实现三合一登录弹窗：官方 App 扫码登录（ZXing 本地渲染二维码 + 2 秒轮询自动登录）、手机号 + 短信验证码登录（含 60 秒倒计时）、手动导入 Cookie 校验登录；
  - 完整展示用户头像、昵称、**黑胶 VIP 专属徽章**（仅 VIP 显示）、等级 `Lv.X`、关注数、粉丝数、听歌总时长、我喜欢的音乐、专属每日推荐、音乐网盘、本地已下载数量及全部自建/收藏歌单。
- **接入 `:app` 路由总装**：
  - 悬浮液态玻璃五标签底栏（**推荐｜精选｜搜索｜漫游｜我的**）全部接入真实独立业务模块，并支持无缝跳转至带歌单内搜索的 `PlaylistDetailScreen`。

### 2. 当前累计已实现功能总览
- [x] Gradle 多模块工程、日志系统、独立 EAPI 协议内核
- [x] 加密 Cookie 持久化、Room 数据库与 MD3 × iOS 26 液态毛玻璃设计系统
- [x] Media3 后台音频引擎、10 段原生 EQ 音效、高潮点与歌词加载、歌曲/封面下载器
- [x] 推荐模块（每日推荐、雷达歌单、推荐歌单）
- [x] 精选模块（官方排行榜、分类筛选精选歌单）
- [x] 搜索模块（全网多维搜索 + 歌单内实时搜索）
- [x] 漫游模块（私人漫游 FM、不喜欢、账户红心）
- [x] 我的模块（扫码/验证码/Cookie 三合一登录、全量账户数据持久化、VIP/等级/关注/粉丝/听歌时长/网盘/歌单）
- [ ] 全屏沉浸播放页（封面↔左上角持久歌词同屏形变、高潮点进度条、一级界面音质/红心/下载/评论发评、二级菜单下载封面/10段调音效/预设音效）与应用内开发者调试日志台（阶段 5）

### 3. 详细代码实现细节
| 模块 | 关键文件 | 核心职责与设计细节 |
| :--- | :--- | :--- |
| `:feature:recommend` | `RecommendViewModel.kt`, `RecommendScreen.kt` | `PlaylistDetailUiState.filteredTracks` 在内存内对歌单做无感过滤；点击筛选结果仍将完整歌单传入 `PlayerController` 保持队列连续性。 |
| `:feature:discover` | `DiscoverViewModel.kt`, `DiscoverScreen.kt` | 并发拉取官方排行榜与分类歌单；分类切换时仅刷新歌单网格不重载榜单。 |
| `:feature:search` | `SearchViewModel.kt`, `SearchScreen.kt` | 输入联想内置 250ms 防抖协程；搜索提交同步写入 `SearchHistoryDao`。 |
| `:feature:roam` | `RoamViewModel.kt`, `RoamScreen.kt` | 队列剩余 ≤ 2 首时后台静默预加载下一批 FM 曲目，保持漫游不断流。 |
| `:feature:profile` | `AccountRepository.kt`, `ProfileViewModel.kt`, `ProfileScreen.kt` | `AccountRepository.toggleTrackLike()` 采用乐观更新 + Room 同步 + 失败回滚；`ProfileViewModel` 使用 `ZXing QRCodeWriter` 在 `Dispatchers.Default` 生成二维码 `Bitmap`。 |

### 4. 下一步计划
进入最终阶段 **阶段 5**：实现 `:feature:player`（全屏沉浸播放界面：大封面主导、高潮点发光进度条、点击封面/空白处同屏内封面平滑收缩至左上角持久停靠并展开同步歌词、一级界面音质切换/账户级喜欢/下载歌曲/评论区与应用内发表评论、二级菜单下载高清封面/10段原生调音效/预设音效库）与 `:feature:devtools`（应用内实时日志调试台，支持按模块与级别过滤、关键字检索、一键复制/分享 `.log` 文件）。

---

## v0.5.0 — 阶段 5：全屏沉浸播放界面、二级音效与评论系统、应用内调试日志台（2026-12-18）

### 1. 本次更新内容（Changelog）
- **新增 `:feature:player` 全屏沉浸播放界面模块**：
  - **封面主导 ↔ 左上角持久停靠 + 歌词同屏无缝切换**：基于 Compose `SharedTransitionLayout` + `spring()` 物理动效，点击封面或播放界面空白区域，封面在同一界面内平滑收缩并持久固定于左上角，下方展开逐行/翻译同步歌词（支持点击任意歌词跳转进度），再次点击平滑回归大封面态。
  - **高潮点（Chorus）发光进度条与完整播控**：在进度条轨道上绘制歌曲高潮片段高亮标记，提供「✦ 跳转高潮」一键直达入口；集成上一曲、播放/暂停、下一曲、顺序/随机/单曲循环切换与播放队列抽屉。
  - **一级界面直达交互**：账户级红心喜欢（直连网易云账户并同步 Room）、音质无缝热切换弹窗、歌曲下载、歌曲评论区弹窗（支持推荐/最热/最新排序、点赞、楼层回复及**应用内直接发表评论与回复**）。
  - **二级菜单实用工具**：一键下载高清歌曲封面至系统相册（`Pictures/CloudMusicMD3`）、10 段原生参量均衡器调节（31Hz–16kHz + 重低音 + 3D 环绕声场）、8 套内置预设音效一键应用与自定义音效持久化保存。
- **新增 `:feature:devtools` 应用内开发者调试日志台**：
  - 实时订阅 `CloudLogger.memorySink.entries`，支持按日志级别（`DEBUG/INFO/WARN/ERROR`）与模块 Tag/关键字筛选、一键复制、清空以及通过系统 Share Sheet 导出日志文本。
- **完成 `:app` 全链路总装**：
  - 悬浮迷你播放横框点击平滑弹出 `FullPlayerScreen` 全屏覆盖层；「我的」右上角调试图标直达 `DevToolsScreen`。

### 2. 当前累计已实现功能总览（全部 5 个阶段已完成）
- [x] 多模块 Gradle 工程与 GitHub Actions 自动构建 Debug APK
- [x] 全链路结构化日志系统（Logcat + 本地 7 天文件轮转 + 应用内实时调试台 + 自动脱敏）
- [x] 独立实现的网易云直连协议引擎（EAPI 加密，零第三方服务器，7 大领域 API）
- [x] 三合一登录（扫码 / 手机验证码 / 导入 Cookie）与全量账户数据持久化（VIP 徽章、等级、听歌总时长、关注/粉丝、喜欢、歌单、音乐网盘）
- [x] MD3 封面实时动态取色 + iOS 26 Liquid Glass 原生毛玻璃视觉体系
- [x] 悬浮液态玻璃五标签底栏（推荐｜精选｜搜索｜漫游｜我的）互不干扰保活切换 + 状态感知悬浮迷你播放横框
- [x] 全网多维搜索 + 歌单内实时搜索
- [x] Media3 后台播放服务、高潮点进度条、无缝音质热切换、10 段原生 `DynamicsProcessing` EQ 与预设音效
- [x] 沉浸播放页（封面 ↔ 左上角持久封面 + 同步歌词）、账户级喜欢、评论区与应用内发评、歌曲下载与高清封面下载

### 3. 详细代码实现细节
| 模块 | 关键文件 | 核心职责与设计细节 |
| :--- | :--- | :--- |
| `:feature:player` | `PlayerViewModel.kt`, `FullPlayerScreen.kt`, `PlayerSheets.kt` | 使用 `SharedTransitionLayout` 共享键 `"album_cover"` 实现封面大尺寸与左上角 `56.dp` 持久小图之间的弹性形变；`ChorusProgressSection` 通过 `Canvas` 在 `Slider` 底层绘制高潮点区间；`CommentsSheetContent` 底部内置发评/回复输入框。 |
| `:feature:devtools` | `DevToolsScreen.kt` | 倒序展示实时日志流，按级别着色（`ERROR` 红、`WARN` 黄、`INFO` 蓝、`DEBUG` 绿），调用 `CloudLogger.memorySink.exportAsText()` 实现一键复制与系统分享导出。 |
| `:app` | `CloudMusicAppRoot.kt` | 将 `FullPlayerScreen` 作为顶层 `AnimatedVisibility` 垂直滑入覆盖层挂载，确保展开/收起播放页时不破坏底层五大模块的滚动位置与导航栈。 |

### 4. 构建与真机验证指引
- **方式 A（Android Studio 本地编译）**：直接用 Android Studio Ladybug+ 打开 `/storage/emulated/0/Download/Cloudmusic1/`，等待 Gradle Sync 后运行 `:app` 即可。
- **方式 B（GitHub Actions 云端自动出包）**：将目录推送至 GitHub 仓库，`.github/workflows/android-ci.yml` 将自动执行 JVM 单元测试并编译产出 `cloudmusic-md3-debug-apk` 可直接下载安装至 Android 10–15 真机。

---

## v0.5.1 — 本地真机首次全量编译通过（2026-12-18）

### 1. 本次更新内容（Changelog）
- **修复 3 处全模块联编问题并成功产出 Debug APK**：
  - `core/ncm-api/build.gradle.kts`：将 `okhttp` 由 `implementation` 调整为 `api`，解决 `:core:datastore` 构造 `NcmClient` 默认参数时的类路径可见性问题。
  - `core/designsystem/.../LiquidGlass.kt` 与 `app/.../CloudMusicAppRoot.kt`：适配已锁定版本 `Haze 1.1.1` 的 `haze()` 与 `hazeChild()` 修饰符签名。
  - `core/audio/.../PlayerController.kt`：将跨模块 `state.currentTrack` 提取为局部变量后再判空调用，消除 Kotlin 跨模块属性智能转换限制。
- **手机本地 Termux 原生编译打通**：配置北外镜像源 `openjdk-17` + 原生 ARM64 `aapt2` + Gradle 8.11.1 + Android SDK 35，305 个构建任务全部通过，产出 **69 MB** 的 `CloudMusicMD3-debug.apk`。

---

## v0.6.0 — 根治全部闪退 + iOS 26 液态玻璃底栏与全站视觉动效重构（2026-12-18）

### 1. 本次更新内容（Changelog）
- **彻底修复三大闪退根因**：
  1. **点击「漫游」「我的」闪退**：根因是页面内卡片在 `NavHost`（已挂载 `Modifier.haze(hazeState)`）内部再次调用 `LiquidGlassSurface`（即 `hazeChild(hazeState)`），触发 Haze 自引用递归崩溃。已拆分出零递归的 `FrostedCard` 供页面内使用，真实 `hazeChild` 仅作用于外层悬浮底栏与悬浮迷你播放横框。
  2. **听歌约 5 秒后闪退**：根因是在未绑定 `MediaController` 时直接调用 `startForegroundService()` 启动 `MediaSessionService`，在 Android 12–15 上触发 `ForegroundServiceDidNotStartInTimeException`。已移除不安全的裸启动调用，确保播放稳定持久。
  3. **硬件位图取色潜在崩溃 + 崩溃日志落盘**：`MainActivity` 对 Coil 解码的 `HARDWARE` 位图做 `ARGB_8888` 安全拷贝后再取色；`CloudMusicApplication` 挂载全局未捕获异常处理器，发生异常自动保存 `last_crash.log`。
- **修复深色模式黑字不可见与歌单圆角裁字**：
  - `CloudMusicAppRoot` 根部包裹 `Surface(color = background, contentColor = onBackground)`，彻底解决歌单详情页标题、返回键及刷新按钮变黑的问题；
  - `PlaylistCoverCard` 移除外层 `Column` 圆角裁剪（仅裁剪封面图），彻底解决歌单标题被圆角遮挡问题，并新增封面右上角磨砂播放量角标与 `bounceClick` 弹性按压动效。
- **重塑 iOS 26 真通透液态毛玻璃悬浮底栏与迷你播放横框**：
  - 底栏大幅收窄居中（最大宽度 `316.dp`），底色由浑浊的 62% 灰降为 **22% 晶体通透着色 + 34dp 实时高斯模糊 + 镜面高光折射描边**，激活态改为液态玻璃内透镜（Liquid Lens）替代生硬色块。
- **全面提升推荐页、精选页、歌单详情页与搜索页质感**：
  - **推荐页**：升级为「每日推荐（日历卡片）+ 私人漫游」双列 Bento Hero 卡片 + 专属/宝藏歌单轮播 + 无需登录即可播放的「新歌速递」（新增 `/api/personalized/newsong`）+ 双列精选歌单网格，消除底部大片空白；
  - **精选页**：移除廉价大色块榜单，改版为精致横向磨砂风向榜卡片 + 分类精选网格；
  - **歌单详情页**：新增顶部高斯模糊全幅封面背景渐变；
  - **搜索页**：补齐 `/api/search/hot` 兜底与 `/api/search/defaultkeyword/get` 动态热词占位，热搜升级为双列磨砂卡片榜单（Top 3 高亮排名）。

---

## v0.7.0 — 全方位交互打磨、性能去卡顿、设置中心、他人/歌手主页与无爆音 EQ（2026-12-18）

### 1. 本次更新内容（Changelog）
- **性能去卡顿**：`MainActivity` 改为仅订阅 `coverUrl`（`distinctUntilChanged`），`FloatingMiniPlayerBar` 独立局部订阅播放进度，彻底避免每 200ms 播放进度触发整棵页面树与 Haze 重绘；同时优化 Haze 模糊半径与噪点参数提升高刷帧率。
- **黄金比例（$\phi \approx 1.618$）悬浮底栏与烟熏毛玻璃**：底栏与迷你播放横框宽度按 $1/\sqrt{\phi} \approx 78.6\%$、高度 `60dp`、65% 烟熏毛玻璃通透度重新精调，彻底解决底层文字透穿干扰问题。
- **漫游页自动隐藏悬浮迷你播放条**：漫游本身即沉浸播控页，不再底部叠加多余横框。
- **本地下载中心 + 下载音质 + 同步下载离线歌词**：打通「我的 → 本地已下载」完整页面，支持独立选择下载音质、下载歌曲时同步落库离线歌词（Room v2），断网播放依然完整显示同步歌词。
- **修复播放页空白区误跳歌词 & 侧滑返回直接退应用**：
  - 封面态下仅点击封面本身切入歌词，点击空白区域不再误触；歌词态点击左上角封面行平滑回归；
  - 接入 `BackHandler(enabled = showFullPlayer)`，手机侧边栏返回手势平滑收起播放页。
- **无爆音 10 段均衡器**：移除标题下的多余引擎副标题，并将 `DynamicsProcessing` 保持常开 + 120ms 8 步平滑斜坡过渡增益，彻底消除开关 EQ 时的爆音。
- **全新评论区（对标官方深色样式 + 无限滚动翻页）**：实现 `评论(N)` + `推荐/最热/最新` 下划线切换、头像/昵称直达他人主页、无限上拉自动分页加载、底部圆角发评栏。
- **歌单右上角搜索与筛选排序**：歌单内搜索收归右上角动画展开，新增「全部 / 免费可播 / VIP 专属」筛选与「默认 / 按歌名 / 按歌手」排序。
- **他人主页 & 歌手主页 & 搜索用户**：搜索新增「用户」Tab；支持从评论区/搜索进入他人主页，从播放页二级菜单/歌手名/搜索进入歌手主页听其热门歌曲。
- **完整设置中心（含自定义开屏图片）**：支持系统相册选取并预览自定义开屏图片（冷启动 1.5s 渐隐展示）、深浅/系统主题切换、封面动态取色开关、播放/下载音质、自动保存歌词、一键清缓存与调试日志台入口。
- **全站 Spring 动效升级**：歌单/歌手/用户/下载/设置页全面接入弹性滑动缩放转场与列表 `animateItem()` 动效。

---

## v0.8.0 — 动效物理引擎重构、评论楼层与无限翻页、歌手专辑页与播放/歌单交互精修（2026-12-18）

### 1. 本次更新内容（Changelog）
- **封面与歌词 100% 触控隔离**：封面态下点击封面或任意空白区域均可切入歌词，且在切入/切出过渡动画期间（`transition.isRunning`）自动锁定歌词行点击，彻底杜绝封面页误触跳转歌词进度。
- **高端 Q 弹物理动效体系（`MotionSpecs.kt`）**：
  - 所有按压缩放升级为纯 GPU `graphicsLayer`（零重新布局、不掉帧）；
  - 悬浮底栏升级为**物理滑行液态透镜**（`lensGlideSpring` 在 5 个标签间弹性滑移）；
  - 全站二级页（歌单/歌手/专辑/用户/下载/设置）升级为 **iOS/MD3 视差弹性滑动转场**（入场右侧滑入 + 出场 `-20%` 视差微缩）；
  - 播放页封面新增播放/暂停弹性呼吸缩放（暂停微缩至 `0.90f`，播放 Q 弹回弹至 `1.0f`）。
- **底栏宽于歌栏的阶梯比例**：底栏宽度调整为 `86%`（最大 `344dp`），上方迷你歌栏收窄为 `72%`（最大 `286dp`），层次更协调。
- **修复部分歌手主页空白**：`AccountApi.fetchArtistDetail` 新增 `/api/artist/head/info/get` 与 `/api/v1/artist/songs` 双重兜底，并增加加载失败重试按钮。
- **新增歌手专辑页与专辑详情页**：歌手主页新增「热门单曲 / 专辑」双 Tab（接入 `/api/artist/albums/{id}`），点击任意专辑（及搜索页专辑结果）均可进入 `AlbumDetailScreen`（接入 `/api/v1/album/{id}`）完整收听。
- **彻底修复评论无限翻页与楼层回复展开**：
  - 补齐 `/api/v2/resource/comments` 的 `cursor` 分页参数（含 `normalHot#offset`），评论面板启用 `skipPartiallyExpanded = true` 全高展开，支持顺畅无限上拉加载全部评论；
  - 接入 `/api/resource/comment/floor/get`，点击「── 展开 N 条回复 ›」可进入楼层回复页查看全部回复、继续翻页并直接回复楼主。
- **修复歌单进播放页返回直接退出歌单**：将 `BackHandler` 移入位于 `NavHost` 之后的 `FullPlayerScreen` 内部（利用 Compose LIFO 优先级），侧滑返回仅收起播放页，完整保留底层歌单状态。

---

## v0.9.0 — 漫游直变完整播放器、多歌手拆分、iOS 打开应用缩放动效与自定义下载目录（2026-12-18）

### 1. 本次更新内容（Changelog）
- **漫游页升级为直接完整的歌曲播放界面**：内置封面 ↔ 左上角持久封面 + 同步歌词切换、实时可拖拽进度条、不喜欢/红心/播放暂停/下一曲以及右上角直达完整评论与音效面板。
- **彻底解决多歌手合并导致的歌手主页空白**：
  - 本地离线下载曲目落库 `artistsJson`（Room v3），完整保留每位独立歌手的真实 ID 与名字；
  - 播放页点击多歌手名称弹出**多歌手选择弹窗**（单歌手直跳，多歌手逐一可选），二级菜单过滤无效 ID 并列出每位独立歌手。
- **歌单 & 专辑接入 iOS 打开应用式缩放弹出动效**：入场从 `0.72f` 弹性放大绽放（背景同步微放 `1.06f` 淡出），退场利落缩放回收。
- **自定义下载文件夹 + 净化下载页**：
  - 设置页新增基于 Android SAF (`OpenDocumentTree`) 的**下载保存文件夹选择器**（支持持久化读写授权与恢复默认）；
  - 「本地已下载」页面彻底移除顶部设置卡片，专注简洁的离线曲库管理。
- **修复点击当前正在播放歌曲从头重播**：`PlayerController.playTracks()` 命中当前活跃曲目时保留当前播放进度（暂停态则续播，播放态不打断）。
- **二级回复点赞 + 防误划关闭**：楼层回复每条评论新增可点赞按钮与实时点赞数；评论区与回复页关闭下滑误触隐藏（`confirmValueChange`），顶部新增明确关闭按钮 `✕`。

---

## v1.0.0 — 漫游与播放页完全统一、iOS 开合缩放动效、自定义 MD3 主题色与开屏图修复（2026-12-18）

### 1. 本次更新内容（Changelog）
- **歌单/专辑进出双向 iOS 打开应用缩放动效**：重构 `NavHost` 的 `exitTransition` 与 `popEnterTransition` 判断，点击进入歌单/专辑时页面从 `0.55f` 丝滑放大绽放（`360ms`，底页同步微放至 `1.14f` 淡出），退出歌单/专辑时双向反向缩放回收，观感清晰丝滑。
- **二级菜单多歌手精简合并**：2 位及以上合作歌手时，二级菜单仅显示 1 条简洁的「查看歌手（共 N 位）」，点击弹出独立歌手选择弹窗，不再拉长菜单。
- **漫游页与普通播放界面 100% 一模一样**：`FullPlayerScreen` 新增 `isRoamMode` 模式并直接驱动「漫游」Tab，完整拥有封面↔左上角歌词切换、高潮点进度条、账户红心、音质切换、下载、评论区与楼层回复、10 段 EQ 音效、二级菜单以及 FM 不喜欢/切歌。
- **彻底修复自定义开屏图不显示的竞态 Bug**：`MainActivity` 改为等待 DataStore 真实配置发射（`initialValue = null`）后再判定开屏倒计时（展示 1.6 秒并支持右上角「跳过」），不再被首帧空值提前关闭。
- **新增 MD3 自定义主题色选择器**：设置 → 外观与个性化新增 10 套精选 Material You 主题色块（云音乐红/樱花粉/极光紫/星辰靛/晴空蓝/薄荷青/森野绿/琥珀金/落日橙/雾霭灰），支持在「封面动态取色」与「自选固定 MD3 主题色」间一键自由切换。

---

## v1.1.0 — 自定义应用图标、原生媒体通知栏卡片、加宽歌栏与歌手弹窗头像（2026-12-18）

### 1. 本次更新内容（Changelog）
- **应用桌面图标替换**：将项目根目录中的 `knockout-1797601232209.png` 接入 `mipmap-xxxhdpi/ic_launcher.png` 与 `ic_launcher_round.png`，并在 `AndroidManifest.xml` 中正式启用。
- **启用原生 Android 媒体通知栏卡片与锁屏播控**：
  - `PlayerController` 通过 Media3 标准 `MediaController.Builder(context, SessionToken)` 安全绑定至 `CloudMusicPlaybackService`（无 `ForegroundServiceDidNotStartInTimeException` 风险），播放时自动在系统通知栏与锁屏展示带封面、进度条、切歌、暂停的原生媒体卡片，点击卡片直达应用；
  - `MainActivity` 在 Android 13+（API 33+）启动时自动申请 `POST_NOTIFICATIONS` 通知权限。
- **加宽悬浮迷你歌栏**：`FloatingMiniPlayerBar` 宽度由 `72% (286dp)` 扩充至 `81% (322dp)`，歌名与歌手展示更舒展，同时仍略窄于下方 `86% (344dp)` 底栏保持阶梯美感。
- **歌手选择弹窗展示真实歌手头像**：`PlayerViewModel` 新增 `resolveArtistAvatars()` 异步懒加载并缓存每位歌手的真实头像，`ArtistPickerSheetContent` 以圆形头像展示每位合作歌手。

---

## v1.2.0 — 动效引擎彻底重构、全量 Release ART 优化与设置化动效控制（2026-12-18）

### 1. 本次更新内容（Changelog）
- **根治卡顿与「首次动画吞帧」**：
  - 改用 **`assembleRelease`（非 Debuggable，以调试签名兼容无缝覆盖安装）**：开启 Android ART AOT 原生编译与 Compose Release 运行时，彻底消除 Debug 模式首次进入页面时 JIT 编译耗时吃掉整段动画的顽疾，**首次点击即丝滑满帧**；
  - `CloudMusicAppRoot` 仅在悬浮玻璃栏可见且未展开全屏播放页时挂载 `Modifier.haze()`，并把模糊半径优化为 GPU 友好的 `16dp`；
  - `PlaylistDetailScreen` 顶部模糊头图改为先以 `120px` 解码再做 `18dp` 模糊，GPU 模糊开销降低两个数量级。
- **彻底重构动效模块（`MotionConfig` + `LocalMotionConfig`）**：
  - 引入 Apple 风格五次缓出曲线 `CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)`，默认启用**「优雅舒缓（1.35x）」**节奏（约 450–520ms），进出歌单的 iOS 缩放、底栏透镜滑行、播放页弹入均优雅舒展、肉眼清晰可赏。
- **设置中心新增「动效与流畅度」完整配置面板**：
  - **动画节奏**：优雅舒缓 / 标准灵动 / 疾速轻快 / 精简极速（实时生效，无需重启）；
  - **歌单/专辑打开动效**：iOS 应用缩放 / 视差弹性滑移 / 柔和淡入；
  - **实时液态毛玻璃模糊开关**：支持关闭实时模糊换取极致高刷省电体验；
  - **Q 弹按压缩放反馈开关**。

---

## v1.3.0 — 纯正 Google Material Design 3 回归、通知栏下一曲与搜索热词回车直搜（2026-12-18）

### 1. 本次更新内容（Changelog）
- **全面回归纯正 Google Material Design 3（Material You）**：
  - 彻底移除 iOS 毛玻璃与 Haze 实时模糊，悬浮底栏、悬浮迷你歌栏与全站卡片统一采用标准 MD3 Tonal Elevation 容器（`surfaceContainerHigh` / `surfaceContainerLow`）与 `secondaryContainer` 滑行指示胶囊，深浅主题自适应、零 GPU 模糊开销，流畅度拉满。
- **修复通知栏与锁屏媒体卡片无法点击「下一首」**：
  - `CloudMusicPlaybackService` 通过 Media3 `ForwardingPlayer` 完整向系统声明 `COMMAND_SEEK_TO_NEXT` 与 `COMMAND_SEEK_TO_PREVIOUS` 并将回调直连至 `PlayerController.skipNext()` / `skipPrevious()`，通知栏与锁屏卡片完整展示「上一首 / 播放暂停 / 下一首」并即时生效。
- **修复搜索输入框热词占位回车无法搜索**：
  - `SearchViewModel.submitSearch()` 在输入为空时自动回落使用当前热词推荐（如 `Episode 33`），同时回车/搜索键自动收起软键盘并立刻出结果。
- **固化最优动效配置并精简设置页**：
  - 移除设置中的「动效与流畅度」卡片，永久固化为您选定的「标准灵动节奏 + 视差弹性滑移 + Q 弹按压缩放反馈」。

---

## v1.3.1 — 彻底移除突兀白边，精调纯正 MD3 Tonal Surface 阶梯（2026-12-18）

### 1. 本次更新内容（Changelog）
- **全面移除所有卡片、底栏、歌栏与封面的残留白边**：按照 Google Material Design 3 官方规范，Filled/Elevated 卡片与悬浮导航栏完全取消描边（`border = null`）。
- **重调纯正 MD3 Tonal Surface 阶梯**：拉大 `background` → `surfaceContainerLow` → `surfaceContainer` → `surfaceContainerHigh` → `surfaceContainerHighest` 的温润色调与明度层级（带主色微染），无需任何边框即可呈现干净高级的原生 Material You 层次感。


---

## v0.1 — 封面高清修复、逐字歌词与罗马音/粤语注音、网盘上传与容量、可预览进度条样式及听歌统计校准（2026-12-18）

### 1. 本次更新内容（Changelog）
1. **彻底修复歌单与封面图片模糊问题**：
   - `JsonParsers.normalizeHttps()` 自动剥离网易云接口附带的低清 `?param=140y140` / `?param=200y200` 缩略图参数；
   - `:core:designsystem` 新增 `sizedNcmImageUrl(url, sizePx)` 工具，按场景精准请求网易云 CDN 高清图（歌单卡片 `600×600`、播放页大封面 `1080×1080`、歌单头图 `480×480`、歌曲列表 `240×240`），并配合 Coil `crossfade(true)` 呈现清晰锐利的视觉质感。
2. **逐字变亮歌词（YRC Karaoke）+ 播放页一级罗马音 / 粤语注音开关**：
   - `:core:model` 扩展 `LyricWord`、`LyricLine.words`、`LyricDocument.hasRomanization`、`LyricDocument.isVerbatim`；
   - `SongAndLyricApi` & `LyricParser` 完整解析 `/api/song/lyric/v1` 返回的 `yrc`（逐字时间戳）、`ytlrc`/`tlyric`（翻译）与 `yromalrc`/`romalrc`（日语罗马音 / 粤语注音）；对无 `yrc` 的纯 `lrc` 曲目自动生成字符级平滑时间轴，全曲库实现流畅逐字扫光变亮；
   - `PlayerController` 播放进度轮询提速至 `60ms`，歌词逐字变亮更丝滑；
   - `FullPlayerScreen` 一级操作栏与歌词顶部均新增「**音**（罗马音/粤语注音）」与「**译**（中文翻译）」胶囊开关，罗马音优雅悬浮于原歌词上方并随当前句进度同步点亮，状态持久化至 DataStore。
3. **安全合规的单曲音乐网盘上传（含歌词）+ 容量可视化**：
   - `AccountApi.uploadSingleCloudTrack()` 通过 `Mutex` 严格串行化单曲上传，校验音频格式与大小上限（≤ 180 MB），完整遵循网易云官方 PC 客户端协议（MD5 秒传校验 → NOS 令牌 → LBS 节点探测 + 规范 `$bucket/$encodedKey` 直传 → 写入元信息 → 发布云盘 → 可选 `/api/cloud/lyric/update` 绑定本地 `.lrc` 歌词）；
   - 网盘详情页新增 `CloudDiskQuotaCard` 展示「已用容量 / 总容量」与 MD3 进度条，并在右下角提供仅限网盘页显示的纯正 MD3 无字圆形悬浮球（FAB），点击弹出单曲上传表单（自动读取音频标签 + 支持附加 `.lrc` 歌词）。
4. **顶部灵动岛式胶囊提示（Top Dynamic Pill）+ 播放进度条样式预览**：
   - `:core:designsystem` 新增全局 `TopDynamicPillHost` 与 `DynamicIslandNotifier`，歌曲开始下载、下载完成、高清封面保存、网盘开始上传与上传完成均从屏幕顶部以 Q 弹动效滑落胶囊提示（同时后台保留系统下载通知），彻底告别底部弹窗遮挡；
   - `:core:designsystem` 新增共享组件 `Md3MusicProgressBar`，提供 3 套纯正 MD3 风格：**经典胶囊（CAPSULE）**、**极简细线（MINIMAL）**、**律动柱状（EQUALIZER）**，保留高潮区间段高亮显示（使用当前 MD3 主题色）；
   - `SettingsScreen` 内置动态实时预览卡片，歌词「音 / 译」开关收敛至歌词页顶部并静默切换。
5. **校准「我的」页面听歌数据**：
   - 移除 `AccountApi` 中用 `listenSongs * 210` 虚构的估算时长，改为精准读取网易云真实返回的 `listenSongs`（累计听歌首数，与官方客户端完全一致；若服务端提供真实 `listenTime` 则自动切换显示真实时长）。
6. **版本重置为 `v0.1`**：
   - `app/build.gradle.kts` 更新为 `versionCode = 1`、`versionName = "0.1"`，设置页关于信息同步为 `v0.1`。

### 2. 当前累计完整能力一览
- **设计语言**：纯正 Google Material Design 3（Material You），支持封面实时动态取色与 10 套自选主题色、4 种可预览播放进度条样式、自定义开屏图片。
- **核心播放**：Media3/ExoPlayer 后台播放、原生系统通知栏与锁屏播控（上一首/播放暂停/下一首）、高潮点标记与一键跳转、逐字变亮歌词 + 罗马音/粤语注音 + 中文翻译、多音质无缝热切换、无爆音 10 段 EQ 与自定义音效预设。
- **账户与内容**：扫码/验证码/Cookie 登录、Room + 加密存储持久化、每日推荐、精选广场、全网搜索（单曲/歌单/歌手/专辑/用户）与歌单内搜索筛选、歌手主页（热门歌曲+专辑）、他人主页、歌曲评论与楼层回复点赞、本地下载（含离线歌词与自定义 SAF 目录）、音乐网盘容量查看与本地音频上传。

### 3. 代码清理与正式更名（CloudMaterial v0.1）
- 应用名称正式更名为 **`CloudMaterial`**（`app_name` 与设置关于页同步更新）。
- 彻底移除已废弃的 `dev.chrisbanes.haze` 依赖与全部残留引用（`LocalHazeState`、`HazeState` 等），精简 APK 依赖树。
- 删除已废弃的独立漫游页 `RoamScreen.kt`、废弃的动画设置选项死代码（`UserPreferencesRepository`、`SettingsViewModel`、`MotionSpecs` 死分支）、未调用冗余方法及全部未使用的 `import`。

### 4. 交互完善与注释中文化（CloudMaterial v0.1）
- **全代码库注释中文化**：全项目 125 处英文注释统一替换为简短、规范的中文开发注释。
- **修复云盘附带歌词上传失败**：
  - 选定本地音频后立即暂存至缓存目录，彻底避免二次切出选择 `.lrc` 歌词时 Android 临时 URI 权限失效；
  - 歌词读取自动兼容 UTF-8 / UTF-8 BOM / UTF-16 / GB18030(GBK) 编码；
  - 云端歌词绑定兼容降级并同步持久化至本地 `cloud_lyrics/{songId}.json`，确保播放该云盘曲目时 100% 展示歌词且绝不打断上传。
- **全应用 100% 统一顶部灵动岛通知**：彻底移除 `FullPlayerScreen` 的底部 `SnackbarHost`，喜欢、切音质、发评论、报错、下载与上传全部统一走顶部灵动岛胶囊提示。
- **新增「长按红心添加到指定歌单」**：播放页红心支持单击喜欢、长按带震动反馈弹出自建歌单列表，一键调用 `/api/playlist/manipulate/tracks` 收藏至指定歌单。

### 5. 歌单封面更换、网盘/歌单歌曲管理与精简单曲上传（CloudMaterial v0.1）
- **支持账户级更换自建歌单封面**：`AccountApi.updatePlaylistCover()` 完整实现网易云图片 NOS 上传与 `/api/playlist/cover/update` 绑定；自建歌单详情页封面右下角显示小相机角标，点击选图后自动居中裁剪为正方形 JPEG 并同步更新。
- **支持删除云盘音乐 & 移出歌单歌曲**：`AccountApi` 新增 `deleteCloudTrack()`（`/api/cloud/del`）与 `removeTrackFromPlaylist()`（`/api/playlist/manipulate/tracks`）；网盘与自建歌单列表每首歌曲右侧提供 `⋮` 按钮，点击弹出确认框即可删除/移出并刷新列表，全程通过顶部灵动岛反馈。
- **彻底移除云盘上传歌词逻辑**：精简 `AccountApi`、`RecommendViewModel`、`RecommendScreen` 与 `PlayerController` 中全部云盘附带歌词上传与本地回落代码，专注稳定的单曲音频上传。

### 6. 播放页交互精修、交互式裁剪与头像/歌单封面管理（CloudMaterial v0.1）
- **修复封面页歌手整行误触**：`FullPlayerScreen` 歌手名称改为按文本实际宽度包裹点击区域，点击右侧空白不再误跳歌手主页。
- **修复封面页空白区误触切歌**：`FullPlayerScreen` 根容器显式拦截空白区域指针点击，彻底阻断事件穿透至底层迷你歌栏的切歌按钮。
- **新增通用交互式图片裁剪弹窗（`ImageCropDialog`）**：支持单指拖拽与双指捏合缩放（1x–4x 边界防黑边），提供正方形九宫格（歌单封面）与圆形遮罩（个人头像）两种取景框。
- **歌单封面支持保存 + 裁剪更换**：点击任意歌单封面可保存高清原图至 `Pictures/CloudMaterial`，自建歌单支持选图→裁剪→上传同步至账户。
- **个人头像支持保存 + 裁剪更换**：`AccountApi.updateUserAvatar()` 接入 `/api/user/avatar/upload/v1`，点击「我的」页头像可保存高清原图或经圆形裁剪后更换账号头像。

### 7. 裁剪重构、进度条无缝循环、外部完整歌曲菜单与长按批量管理（CloudMaterial v0.1）
- **彻底修复裁剪二次预裁问题**：`ImageCropDialog` 放弃 `Image(ContentScale.Crop)`，改为 `Canvas` + 原生 `Matrix` 直接绘制完整原图，长方形图片可自由拖动至原图真正边缘，预览与导出 JPEG 100% 像素级一致。
- **修复「律动柱状」进度条循环跳变**：将正弦周期系数由非整数 `1.4f` 修正为整数 `2f`，`0..2π` 循环严格首尾相接零卡顿。
- **本地下载删除二次确认**：`DownloadsScreen` 单删与批量删除均增加 `AlertDialog` 确认弹窗，防止误删本地音频。
- **外部列表三点（`⋮`）完整菜单**：歌单/每日推荐/云盘每首歌右侧 `⋮` 集成查看歌手（含多歌手弹窗）、添加到其他歌单、下载歌曲（含离线歌词）、下载高清封面，以及自建歌单/网盘专属的移出/删除。
- **歌单、云盘、本地下载支持长按多选批量操作**：长按任意曲目带震动反馈进入多选模式（支持全选/取消全选与返回键退出），底部浮现 MD3 胶囊栏支持批量复制到歌单、批量移动到歌单（自建歌单）、批量下载、批量移出/删除（二次确认）。

### 8. 播放页音质修复与操作栏重排、单曲分享及网易云官方「一起听」（CloudMaterial v0.1）
- **修复顶部音质徽章误报 HQ**：`SongAndLyricApi` 修复服务端返回空 `level` 导致错误回落 `EXHIGH(HQ)` 的问题，按 `level` + 码率/FLAC 格式精准识别真实音质；顶部音质徽章点击直接切换音质，二级菜单同步新增「切换播放音质」入口。
- **重排播放页一级操作栏**：移除底部音质按钮，均衡器（EQ）左移至第 4 格，第 5 格新增「分享」按钮，一键生成网易云官方单曲分享链接并调用系统分享。
- **接入网易云官方「一起听」协议**：新增 `ListenTogetherApi`（`/api/listen/together/room/create`、`room/check`、`status/get`、`play/info/get`、`heartbeat`、`play/command/report`、`sync/list/command/report`、`end/v2`），支持创建房间生成与官方 App 互通的邀请链接、粘贴链接/房间号加入、双人头像显示、双向切歌/暂停/进度实时同步与结束房间。

### 9. 完整版「一起听」双人耳机头图、共享点歌歌单与带中文链接解析（CloudMaterial v0.1）
- **修复加入他人房间看不到对方**：`ListenTogetherApi` 补齐正式入房接口 `/api/listen/together/accept` 与 `/api/listen/together/room/info/get` 成员补全，无论建房还是受邀加入均可完整展示双人头像与在线状态。
- **支持粘贴含中文的分享文案与短链**：`resolveRoomFromShareText()` 自动剥离中文文本、提取 URL（兼容 163cn.tv 短链自动重定向）并解析 `roomId` / `inviterId`。
- **全局单例 `ListenTogetherManager`**：跨页面共享一起听房间与共同歌单，支持 2.5s 心跳与双向同步（切歌、暂停、进度、共享歌单 `/api/listen/together/sync/playlist/get` 与 `sync/list/command/report`）。
- **播放页「双人头像 + 耳机连线」头图 & 共同歌单**：播放页顶部展示双人头像通过耳机弧线相连的视觉头图；队列面板自动切换为「当前正在一起听」共同歌单，每首歌自带独立的❤️喜欢、➕收藏进其他歌单与✕移出按钮；外部歌单/云盘 `⋮` 菜单新增「添加到一起听歌单」。

### 10. 修复一起听真实官方路径与双向同步 + 新增「允许与其他应用同时播放」（CloudMaterial v0.1）
- **根治一起听全链路协议路径与参数结构**：
  - 全量修正为网易云官方真实 EAPI 路径：`/api/listen/together/room/create`、`room/check`、`play/invitation/accept`（修正此前缺失的 `play/invitation` 段）、`status/get`、`heatbeat`、`end/v2`、`sync/playlist/get`、`sync/list/command/report`、`play/command/report`；
  - `syncPlaylist` 修正 `version`、`randomList`、`displayList` 为标准 `JsonArray` 并携带真实 `userId` 与递增 `version`；`resolveRoomFromShareText` 支持双重 URL 解码及 `inviterId`/`userid` 兼容提取；
- **修复加入他人房间、共同歌单同步、对方播控同步与退房检测**：
  - 建房初始共同歌单仅包含当前播放歌曲；
  - `fetchSyncSnapshot()` 完整解析对方共同歌单 `displayList`、最新 `version`、当前曲目、播放/暂停与进度，每 2 秒双向实时同步；
  - `fetchStatusResult()` 精准区分房间关闭/对方离开与网络抖动，对方退出后立刻刷新成员头像或自动退出并顶部灵动岛提示。
- **新增「允许与其他应用同时播放」设置**：设置 → 音质与下载新增开关，实时热切换 `ExoPlayer.setAudioAttributes(..., handleAudioFocus = !allowMix)`，开启后刷视频/玩游戏时不自动暂停音乐。

### 11. 修复一起听专属歌单解析（`displayList.result`）与双端播控实时同步（CloudMaterial v0.1）
- **修复一起听专属歌单拉取为空且误混入本地 342 首喜欢歌曲**：
  - `ListenTogetherApi.fetchSyncSnapshot()` 修正解析网易云真实嵌套结构 `data.playlist.displayList.result` 与 `randomList.result`；
  - `FullPlayerScreen` 移除 `togetherSharedQueue.ifEmpty { playerState.queue }` 兜底，一起听队列面板严格只显示双方专属共同歌单，绝不混入本地歌单或「喜欢的音乐」；
  - 一起听模式下点击上一曲 / 下一曲严格在共同歌单内切换（`skipSharedNext` / `skipSharedPrevious`）。
- **修复双方歌曲、暂停态与进度不同步**：
  - `ListenTogetherApi.sendHeartbeat()` 解析并回传服务端返回的心跳实时播控状态，与 `sync/playlist/get`、`status/get` 三路互补；
  - `PlayerController` 新增显式 `setPlaying(Boolean)` 避免 `togglePlayPause()` 竞态反转，远端切歌后同步对齐暂停态与播放进度；
  - 播放页点击暂停/播放与拖动进度条显式携带目标 `overridePlaying` 与 `overrideProgressMs` 上报服务端，避免上报旧状态。

### 12. 修复中途开一起听循环拉进度、全局外部点歌拦截与「根据共同喜好推荐 +10 首」（CloudMaterial v0.1）
- **根治中途开一起听导致的无限暂停/播放/拉进度循环**：
  - `createRoom()` 建房时与好友首次加入房间瞬间，房主立刻向服务端上报当前精确进度与播放/暂停态，确保对方加入即秒对齐；
  - `PlayerController` 新增 `playTracksDirect(..., startPositionMs, autoPlay)` 与 `loadAndPlay(..., autoPlay)`，一步完成带起播位置与自动/暂停态加载；
  - `ListenTogetherManager` 引入缓冲态保护（`isBuffering` 期间不反复拉扯）、`lastRemotePlaying` 变化检测、8 秒漂移校准冷却与 6 秒容差，彻底消除双端心跳互拉循环。
- **一起听期间全局拦截外部直接播放 → 改为直接加入一起听列表**：
  - `PlayerController.onExternalPlayIntercept` 统一接管全应用歌单/搜索/推荐/云盘/歌手/专辑的点击事件：一起听进行中点击外部任意歌曲不再打断当前同步播放，直接加入一起听专属列表并弹出顶部灵动岛提示。
- **一起听列表新增「根据共同喜好推荐（+10 首）」**：
  - `ListenTogetherApi` 新增 `/api/v1/discovery/simiSong` 相似风格推荐接口；
  - `ListenTogetherManager.recommendSharedTracks(10)` 以当前一起听曲目为种子拉取相似风格歌曲（辅以每日推荐与私人 FM 去重补足 10 首），一键加入共同列表并同步给对方。
- **彻底修复一起听拖动进度条导致双方进度不一致与来回乱跳**：
  - 拖动进度条上报指令由 `"SEEK"` 修正为网易云官方协议标准小写 `"seek"`（`formerSongId = -1`）；
  - 实时同步服务端最新 `clientSeq` 并递增（避免本地序号小于官方端导致指令被忽略），本地上报后自记录 `lastAppliedRemoteSeq` 与 `lastCommandWasLocal`，并在 5.5 秒静默窗口内忽略对方尚未刷新完的旧心跳，彻底消除双向震荡。

### 13. 一起听等人回滚与对方拖动进度修复、播放页音量与 MD3 胶囊二级菜单及喜欢歌单封面保护（CloudMaterial v0.1）
- **修复一起听等人阶段进度自动回滚**：房间人数 `< 2`（仅自己等待好友加入）时不再执行远端进度回滚，彻底解决单人等待时反复跳回初始进度的问题。
- **修复对方拖动进度不同步**：`ListenTogetherManager` 引入远端进度期望值跳变检测（对比两次轮询间隔内远端进度跳变 `> 4s`），即便服务端未返回递增 `clientSeq` 也能 2 秒内精准捕捉对方拖动进度并同步对齐。
- **播放页顶部与一级操作栏布局精修**：
  - 顶部移除「一起听」按钮（仍保留双人耳机连线头像），一起听与分享歌曲统一收纳至二级菜单；
  - 原分享按钮位升级为「音量调节」按钮，点击弹出联动系统 `AudioManager.STREAM_MUSIC` 的 MD3 音量滑块与静音切换面板。
- **播放页二级菜单重构为纯正 MD3 胶囊网格风格**：采用 2 列 `RoundedCornerShape(999.dp)` Tonal 胶囊按钮（`height = 56.dp`、`12.dp` 间距），视觉宽松舒展、告别拥挤。
- **「我喜欢的音乐」禁止更改封面**：`RecommendScreen` 对 `isLikedPlaylist` 或名称以「喜欢的音乐」结尾的歌单隐藏相机角标并屏蔽「更换歌单封面」入口，保留保存高清封面能力。

### 14. 三级菜单全面统一 MD3 胶囊风格 + 修复拖动进度导致对方暂停与好友入房二次校准（CloudMaterial v0.1）
- **三级弹窗统一为纯正 MD3 胶囊风格**：`QualitySelectorSheet`（选择播放音质）改为 2 列圆角胶囊网格（选中项 `primaryContainer` 高亮），`ArtistPickerSheetContent`（选择要查看的歌手）改为带圆形头像的宽松胶囊卡片，与二级菜单视觉完全一致。
- **修复拖动进度条导致官方网易云直接暂停**：定位到 `FullPlayerScreen` 先调用 `seekTo()` 触发 ExoPlayer 进入缓冲瞬间将 `isPlaying` 置为 `false`，随后 `reportTogetherCommand` 未显式传入 `overridePlaying` 误读为 `false` 从而向服务端发出 `PAUSE` 指令的时序 Bug；现改为在 `seekTo()` 之前抓取 `wasPlaying` 并显式携带 `overridePlaying` 与目标 `progress` 上报。
- **修复建房等人阶段好友刚入房进度偏差**：房主检测到好友入房（人数 `1 → 2`）时在立即与 1.5 秒后两次广播当前精确进度与播放态，确保好友信令通道就绪后 100% 对齐。

### 15. 我的关注与粉丝列表、评论区丝滑重构与页内二级回复及主页原位返回（CloudMaterial v0.1）
- **新增「我的关注」与「我的粉丝」列表查看及主页跳转**：
  - `AccountApi` 新增 `fetchUserFollows()`（`/api/user/getfollows/$userId`）与 `fetchUserFolloweds()`（`/api/user/getfolloweds/$userId`）；
  - `ProfileScreen` 账户卡片中的「关注」与「粉丝」数字可点击弹出用户列表，点击任意用户直达其个人主页。
- **修复从评论区进入他人主页返回直接退掉播放页与丢失位置**：
  - `PlayerViewModel` 记忆评论区滚动位置（`savedScrollIndex` / `savedScrollOffset`）；
  - `CloudMusicAppRoot` 追踪 `returnToPlayerComments`，从他人主页返回后自动还原播放界面并在原滚动位置直接展开评论区。
- **评论区二级回复改为页内直接展开 + 回复直接归入二级回复**：
  - 点击「展开 N 条回复 ⌄」不再跳转独立弹窗，直接在父评论下方就地展开（支持点赞、回复、加载更多、收起）；
  - 回复他人时不再弹出独立回复条，发送后直接归入对应父评论的二级回复列表并自动展开且递增回复数。
- **彻底解决评论区滑动发钝不跟手**：
  - 评论区由 `ModalBottomSheet`（`AnchoredDraggable` 抢占垂直手势）重构为原生树内 `AnimatedVisibility` 圆角浮层，释放 120Hz 原生 `LazyColumn` 滑动与惯性回弹手感。

### 16. 歌手页胶囊切换与简介展开、长按复制歌名、封面大图预览与听歌历史记录（CloudMaterial v0.1）
- **歌手主页 UI 精修**：`ArtistDetailScreen` 将方形 `TabRow` 升级为纯正 MD3 圆角胶囊分段切换（热门单曲 / 专辑）；歌手简介支持点击平滑展开/收起全文（`animateContentSize`）。
- **全局长按复制歌名 + 歌单多选栏复制歌名**：
  - `TrackRowItem` 在非多选页面默认长按震动复制歌曲名并弹出顶部灵动岛提示；播放页歌名同样支持长按复制；
  - 歌单/云盘多选底部操作栏新增「歌名」按钮，一键复制选中歌曲名称。
- **播放页长按专辑封面查看高清大图**：长按播放页大封面弹出全屏高清大图预览（支持双指缩放拖拽与一键保存高清封面）。
- **「累计听歌」全面替换为「历史记录」**：`AccountApi` 新增 `fetchRecentPlayHistory()`（`/api/record/recent/song` + `/api/v1/play/record` 兜底）；「我的」页第 4 格替换为可点击的「历史记录」，点击弹出最近听歌记录列表可直接点击播放；他人主页同步移除累计听歌文案。

### 17. 多选栏等宽重排、歌手简介按需展开、本机离线历史记录与个人页下拉刷新及大图边界钳位（CloudMaterial v0.1）
- **修复歌单长按多选底部栏挤压变形**：改为等宽 5 列图标+文字上下排布（`weight(1f)`），「歌名 / 收藏 / 移动 / 下载 / 移出(删除)」均完整清晰展示，绝不挤压裁剪。
- **修复歌手简介圆角遮挡与短简介误显展开**：通过 `onTextLayout` 精准判断 `hasVisualOverflow`，仅当简介真正超出 3 行时才显示「展开全部简介 ⌄」，同时增加内边距避免圆角裁切文字。
- **听歌历史记录改为纯本机离线记录 + 个人页精简与下拉刷新**：
  - `PlayerController` 新增本地持久化 `playHistory`（`filesDir/local_play_history.json`，播一首记一首，最多保留 200 首，支持一键清空），完全不依赖联网；
  - `ProfileScreen` 移除顶部手动刷新与 Debug 图标（Debug 日志台保留在设置页），接入 Material3 原生 `PullToRefreshBox` 支持顶部下拉刷新。
- **移除播放页长按封面大图预览**：按需求恢复封面纯点击切换歌词交互，保留播放页歌名长按复制。

### 18. 外部三点与添加歌单统一 MD3 胶囊风格、歌手页切换动效与封面共享缓存修复（CloudMaterial v0.1）
- **外部歌曲三点（`⋮`）菜单重构为纯正 MD3 胶囊网格**：与播放页二级菜单完全统一的 2 列圆角胶囊按钮风格。
- **长按红心「添加到歌单」重构为 MD3 胶囊风格**：歌单选项采用圆角胶囊行 + 圆形封面 + 右侧曲目计数，视觉干净通透。
- **歌手主页「热门单曲 / 专辑」增加双向丝滑动效**：分段胶囊新增弹性滑行指示块（`animateDpAsState` + `spring`），下方列表接入 `AnimatedContent` 左右滑入滑出过渡动效。
- **彻底修复播放页大封面与歌词左上角小封面偶发加载空白**：大封面与歌词小封面统一共享同一 `ImageRequest` 与 `memoryCacheKey`（切换封面/歌词 0ms 直接复用内存位图不再取消重下），且当 `?param=800y800` 异常时自动回退原图 URL。
- **修复「黑胶 VIP」徽章换行挤压与他人主页点进歌单误跳回评论区**：`VipBadgePill` 增加 `maxLines = 1, softWrap = false`，他人主页昵称增加 `weight(1f, fill = false)` 省略防挤压；`CloudMusicAppRoot` 仅在真正返回至 `returnOriginRoute` 时才恢复播放页与评论区，在他人主页继续点进歌单不再误触回弹。

### 19. 全局粗体字体系、创建歌单（含自定义裁剪封面）、长按红心同步点亮与一起听防静态进度回溯（CloudMaterial v0.1）
- **长按红心收藏到「我喜欢的音乐」同步点亮红心**：`PlayerViewModel.addTrackToPlaylist()` 命中喜欢歌单时立刻写入本地 `accountDao` 并调用 `playerController.updateTrackLikedLocally(track.id, true)`，播放页红心即时变红。
- **支持在「我的」与播放页长按红心弹窗创建新歌单（自定义名称 + 裁剪封面）**：
  - `AccountApi.createPlaylist()` 接入 `/api/playlist/create` 并支持建单后自动上传自定义裁剪封面；
  - 新增共享组件 `CreatePlaylistDialog`（集成正方形封面交互裁剪），在「我的 → 我的歌单」右侧提供 `+ 新建歌单` 入口，并在播放页长按红心「添加到歌单」顶部提供 `+ 新建歌单并收藏` 胶囊入口。
- **全局升级为舒适粗体字体系**：`CloudMusicTypography` 统一提升至 `ExtraBold / Bold / SemiBold` 字重，全应用观感更饱满清晰。
- **彻底修复一起听对方拖动进度后仍不断回溯到某静态节点**：`ListenTogetherManager` 记录 `lastAppliedRemoteProgressMs` 并校验 `remoteProgressChanged`（仅当服务端返回的进度确实发生变化且非已应用过的静态快照时才触发对齐），彻底杜绝静态快照反复回滚。

### 20. 全局更粗字体体系 + 歌单公开/私密创建与设置（CloudMaterial v0.1）
- **全局更粗字体体系**：`CloudMusicTypography` 全面提升至 `Black / ExtraBold / Bold`（正文与标签全部 `Bold`，标题 `ExtraBold / Black`），并通过 `ProvideTextStyle` 确保未显式指定样式的文本同样默认粗体。
- **新建与已有自建歌单支持设置「公开 / 隐私」**：
  - `CreatePlaylistDialog` 新增「公开歌单 / 隐私歌单」MD3 胶囊开关（`/api/playlist/create` 传入 `privacy = 10/0`）；
  - `AccountApi.updatePlaylistPrivacy()` 接入 `/api/playlist/update/privacy`，自建歌单详情页右上角新增隐私锁图标，支持一键切换公开或隐私歌单。


### 21. 评论区精简排序、歌单删除与公开/私密封面角标、项目 README 与展示图（CloudMaterial v0.1）
- **删掉评论区「推荐」栏**：`CommentSortType` 移除 `RECOMMEND`，评论区仅保留「最热 / 最新」排序切换，默认最热。
- **支持删除歌单与取消收藏**：
  - `AccountApi` 新增 `deletePlaylist()`（`/api/playlist/remove`）与 `unsubscribePlaylist()`（`/api/playlist/subscribe` `t=2`），`AccountDao` 新增 `deletePlaylistById()` 与 `updatePlaylistPrivacy()`；
  - 「我的」歌单列表与自建歌单详情页右上角新增删除入口，点击弹出确认对话框（保护「我喜欢的音乐」不可删除），删除后即时同步本地列表与详情返回。
- **歌单封面左上角半透明公开/私密小图标**：
  - `PlaylistSummary` 与 `UserPlaylistEntity`（Room v4）新增 `privacy` 字段（`privacy == 10` 为私密），`JsonParsers` 解析同步；
  - 新增 `PlaylistPrivacyBadge` 通用角标组件，在「我的」歌单列表封面与歌单详情页封面左上角以半透明小圆标清晰展示私密（锁）或公开（地球）状态，切换权限后即时刷新。
- **完善 GitHub README 与仓库信息**：新增 `README.md` 与 `docs/screenshots/` 展示图（推荐、搜索、漫游、评论区、一起听），致谢 `missuo/kumone`，并更新 GitHub 仓库简介为「一款MD3风格的现代化网易云第三方客户端」。

### 22. 修复私人漫游上一首/下一首顺序错乱与首曲上一首置灰禁用（CloudMaterial v0.1）
- **修复漫游切歌来回顺序错乱**：重构 `RoamViewModel`，新增防重入拉取锁 `isFetchingBatch`、按曲目 ID 去重合并与 `PlayerController.updateQueueSilently()` 静默队列同步；新增 `previousFmTrack()`，使漫游的「上一首 / 下一首」严格按 `currentFmIndex ± 1` 线性双向切换，保证返回上一首后再点下一首仍是同一首。
- **漫游首曲禁用上一首并置灰**：`RoamUiState.canGoPrevious` 在 `currentFmIndex <= 0` 时返回 `false`，`FullPlayerScreen` 在漫游模式下将上一首按钮设为 `enabled = false` 且图标置灰（`alpha = 0.28f`），彻底杜绝首曲误退到不存在的上一首或循环跳队尾。

### 23. 歌曲封面多线程高并发加载与预加载提速优化（CloudMaterial v0.1）
- **全局高并发多线程图片引擎**：`CloudMusicApplication` 实现 `SingletonImageLoader.Factory`，配置独立高并发 `OkHttpClient`（`maxRequests = 128`、`maxRequestsPerHost = 24`、24 连接复用的 `ConnectionPool`），突破 OkHttp 默认单域名仅 5 并发的瓶颈；分离 `Dispatchers.IO` 多线程网络拉取与 `Dispatchers.Default` 多核并发解码，并启用 25% 内存缓存 + 256MB 磁盘缓存。
- **修复取色抢占封面带宽**：`MainActivity` 动态取色复用全局 `SingletonImageLoader` 并改为加载 `120px` 极速小图（原代码每次切歌新建无缓存 `ImageLoader` 下载数 MB 原图）。
- **队列相邻封面后台预加载**：`FullPlayerScreen` 自动多线程预加载队列中下 2 首与上 1 首封面至同一 `memoryCacheKey`，切歌时封面 0ms 秒出；同步优化列表小图与「我的」歌单列表封面请求尺寸（`160px / 180px / 400px / 720px`），大幅降低单图体积。
