<div align="center">

<img src="docs/icon/ic_launcher.png" width="120" alt="IMusic" />

# IMusic

**为 Android 打造的 Apple Music 风格 QQ 音乐客户端**

液态玻璃界面 · 逐像素歌词 · 120fps 悬浮歌词 · 动态封面

[![Version](https://img.shields.io/badge/release-v1.0.7-success)](https://gitee.com/Ianzhyh/IMusic/releases/tag/v1.0.7)
[![Min SDK](https://img.shields.io/badge/Android-12%2B%20(API%2031)-3DDC84?logo=android&logoColor=white)](#系统要求)
[![License](https://img.shields.io/badge/license-GPL--3.0-orange)](LICENSE)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.21-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material3-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Tests](https://img.shields.io/badge/tests-1025%20passing-brightgreen)](#参与贡献)

[下载](#下载) · [功能](#功能特性) · [截图](#界面预览) · [构建](#从源码构建) · [常见问题](#常见问题)

</div>

---

## 下载

| 渠道 | 说明 |
|:---|:---|
| **[Gitee Releases](https://gitee.com/Ianzhyh/IMusic/releases)** | **推荐**，国内直连，应用内更新也走这里 |
| [GitHub Releases](https://github.com/Ianzhyh/IMusic/releases) | 镜像存档 |

已安装旧版本的用户无需手动下载：**设置 → 关于 → 检查更新** 会自动读取版本清单、比对版本号、下载并校验 SHA-256 后拉起系统安装器。

> 更新清单：[`update.json`](https://gitee.com/Ianzhyh/IMusic/raw/master/update.json)（每次发版会同步版本号、包大小与 SHA-256）

---

## 功能特性

### 播放与音质

- **逐曲真实音质** — QQ 音乐对不同歌曲开放的档位并不相同，客户端会读取每首歌实际可用的档位（而非固定列表），不支持的档位不会出现在菜单里
- **十段参量均衡器** — 31Hz ~ 16kHz 十段 biquad 滤波，13 组预设 + 自定义，带预增益防削波
- **空间音频自适应** — 臻品全景声按设备实际输出声道能力决定可用性（2 声道设备自动降级，避免降混杂音）
- **高品质播放** — SQ 无损 / Hi-Res / 臻品母带等，按账号权限与曲目情况自动选择
- **断点续传下载** — 中断后续传而非重下，校验 ETag / Last-Modified 防止残片拼接出错
- **智能缓存** — 播放即缓存，同一首歌重复播放不重复消耗流量

### 歌词

- **逐字歌词** — 支持 LRC / QRC / YRC，卡拉 OK 逐字擦亮、抬升与光晕
- **120fps 悬浮桌面歌词** — 逐像素主题色扫词，独立液态药丸工具栏，实时切换磨砂 / 无框
- **多风格翻译** — 一句话多种译法可切换
- **丰富可调** — 字号、字重、行高、亮度、景深模糊、自动跟随、阅读位置等十数项精细设置

### 界面

- **液态玻璃设计** — 基于 [Glasmio](https://github.com/NEORUAA/Glasmio) 渲染引擎，真实的折射、模糊与高光
- **动态歌曲封面** — Apple Music 国区直连优先，3:4 竖版贴顶全宽 / 1:1 唱片框循环
- **Apple Music 风格播放器** — 全屏沉浸、迷你播放器、动态取色背景
- **自适应布局** — 手机、平板、折叠屏、横屏四套布局
- **浅色 / 深色主题** — 跟随专辑封面动态取色

### 曲库与账号

- **完整登录支持** — QQ 扫码 / 短信 / 微信登录，账号资料与 VIP 状态展示
- **搜索** — 歌曲、歌手、专辑、歌单、用户，含输入联想与热搜
- **发现** — 个性化推荐、私人雷达、每日 30 首、常听、各类榜单、MV 广场
- **资料库** — 喜欢、自建歌单、收藏歌单、专辑、歌手、最近播放、本地音乐
- **乐谱查看** — 用户上传 / AI 生成 / 虫虫钢琴三个来源，逐页谱面浏览
- **MV** — 列表与影院级播放

### 其他

- **评论** — 翻页、排序、点赞、回复、楼中楼
- **桌面小组件** — 多种尺寸
- **厂商灵动岛 / 状态栏歌词** — 已适配主流厂商
- **离线写回** — 弱网下歌单、收藏、关注操作进入队列，联网后自动补推
- **安全存储** — Cookie 使用 Android Keystore AES-256-GCM 加密

---

## 界面预览

<div align="center">

<table>
<tr>
<td width="50%"><img src="docs/screenshots/01-home.jpg" width="100%" alt="首页精选" /><br/><sub><b>首页 · 精选</b><br/>For You / 每日 30 首 沉浸卡片</sub></td>
<td width="50%"><img src="docs/screenshots/02-discover.jpg" width="100%" alt="发现页" /><br/><sub><b>发现</b><br/>语言筛选 · 编辑精选 · 排行榜</sub></td>
</tr>
<tr>
<td width="50%"><img src="docs/screenshots/03-recommend.jpg" width="100%" alt="推荐" /><br/><sub><b>个性化推荐</b><br/>常听回顾 · 推荐歌单 · 基于听歌习惯</sub></td>
<td width="50%"><img src="docs/screenshots/04-lyrics.jpg" width="100%" alt="歌词页" /><br/><sub><b>歌词</b><br/>逐字高亮 · 双语对照 · 景深模糊</sub></td>
</tr>
</table>

</div>

---

## 系统要求

| 项 | 要求 |
|:---|:---|
| 系统版本 | Android 12 (API 31) 及以上 |
| 架构 | arm64-v8a / armeabi-v7a |
| 存储 | 约 100 MB（含缓存） |
| 网络 | 需可访问 QQ 音乐服务 |

---

## 技术栈

| 类别 | 使用 |
|:---|:---|
| 语言 | Kotlin 2.4.21 |
| UI | Jetpack Compose · Material 3 · [Glasmio](https://github.com/NEORUAA/Glasmio) |
| 架构 | MVVM · 单向数据流 · Hilt 依赖注入 |
| 播放 | AndroidX Media3 (ExoPlayer) 1.6.0 |
| 存储 | Room 2.8.5 · DataStore |
| 网络 | OkHttp 4.12 · Retrofit 2.11 |
| 图片 | Coil 2.7 |
| 异步 | Kotlin Coroutines 1.10 |
| 构建 | AGP 9.4.1 · JDK 21 |

---

## 从源码构建

### 环境要求

- JDK 21
- Android SDK，`compileSdk 37.1`
- 与本仓库同级的 [Glasmio](https://github.com/NEORUAA/Glasmio) 源码（默认走复合构建）

### 步骤

```bash
# 1. 克隆本仓库与 Glasmio
git clone https://github.com/Ianzhyh/IMusic.git
git clone https://github.com/NEORUAA/Glasmio.git

# 2. 编译
cd IMusic
./gradlew :app:assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`

若想改用 Maven 上已发布的 Glasmio 而不编译源码：

```bash
./gradlew -Pglasmio.source=false :app:assembleDebug
```

### 签名与密钥

Release 签名与 QRC 歌词解密密钥通过 `local.properties` 或环境变量提供，**仓库内不含明文**：

```properties
IMUSIC_STORE_FILE=release.jks
IMUSIC_STORE_PASSWORD=your_password
IMUSIC_KEY_ALIAS=key0
IMUSIC_KEY_PASSWORD=your_password
IMUSIC_QQ_DES_KEY=your_key
```

### 发版

```powershell
.\scripts\release.ps1 -Version 1.0.7 -VersionCode 8
```

脚本会自动建 tag、推送双远端、创建 GitHub 与 Gitee Release、上传 APK 并校验直链。需要 `GITEE_TOKEN` 环境变量与已登录的 `gh`。

---

## 项目结构

```
app/src/main/java/com/ianmusica/android/
├── audio/       输出声道能力探测
├── data/        本地存储、Repository、偏好设置
│   ├── local/   Room 实体、DAO、数据库迁移
│   └── repository/
├── di/          Hilt 模块
├── domain/      领域模型与纯逻辑（音质、断点续传、写回队列）
├── navigation/  路由定义
├── network/     协议实现（CGI / QIMEI / 会话 / 各业务接口）
├── playback/    播放器、均衡器、缓存、失败重试、悬浮歌词
├── theme/       主题与排版
├── ui/          Compose 页面与组件
├── update/      应用内更新
└── widget/      桌面小组件
```

---

## 常见问题

<details>
<summary><b>提示"该歌曲无法播放"？</b></summary>

多数是版权或会员权限限制。若为 VIP 歌曲，请确认账号已登录且会员有效。部分歌曲仅提供试听片段，客户端会自动跳过。
</details>

<details>
<summary><b>某些音质选项不显示？</b></summary>

这是有意设计。QQ 音乐对不同歌曲开放的音质不同，客户端读取每首歌的实际可用档位后才会展示。同理，若设备只有 2 声道输出，臻品全景声 7.1 会自动降级而不是播放出杂音。
</details>

<details>
<summary><b>悬浮歌词不显示？</b></summary>

需要在系统设置中授予「显示在其他应用上层」权限。部分厂商还需在后台管理里允许自启动。
</details>

<details>
<summary><b>检查更新提示"已是最新版本"但实际有新版本？</b></summary>

客户端读取的是 Gitee 仓库根目录的 `update.json`。若该文件未同步更新，会读不到新版本。可手动前往 [Releases](https://gitee.com/Ianzhyh/IMusic/releases) 下载。
</details>

<details>
<summary><b>为什么 GitHub 和 Gitee 都有 Release？</b></summary>

应用内更新只读取 Gitee（国内访问稳定）。GitHub 作为镜像存档，方便海外用户和代码托管。
</details>

---

## 参与贡献

欢迎提交 Issue 与 Pull Request。

```bash
# 提交前请确保
./gradlew :app:testDebugUnitTest :app:assembleDebug --console=plain
```

当前单元测试 **1025 个，全部通过**。新增功能请同步补充测试与 `values-en/strings.xml` 英文文案。

---

## 开源致谢

IMusic 的界面、动效与协议实现受以下项目启发或直接使用其组件：

| 项目 | 用途 |
|:---|:---|
| [Glasmio](https://github.com/NEORUAA/Glasmio) | 液态玻璃渲染引擎与 iOS 风格 UI 组件 |
| [MeiloX](https://github.com/MeiloX/MeiloX) | 产品方向与交互参考 |
| [QQMusicApi](https://github.com/L-1124/QQMusicApi) | QQ 音乐接口签名与协议参考 |
| [AndroidX / Media3](https://developer.android.com/jetpack/androidx) | 应用框架、媒体播放、桌面小组件 |
| Jetpack Compose · Hilt · Room · OkHttp · Retrofit · Coil | 基础技术栈 |

---

## 许可证

IMusic 以 [GNU General Public License v3](LICENSE) 发布。

第三方库、字体与视觉素材不因本项目使用 GPLv3 而自动转为 GPLv3，各自遵循原许可证。

---

## 免责声明

IMusic 是**非官方**的个人开源项目，不隶属于腾讯或 Apple。

本项目**不提供任何音乐资源**，所有音乐内容及相关版权归其权利人所有。本项目仅用于学习、研究和个人使用；使用本项目访问第三方服务时，请遵守当地法律法规、服务条款及版权要求。

项目维护者不对第三方服务的可用性、账号状态或音乐内容承担责任。

---

<div align="center">

**Made with Jetpack Compose ♥**

如果这个项目对你有帮助，欢迎点个 Star ⭐

</div>
