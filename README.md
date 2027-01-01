<p align="center">
  <img src="docs/images/cover.png" width="100%" alt="WatchRemote 轻拨 v1.2.6 · 在手表上滑动切视频、轻点翻页，切换控制两部安卓手机">
</p>

<p align="center">
  <strong><a href="https://github.com/Promise0102/WatchRemote/releases/download/v1.2.6/WatchRemote-Android-v1.2.6.zip">下载全安卓双端包 · v1.2.6</a></strong>
  &nbsp; · &nbsp; <a href="https://github.com/Promise0102/WatchRemote/releases/tag/v1.2.6">全部安装包</a>
  &nbsp; · &nbsp; <a href="安装说明.md">安装指南</a>
  &nbsp; · &nbsp; <a href="docs/开发指南.md">从源码构建</a>
</p>

**轻拨**把手表变成手机的触控板。刷抖音时，上滑换一条，轻点暂停。读小说时，轻点蓝环即可翻页。想换到另一部手机，点表盘左上角的手机编号就行，原来的系统配对可以保留。

## v1.2.6 · 三点菜单、转腕与常亮

**轻点或长按右上角的蓝色三点按钮**，就能打开「更多操作」。按钮往屏幕内侧移了一点，点在下边缘或手指滑出时，都不会误切到上一条。要回退，仍可点蓝环正上方的提示点或向下滑。

这次还加入了[小幅转腕、离线试转和全局常亮](#跨应用常亮与小幅转腕)。[查看完整更新日志](docs/更新日志-v1.2.6.txt)

## 下载安装

手机和手表都需要 **Android 8.0 或更高版本**。两部手机安装同一个手机端，手表按系统选一个版本。

**手机端已是 v1.2.2 至 v1.2.5，只需更新手表端。** 安装同类型的签名 APK 即可覆盖升级，无需重新配对。更早版本的手机建议同步升级，以使用多应用识别。

| 设备 | v1.2.6 签名 APK | 连接手机 1 |
| :--- | :--- | :--- |
| 安卓手机 | [下载手机端][phone] | 选择手表类型并开启接收 |
| 可安装 APK 的全安卓手表 | [下载全安卓手表端][classic] | 经典蓝牙，无需 Google Play 服务 |
| Wear OS 手表 | [下载 Wear OS 手表端][wear] | Wear OS 数据层，需要 Google Play 服务 |

用电脑安装可选 [全安卓双端包][android] 或 [含三个 APK 的通用包][all]。两种压缩包均带 Windows 安装助手和校验清单。**Wear OS 手表端只能装在手表上**，装到手机上会覆盖手机端。

> [!IMPORTANT]
> 从 [WatchRemote v0.2.0][old] 迁移时，请先停用旧版接收服务，再分别安装新版并重新授权。两代应用的包名和通信协议不同，不能混用。

## 蓝环怎么用

<img src="docs/images/watch.png" width="100%" alt="手表界面从左到右为方屏深色视频、浅色小说、控制面板和圆屏视频">

点顶部中间的图标切换视频和小说。**读小说时，点左侧回上一页，点右侧翻下一页。** 控制面板里，左侧小蓝环收起面板，右侧齿轮打开设置。

| 在手表上操作 | 刷视频 | 读小说 |
| :--- | :--- | :--- |
| 向上滑，或点环下方 | 下一条 | 下一页 |
| 向下滑，或点环上方 | 上一条 | 上一页 |
| 点左侧 | 手机右滑 | 上一页 |
| 点右侧 | 手机左滑 | 下一页 |
| 向左滑动 | 手机左滑 | 下一页 |
| 向右滑动 | 手机右滑 | 上一页 |
| 轻点中心 | 暂停或继续 | 下一页 |
| 长按中心 | 打开音量和返回面板 | 打开音量和返回面板 |
| 点底部「自动」 | 定时切换，默认 12 秒 | 定时翻页，默认 25 秒 |

长按「自动」可选间隔，在手机上能按秒微调到 **3–120 秒**。切换手机、断线或离开蓝环时，自动操作会停止。双击默认关闭，开启后也只对抖音、抖音极速版和本地练习页生效。

## 跨应用常亮与小幅转腕

- **全局常亮**　手表点「… → 屏幕常亮 → 全局常亮」，先试 15 分钟。还可选 30 分钟、60 分钟或直到手动关闭。在同一页面点「结束全局常亮」，或用通知栏里的「结束常亮」停止。
- **避免大幅翻腕**　手表点「… → 转腕与表冠 → 转腕测试与调节」，选高档，保持表面朝向自己，轻转约 12–15° 再回正。确认计数后返回上一级开启转腕遥控。

<p align="center">
  <img src="preview/screen-awake.png" width="30%" alt="手表亮屏模式选择">
  &nbsp;
  <img src="preview/global-awake.png" width="30%" alt="全局常亮的时长和退出选择">
  &nbsp;
  <img src="preview/wrist-trial.png" width="30%" alt="高档小幅转腕的模拟输入测试">
</p>

全局常亮只在手表上提供亮屏请求，不会强制唤醒手动关闭的屏幕，也不会在后台遥控手机。系统落腕息屏、遮挡、锁屏及省电策略可能优先。若翻腕仍黑屏，点「系统显示设置」，检查是否有「系统及第三方应用常亮」。长时间亮屏会增加耗电。

## 多应用识别

在手机的 **「刷视频 → 目标应用」** 勾选红果免费短剧、抖音、快手等应用。在 **「读小说 → 目标应用」** 搜索「阅读」或 Legado，勾选使用的版本。每类可多选，点「保存选择」并确认。开启「设置 → 跟随前台应用」后，手表会在状态同步时切换模式。

<p align="center">
  <img src="preview/phone-select-video.png" width="39%" alt="视频多选示例，红果和抖音可以同时勾选">
  &nbsp;&nbsp;
  <img src="preview/phone-select-book.png" width="39%" alt="阅读多选示例，同名版本单独选择">
</p>

上述画面由测试环境提供示例应用列表。识别推荐仅用于排序和搜索。每台手机只控制自己勾选的应用，切换前台应用时会停止自动操作。具体点按或滑动效果由播放页、阅读器的设置决定。

## 表冠与滑动返回

手表进入 **「… → 转腕与表冠 → 表冠灵敏度」**，选低、中、高三档，直接在本页试转。进度条显示旋转量，计数只在手表上变化。默认中档已调低灵敏度，若仍容易连跳，换到低档试试。

<p align="center">
  <img src="preview/wrist-menu.png" width="30%" alt="新版转腕与表冠设置入口">
  &nbsp;
  <img src="docs/images/android8-crown-default.png" width="30%" alt="表冠灵敏度默认中档">
  &nbsp;
  <img src="docs/images/android8-crown-low.png" width="30%" alt="低档试转，记录一次触发">
</p>

- 设置里左滑或右滑都返回上一级。上下滑动仍滚动列表，蓝环主页左右滑仍遥控手机。
- 从控制面板的齿轮进入设置时，横滑先回控制面板，再横滑收起。中央箭头仍让手机返回。
- 手机版「设置」列表支持横滑回首页。手势校准的滑块不受影响。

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

手机和两种手表构建共通过 **297 项测试**，三种构建的 Android Lint 均无报错或警告。已在两个手表构建中测试三点菜单、转腕输入、传感器切换、无障碍点击、前台与全局常亮。**实体手表与双手机的无线联测仍待完成**，表冠、侧键和第三方应用的实际响应取决于设备与系统。

- [v1.2.6 更新日志](docs/更新日志-v1.2.6.txt) · [验证记录与模拟器截图](验证记录.md) · [v1.2.6 安装包 SHA-256][sums] · [签名证书指纹][cert]
- [工程结构与构建步骤](docs/开发指南.md) · [旧版源码][legacy] · [MIT 许可](LICENSE) · [第三方许可](第三方许可.txt)
- 想先试试手感？下载 [v1.2.6 源码](https://github.com/Promise0102/WatchRemote/archive/refs/tags/v1.2.6.zip) 并解压，用浏览器打开 `preview/index.html`，即可在本地模拟滑动、翻页和切换手机。

[phone]: https://github.com/Promise0102/WatchRemote/releases/download/v1.2.6/WatchRemote-phone-v1.2.6.apk
[classic]: https://github.com/Promise0102/WatchRemote/releases/download/v1.2.6/WatchRemote-watch-android-v1.2.6.apk
[wear]: https://github.com/Promise0102/WatchRemote/releases/download/v1.2.6/WatchRemote-watch-wearos-v1.2.6.apk
[android]: https://github.com/Promise0102/WatchRemote/releases/download/v1.2.6/WatchRemote-Android-v1.2.6.zip
[all]: https://github.com/Promise0102/WatchRemote/releases/download/v1.2.6/WatchRemote-all-v1.2.6.zip
[sums]: https://github.com/Promise0102/WatchRemote/releases/download/v1.2.6/SHA256SUMS.txt
[cert]: https://github.com/Promise0102/WatchRemote/releases/download/v1.2.6/CERTIFICATE-SHA256.txt
[old]: https://github.com/Promise0102/WatchRemote/releases/tag/v0.2.0
[legacy]: https://github.com/Promise0102/WatchRemote/tree/v0.2.0
