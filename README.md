<div align="center">

# CloudMaterial

**一款 MD3 风格的现代化网易云第三方客户端**

[![Platform](https://img.shields.io/badge/Platform-Android-3DDC84?style=flat-square&logo=android&logoColor=white)](https://developer.android.com/)
[![Version](https://img.shields.io/badge/Version-v0.3-informational?style=flat-square)](https://github.com/zhou1844/CloudMaterial)

</div>

---

CloudMaterial 是我基于原生 Android（Kotlin + Jetpack Compose）做的一款网易云音乐第三方客户端。整个项目直接走网易云官方 EAPI 接口，不需要额外搭中转服务器，登录后就能正常同步自己的账号、歌单和听歌体验。

## 界面预览

<table>
  <tr>
    <td align="center" width="33%">
      <img src="docs/screenshots/recommend.png" alt="推荐页" width="240" /><br />
      <b>推荐页</b>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/search.png" alt="搜索页" width="240" /><br />
      <b>搜索页</b>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/roam.png" alt="播放界面与私人漫游" width="240" /><br />
      <b>播放界面 / 私人漫游</b>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%" colspan="1">
      <img src="docs/screenshots/comments.png" alt="评论区" width="240" /><br />
      <b>评论区</b>
    </td>
    <td align="center" width="50%" colspan="2">
      <img src="docs/screenshots/listen_together.jpg" alt="一起听" width="240" /><br />
      <b>一起听</b>
    </td>
  </tr>
</table>

## 主要特色

### 1. 纯正 Material Design 3 风格
整个界面按 Google Material Design 3（Material You）的思路来做：支持跟着当前专辑封面自动动态取色，也可以在设置里手动挑自己喜欢的主题色；按钮、菜单和提示都统一成圆润的胶囊卡片风格，看着干净利落，没有杂七杂八的广告和冗余入口。

### 2. 支持网易云「一起听」
直接对接了网易云官方的一起听协议，可以自己建房或者直接粘贴带中文的邀请链接加入好友房间。两个人（或多人）之间会实时同步切歌、播放/暂停和播放进度，也支持一起维护共同歌单、点歌以及按共同喜好推荐歌曲。

### 3. 听歌识曲与视频识曲
内置听歌识曲功能，支持最长 15 秒的麦克风实时收音（中途随时可以提前结束并立即识别），也可以直接从相册导入一段视频自动提取音轨识曲。识别出来的候选歌曲会自动存进本地历史记录，方便回头再听。

### 4. 音乐网盘
支持查看自己的网易云音乐网盘曲库和剩余容量，可以直接在软件里上传本地单曲到网盘，也支持删歌和批量管理，方便把网易云曲库里没有的歌存到云端随时听。

---

## 致谢

- 感谢 **[missuo/kumone](https://github.com/missuo/kumone)** 项目在网易云接口协议分析上提供的参考与启发。
