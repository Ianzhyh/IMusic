# IMusic

一个对标 Apple Music 体验的 QQ 音乐第三方 Android 客户端，使用 Jetpack Compose 构建。

IMusic 是非官方的个人开源项目，不隶属于腾讯或 Apple；项目本身不提供音乐资源，音乐内容及相关版权归其权利人所有。

## 功能概览

- QQ 音乐扫码 / 短信 / 微信登录与账号资料展示；
- 搜索歌曲、歌手、专辑，含输入联想与热搜；
- 首页个性化推荐、私人雷达、每日 30 首、常听与各类榜单；
- 播放队列、随机 / 循环、定时停止与逐字歌词；
- 喜欢、歌单管理、播放历史与本地音乐；
- 歌曲评论（翻页、排序、点赞、回复、楼中楼）；
- Apple Music 风格全屏播放器、迷你播放器与液态玻璃动效；
- 浅色 / 深色主题、动态封面背景与平板 / 折叠屏自适应布局；
- 离线下载、桌面小组件与各厂商灵动岛歌词适配；
- 应用内检查更新与下载安装。

功能仍在持续调整中，实际可用范围会随版本和接口状态变化。

## 开源致谢

IMusic 的界面、动效与协议实现受以下开源项目启发或直接使用其组件，感谢所有贡献者：

- [Glasmio](https://github.com/NEORUAA/Glasmio)：液态玻璃渲染引擎与 iOS 27 界面组件；
- [MeiloX](https://github.com/MeiloX/MeiloX)：产品方向与交互参考；
- [QQMusicApi](https://github.com/L-1124/QQMusicApi)：QQ 音乐接口签名与协议参考；
- AndroidX / Media3：应用框架、媒体播放与桌面小组件；
- Jetpack Compose、Hilt、Room、OkHttp、Retrofit、Coil。

## 许可证

IMusic 以 [GNU General Public License v3](LICENSE) 发布。第三方库、字体与视觉素材不因本项目使用 GPLv3 就自动转为 GPLv3，遵循其各自许可证。

## 从源码构建

需要 JDK 21 与 Android SDK（`compileSdk 37.1`，`minSdk 31`）。

```bash
git clone https://github.com/NEORUAA/Glasmio.git ../Glasmio
./gradlew :app:assembleDebug
```

签名与 QRC 歌词解密密钥通过环境变量或 `local.properties` 提供（仓库不含明文）：

```properties
IMUSIC_STORE_FILE=release.jks
IMUSIC_STORE_PASSWORD=你的密码
IMUSIC_KEY_ALIAS=key0
IMUSIC_KEY_PASSWORD=你的密码
IMUSIC_QQ_DES_KEY=你的密钥
```

## 免责声明

本项目仅用于学习、研究和个人使用。使用本项目访问第三方音乐服务时，请遵守当地法律法规、音乐服务条款及相关版权要求。项目维护者不对第三方服务的可用性、账号状态或音乐内容承担责任。

Made with Jetpack Compose ♥
