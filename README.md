<p align="center">
  <img src="docs/images/cover.png" width="100%" alt="WatchRemote 轻拨 v1.2.0 · 在手表上滑动切视频、轻点翻页，切换控制两部安卓手机">
</p>

<p align="center">
  <strong><a href="https://github.com/Promise0102/WatchRemote/releases/download/v1.2.0/WatchRemote-Android-v1.2.0.zip">下载全安卓双端包</a></strong>
  &nbsp; · &nbsp; <a href="https://github.com/Promise0102/WatchRemote/releases/tag/v1.2.0">全部安装包</a>
  &nbsp; · &nbsp; <a href="安装说明.md">安装指南</a>
  &nbsp; · &nbsp; <a href="docs/开发指南.md">从源码构建</a>
</p>

**轻拨**把手表变成手机的触控板。刷抖音时，上滑换一条，轻点暂停。读小说时，点一下就翻页。想换到另一部手机，点表盘左上角的手机编号就行，原来的系统配对可以保留。

## 下载安装

手机和手表都需要 **Android 8.0 或更高版本**。两部手机装同一个手机端，手表按系统选一个版本。

| 设备 | 签名 APK | 连接手机 1 |
| :--- | :--- | :--- |
| 安卓手机 | [下载手机端][phone] | 选择手表类型并开启接收 |
| 可安装 APK 的全安卓手表 | [下载全安卓手表端][classic] | 经典蓝牙，无需 Google Play 服务 |
| Wear OS 手表 | [下载 Wear OS 手表端][wear] | Wear OS 数据层，需要 Google Play 服务 |

用电脑安装可选 [全安卓双端包][android] 或 [含三个 APK 的通用包][all]。两种压缩包均带 Windows 安装助手和校验清单。**Wear OS 手表端只能装在手表上**，装到手机上会覆盖手机端。

> [!IMPORTANT]
> 从 [WatchRemote v0.2.0][old] 迁移时，请先停用旧版接收服务，再分别安装新版并重新授权。两代应用的包名和通信协议不同，不能混用。

## 蓝环怎么用

<img src="docs/images/watch.png" width="100%" alt="手表界面从左到右为方屏深色视频、浅色小说、控制面板和圆屏视频">

手指离开表面后，手机执行对应手势。点顶部中间的图标切换视频和小说。右上角的 **「…」** 可以调整深浅色、圆屏或方屏布局，也能设置表冠、转腕和防误触。

| 在手表上操作 | 刷视频 | 读小说 |
| :--- | :--- | :--- |
| 向上滑，或点环下方 | 下一条 | 下一页 |
| 向下滑，或点环上方 | 上一条 | 上一页 |
| 左滑 / 右滑 | 手机同向滑动 | 下一页 / 上一页 |
| 轻点中心 | 暂停或继续 | 下一页 |
| 长按中心 | 打开音量和返回面板 | 打开音量和返回面板 |
| 点底部「自动」 | 定时切换，默认 12 秒 | 定时翻页，默认 25 秒 |

长按「自动」可选间隔，在手机上能按秒微调到 **3–120 秒**。切换手机、断线或离开蓝环时，自动操作会停止。双击默认关闭，开启后也只对抖音、抖音极速版和本地练习页生效。

## 保留原配对，再连一部手机

<img src="docs/images/phone.png" width="100%" alt="手机端深色首页、手机 2 的两分钟邀请页、小说翻页手势校准页">

1. **连手机 1**　在已配对的手机上点「连接手表」，选择手表类型并开启接收。全安卓手表还需在手机上选定手表，再到手表的「… → 手机连接 → 选择手机 1」选中它。
2. **邀请手机 2**　在另一部手机上点「手机 2 连接 → 发出两分钟邀请」。手表点「… → 手机连接 → 添加手机 2」，选择对应的 **四位编号**。核对两端的 **六位数字**，一致后在双方确认。只用一部手机可以跳过这步。
3. **试一次手势**　在各自的手机上启用「轻拨 · 腕上遥控」无障碍服务，选好目标应用，先到「手势练习」试滑。阅读器翻页方向不对时，可在「手势校准」调整方向、距离和时长。

手机 2 通过低功耗蓝牙连接，需要支持 BLE 广播和 GATT 服务端。首次授权后，开启接收即可重连。**手表每次只控制当前选中的手机**，断开后不会自动切到另一部。

<details>
<summary><strong>已连接，手机却没有响应？</strong></summary>

保持手机亮屏、解锁，让选中的应用位于前台。确认手表左上角的编号正确，再检查手机端的接收状态和无障碍服务。若练习页正常，请重新核对目标应用和手势校准。更多步骤见 [安装与排查](安装说明.md)。

</details>

<details>
<summary><strong>手表能看到手机屏幕吗？</strong></summary>

手表发送方向、点击等预设动作，手机在本机生成手势。轻拨不传输屏幕截图、页面文字或任意触点坐标。两端均未申请直接访问互联网的权限。Wear OS 系统通道可能经网络转发。详见 [连接与权限](docs/开发指南.md)。

</details>

## 开发与验证

手机和两种手表构建共通过 **130 项测试**，三种构建的 Android Lint 均无报错或警告。已在 Android 8.0 模拟器上安装并启动手机端和全安卓手表端。**实体手表与双手机的无线联测仍待完成**，表冠、侧键和第三方应用的实际响应取决于设备与系统。

- [验证记录与模拟器截图](验证记录.md) · [安装包 SHA-256][sums] · [签名证书指纹][cert]
- [工程结构与构建步骤](docs/开发指南.md) · [旧版源码][legacy] · [MIT 许可](LICENSE) · [第三方许可](第三方许可.txt)
- 想先试试手感？下载 [v1.2.0 源码](https://github.com/Promise0102/WatchRemote/archive/refs/tags/v1.2.0.zip) 并解压，用浏览器打开 `preview/index.html`，即可在本地模拟滑动、翻页和切换手机。

[phone]: https://github.com/Promise0102/WatchRemote/releases/download/v1.2.0/WatchRemote-phone-v1.2.0.apk
[classic]: https://github.com/Promise0102/WatchRemote/releases/download/v1.2.0/WatchRemote-watch-android-v1.2.0.apk
[wear]: https://github.com/Promise0102/WatchRemote/releases/download/v1.2.0/WatchRemote-watch-wearos-v1.2.0.apk
[android]: https://github.com/Promise0102/WatchRemote/releases/download/v1.2.0/WatchRemote-Android-v1.2.0.zip
[all]: https://github.com/Promise0102/WatchRemote/releases/download/v1.2.0/WatchRemote-all-v1.2.0.zip
[sums]: https://github.com/Promise0102/WatchRemote/releases/download/v1.2.0/SHA256SUMS.txt
[cert]: https://github.com/Promise0102/WatchRemote/releases/download/v1.2.0/CERTIFICATE-SHA256.txt
[old]: https://github.com/Promise0102/WatchRemote/releases/tag/v0.2.0
[legacy]: https://github.com/Promise0102/WatchRemote/tree/v0.2.0
