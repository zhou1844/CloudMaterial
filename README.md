<div align="center">

# CloudMaterial

**一款 MD3 风格的现代化网易云第三方客户端**

[![Platform](https://img.shields.io/badge/Platform-Android-3DDC84?style=flat-square&logo=android&logoColor=white)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.1-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Media3](https://img.shields.io/badge/Media3-ExoPlayer-FF6F00?style=flat-square)](https://developer.android.com/media/media3)
[![Version](https://img.shields.io/badge/Version-v0.2-informational?style=flat-square)](https://github.com/zhou1844/CloudMaterial)

</div>

---

## 项目简介

**CloudMaterial** 是一款基于 **Kotlin + Jetpack Compose + Pure Material Design 3 (Material You)** 打造的原生 Android 网易云音乐第三方客户端。应用直接对接网易云官方 EAPI 协议，无需部署第三方中转服务器，兼顾高质感原生动效、动态取色与完整的音乐社交体验。

---

## 界面预览

<table>
  <tr>
    <td align="center" width="33%">
      <img src="docs/screenshots/recommend.png" alt="推荐页" width="240" /><br />
      <b>推荐页</b><br />
      <sub>每日推荐 · 精选歌单 · MD3 悬浮底栏</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/search.png" alt="搜索页" width="240" /><br />
      <b>搜索页</b><br />
      <sub>热搜榜单 · 搜索建议 · 单曲/歌单/歌手/专辑/用户</sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/roam.png" alt="私人漫游与播放页" width="240" /><br />
      <b>私人漫游 / 播放界面</b><br />
      <sub>动态取色 · 多种进度条样式 · 高潮点跳转</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%" colspan="1">
      <img src="docs/screenshots/comments.png" alt="评论区" width="240" /><br />
      <b>评论区与楼中楼</b><br />
      <sub>最热/最新排序 · 原地展开回复 · 点赞与发表评论</sub>
    </td>
    <td align="center" width="50%" colspan="2">
      <img src="docs/screenshots/listen_together.jpg" alt="一起听" width="240" /><br />
      <b>网易云官方「一起听」</b><br />
      <sub>双人/多人实时同步播放 · 共享歌单 · 共同喜好推荐</sub>
    </td>
  </tr>
</table>

---

## 核心特性

- **纯正 Material Design 3 & 动态取色**
  - 支持基于专辑封面动态取色与自定义主题色，全局粗体排版与 MD3 胶囊风格菜单。
  - 顶部灵动岛胶囊式通知（下载、上传、收藏、操作反馈统一由顶部优雅弹出）。
  - 可自定义开屏图片、进度条样式（支持实时预览）与音频焦点共存模式。

- **沉浸式播放与逐字歌词**
  - 基于 AndroidX Media3 / ExoPlayer，支持标准、极高、无损、Hi-Res 等多档音质切换与通知栏媒体控制。
  - 点击封面平滑切换至逐字高亮歌词视图，支持双语翻译与日语/粤语注音切换。
  - 内置 10 段均衡器、预设音效、媒体音量面板与高潮点定位跳转。

- **网易云官方「一起听」互通**
  - 原生对接网易云一起听房间协议，支持创建房间、解析中文分享口令加入对方房间。
  - 实时双向同步切歌、播放/暂停与进度，支持专属共享歌单点歌及「根据共同喜好推荐 (+10 首)」。

- **完整账户、歌单与网盘管理**
  - 支持二维码与账号登录，持久化同步黑胶 VIP 标识、等级、关注/粉丝列表、自建与收藏歌单。
  - 支持新建歌单（可裁剪上传封面、设置公开/私密）、封面左上角公开/私密角标、删除歌单、长按多选批量移动/收藏/下载/移出。
  - 支持音乐网盘浏览、容量展示、合规单曲上传与删除，以及本机离线听歌历史与带离线歌词的本地下载。

- **丝滑评论区与主页浏览**
  - 评论区采用原生内嵌手势容器，支持最热/最新切换、原地展开楼中楼回复、点赞、发表/回复评论。
  - 支持点击头像或歌手查看用户主页、歌手主页（热门单曲与专辑平滑切换）以及歌单内实时搜索与筛选。

---

## 技术架构

采用多模块 Clean Architecture + MVVM 架构，各模块低耦合、独立维护：

| 模块 | 职责说明 |
| :--- | :--- |
| `:app` | 应用入口、单 Activity 导航宿主（Navigation Compose）、全局悬浮底栏与 Mini 播放条 |
| `:core:model` | 纯领域模型（曲目、歌词、歌单、评论、用户信息、一起听房间状态等） |
| `:core:ncm-api` | 网易云官方 EAPI 协议加密/解密、会话 Cookie 持久化与全量业务接口封装 |
| `:core:audio` | Media3 ExoPlayer 播放服务、音频焦点、10 段 EQ 音效、一起听同步引擎与本机历史 |
| `:core:database` | Room 本地持久化（账户资料、歌单、喜欢曲目、搜索历史、下载记录、自定义音效） |
| `:core:datastore` | DataStore 用户偏好设置（主题色、音质、进度条样式、开屏图、下载目录等） |
| `:core:download` | 音频/离线歌词/高清封面下载管理 |
| `:core:designsystem` | Pure MD3 主题、动态取色引擎、动效规范、灵动岛通知、通用胶囊组件与裁剪弹窗 |
| `:core:logger` | 统一分级日志系统与内置 Debug 控制台 |
| `:feature:*` | 独立业务页面：`recommend`、`discover`、`search`、`roam`、`player`、`profile`、`settings` |

---

## 本地构建

- **开发环境**：JDK 17+、Android SDK (Compile SDK 35 / Min SDK 26)、Gradle 8.11+
- **构建命令**：

```bash
./gradlew :app:assembleRelease
```

---

## 致谢

- 特别感谢 **[missuo/kumone](https://github.com/missuo/kumone)** 项目在网易云音乐接口协议分析与实现思路上提供的参考与启发。
- 感谢 Jetpack Compose、AndroidX Media3、Coil、Hilt、OkHttp 与 Room 等优秀开源项目。

---

## 免责声明

本项目仅供学习与技术交流使用，所有音频数据、歌词、评论与账户服务均来自网易云音乐官方接口，版权归原版权方与网易云音乐所有。请勿用于任何商业或侵权用途。
