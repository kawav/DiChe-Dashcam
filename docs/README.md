# Windows 开发、打包与验证

[返回项目首页](../README.md) · [随包车机说明](车机使用说明.txt) · [English overview](../README.en.md)

## 批量合成录像

在两台开发模拟器已启动且 debug APK 已构建时，运行 `./docs/prepare-timeline.ps1`。脚本仅针对 BYD-Vehicle，为每次运行新建带时间戳的样本目录，生成 10 天内的 96 段普通录像、24 段锁定视频。保留已有样本。授权车机的 Recorder 后点刷新，可在两端拖动时间拉条测试跨批定位。手机端远程列表需要重新配对以获取新快照。

## 实车测试清单

[实车测试清单](实车测试清单.md) 包含现场取证、测试顺序和双端日志导出步骤。在仓库根目录运行 `node docs/build-field.mjs`，即可在 `dist` 下生成手机离线版 `DiChe-field.html` 和纯文本版 `DiChe-field.txt`，无需联网或安装依赖。用浏览器打开 HTML，可记录结果和备注。浏览器可能限制本地文件存储，离开前请下载 TXT 或复制结果。填写后的结果和车机诊断包不要提交到仓库。

项目仓库链接默认指向 https://github.com/kawav/DiChe-Dashcam 。自行构建时可用 Gradle 属性 `mobileRepo` 指定 HTTPS 仓库地址。安装码直接提供车机已安装的通用 APK。仓库无 Release 时也可使用。安装包只含内置合成测试片，不包含应用数据。

## 构建环境

使用 Windows x64 和 PowerShell 7.2 以上版本。建议从仓库根目录运行命令。路径取自当前进程和用户级环境变量，脚本不会更改系统设置。

| 组件 | 项目配置 | 如何准备 |
| --- | --- | --- |
| JDK | Java 源码级别 17，本机验证使用 JBR 25 | `JAVA_HOME` 指向带 `jlink.exe` 的 JDK。默认尝试 Android Studio 自带的 `jbr` |
| Android SDK | Platform 36、Build Tools 36.0.0 | 用 Android Studio 的 SDK Manager 安装，`ANDROID_HOME` 指向 SDK 根目录。若有 `local.properties`，其中的 `sdk.dir` 应指向同一目录 |
| Gradle | Wrapper 9.3.1、Android Gradle Plugin 9.1.0 | [Wrapper 配置](../gradle/wrapper/gradle-wrapper.properties)含发行包 SHA-256，无需全局安装 |
| FFmpeg 和 ffprobe | [Gyan Essentials 9.0.2](https://github.com/GyanD/codexffmpeg/releases/tag/9.0.2) | 脚本通过 `curl.exe` 下载并用 `tar.exe` 解压，校验 7z 和两个工具的 SHA-256 |
| Platform Tools | ADB | 仅连接测试设备时需要，以下设备测试命令假定 `adb` 在 PATH 中 |

调试应用的包名为 `com.kawav.byddashcamsplitter.probe`。最低 API 23，目标 API 35，编译 API 36。版本和包名在 [app/build.gradle](../app/build.gradle) 维护。更改版本时同时核对报告版本、界面标题和车机说明。

## 一键打包

```powershell
pwsh -NoProfile -File .\docs\build.ps1
```

1. [dependencies.ps1](dependencies.ps1) 检查 SDK、JDK 和 Wrapper，准备 `.cache/` 中的 FFmpeg 与 ffprobe。Android Studio 首次直接构建前，可单独运行它一次。
2. [fixture.gradle](fixture.gradle) 在 Gradle 的 `preBuild` 前生成 `app/build/generated/probeAssets/test.mp4`。合成片为 3520×1080、25 FPS、5 秒，带网格、帧序号和四块不同颜色的副视角。该目录是主应用的素材来源。不要往里面放真实录像。
3. [build.ps1](build.ps1) 使用仓库自带的 `gradlew.bat` 执行 `:app:assembleDebug` 和 `:app:lintDebug`，从输出元数据读取版本号，计算 APK 摘要并调用 [test.ps1](test.ps1)。
4. 检查通过后，脚本将新建的交付目录压缩成 ZIP，并生成对应的 SHA-256。只复制应用 APK、校验文件、车机说明、MIT 许可证和 ZXing Core 许可。已有同名输出会保留，脚本停止并提示选择新名称。

首次构建需要联网获取 Gradle、插件及工具。依赖已缓存后可运行以下命令进行干净构建，也可只复查成品。

```powershell
pwsh -NoProfile -File .\docs\build.ps1 -Offline -Clean -Name DiLink-check
pwsh -NoProfile -File .\docs\test.ps1 -Offline -Apk .\dist\DiLink-check\DiChe-v0.14.0-debug.apk
```

`-Clean` 执行 Gradle 的 `clean`，原有 `dist/` 不受影响。`-Offline` 禁止工具下载并传入 Gradle 的 `--offline`，须先完成一次在线构建以缓存 Wrapper 发行包。省略 `-Name` 会按版本和时间生成目录名。

```text
dist/
  DiLink-check/
    DiChe-v0.14.0-debug.apk
    DiChe-v0.14.0-debug.apk.sha256
    车机使用说明.txt
    LICENSE
    ZXing-Core.txt
  DiLink-check.zip
  DiLink-check.zip.sha256
```

使用 Android 默认调试签名，只用于测试。更换开发机或调试密钥后可能无法覆盖安装。请先导出旧诊断记录，再决定是否卸载。不要提交签名密钥、口令或个人 SDK 路径。

### 发布签名

默认命令使用调试签名。正式渠道使用 `build.ps1 -Release`，先在本地安全配置 `BYD_RELEASE_STORE`（仓库外密钥库路径）、`BYD_RELEASE_ALIAS`、`BYD_STORE_PASSWORD` 和 `BYD_KEY_PASSWORD`。脚本调用 assembleRelease、lintRelease 和 zipalign，apksigner 从环境读取密码，签名后按非调试 APK 复验。复验该成品时给 `test.ps1` 传 `-Release`。不要在 Git、命令行参数或构建日志中写入密码。此处没有内置正式发布密钥。同包名换签名不能直接覆盖调试安装，先导出需要保留的诊断和旧版应用私有文件。

Windows 维护者也可使用 `-Release -SigningDirectory <仓库外目录>`。此模式读取别名为 `diche-release` 的 `diche-release.p12` 和用当前 Windows 用户的 `ConvertFrom-SecureString` 保护的 `store-password.dpapi`。只在签名时解密。另行安全备份密钥库和可恢复的口令，跨系统迁移时不能仅依赖本机加密文件。

v0.11.0 开始采用长期签名。发布前请用 `apksigner verify --print-certs` 核对公开证书 SHA-256 为 `a220df74dddde047393a3c69561180194a07b9a89b888a3dd81aefcea4f06bf3`。调试签名与此证书不同，迁移前先备份重要成品和应用专属文件，再卸载旧版并安装正式版。已经使用此证书的用户可正常覆盖升级。

## 发布和更新检查

GitHub Releases 使用 `v主版本.次版本.修订号`，例如 `v0.11.0`。升级时同时递增 `versionCode`，保持签名一致。把更新内容写在 Release 正文，建议使用短段落和项目符号，应用以纯文本展示。将对应 APK 单独附到正式 Release，保留构建脚本生成的名称。仅推送源码或只创建标签不会触发更新提醒。

v0.16.0 起，应用读取仓库 `main` 分支根目录的 [version.json](../version.json)。清单读取失败、结构不合法或比本机或已缓存版本更旧时，改用 [GitHub 最新正式版接口](https://docs.github.com/en/rest/releases/releases#get-the-latest-release)。旧客户端仍依赖 API 和 Release 正文，请保留独立 APK。只要有可用的成功记录，启动检查在六小时内复用。手动检查绕过本地缓存。失败不重置成功时间。缓存只在同一版本代码和同一仓库内复用。

主渠道包含正式版 APK 信息。调试包不会安装正式版。自定义仓库使用 `https://github.com/owner/repo`，文件下载地址从配置的仓库、标签和固定文件名构造。下载后核对长度、SHA-256、包名、版本和签名，安装前复验。首次授权和覆盖升级见 [v0.13.0 验证](verification-0.13.md) 和 [v0.16.0 验证](verification-0.16.md)。

### 发布静态清单

1. 准备 [三语说明](releases/v0.16.0.json)，按版本命名为 `docs/releases/v主.次.修订.json`。缺少对应文件时使用 Release 正文。上传正式 APK 并发布后，再更新稳定清单。
2. [GitHub Actions](../.github/workflows/version.yml) 处理正式 Release 的发布事件，也可手动运行。它从最新 Release 下载 APK 并交给 [生成器](update-manifest.mjs)，使用 Android SDK 中的 aapt 和 apksigner 核对应用、版本和公开证书。清单日期取发布时刻的 UTC 日期。不会上传签名密钥。
3. 工作流仅向原仓库的 main 分支提交清单。若分支保护限制写入或发布时 GitHub 尚未返回最新版本，请在 Actions 查看结果，按需手动重跑。下一次推送公开分支前先同步该提交，避免把清单回退。分叉仓库需自行配置仓库、签名指纹和应用标识。
4. 发布后核对 Raw 文件与 Release 附件的版本、大小和摘要。缓存或网络异常时，请在诊断操作日志中查看 Raw、API、HTTP 状态、耗时与缓存命中情况。

本地复核需准备 Node.js 22 以上、JDK 和 Android SDK。把最新正式版接口响应保存到仓库外或忽略目录，传入原始 APK 和临时输出路径。省略第三个参数会更新根目录清单。不要用未发布的版本覆盖正式清单。

```powershell
node docs/update-manifest.mjs .cache/latest.json $apk .cache/version-preview.json
```

[UpdateTest](../app/src/androidTest/java/com/kawav/probe/UpdateTest.java) 在测试 APK 内模拟版本，不创建线上 Release。双端回归包含该项。单独测试请在已部署的专用模拟器执行

```powershell
adb -s <模拟器序列号> shell am instrument -w -e suite updates com.kawav.byddashcamsplitter.probe.test/com.kawav.probe.SmokeTest
```

[MIT 许可证](../LICENSE) 与 [ZXing Core 第三方许可](ZXing-Core.txt) 由 Gradle 从仓库生成离线资源，并随 ZIP 分发。更换二维码依赖时同步更新许可。

## 自动检查与设备测试

打包检查涵盖 APK 摘要、签名、应用 ID、调试标志、最低系统版本、启动 Activity 和权限。双端版允许 INTERNET、可选的 CAMERA 和 MANAGE_EXTERNAL_STORAGE，以及截至 API 29 的旧版读取权限和截至 API 28 的旧版写入权限。此调试包用于侧载测试。脚本检查 APK 的 `assets/` 只有合成测试片，再用 ffprobe 确认其为单轨 H.264、分辨率正确且可解码 125 帧。Lint 报告位于 `app/build/reports/lint-results-debug.html`。

以下步骤适用于专用模拟器或开发设备。只连接一台测试设备，或设置 `ANDROID_SERIAL` 指定目标。打包脚本不会自行安装或启动应用。

```powershell
.\docs\dependencies.ps1
.\gradlew.bat assembleDebug assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w com.kawav.byddashcamsplitter.probe.test/com.kawav.probe.SmokeTest
```

[SmokeTest](../app/src/androidTest/java/com/kawav/probe/SmokeTest.java) 默认使用合成片。若应用私有目录 `cache/smoke/` 下已放入 `five.mp4` 和 `evt.mp4`，则使用这两段经授权的原片。请使用下方原片测试脚本执行导入和清理。不要将 androidTest APK 分发给车主。

`INSTRUMENTATION_CODE: -1` 表示裁剪数量、最少帧数、递增时间戳、默认 ZIP 白名单以及181 MiB 附件打包与缺失附件跳过检查通过。还要查看返回摘要中的异常项数。双路启动或其他能力检查可能因设备限制失败。

## 双模拟器联调

### 智能互联

v0.14.0 在「连接」页通过 UDP 组播和广播查找车机，Android NSD 可补充候选地址。车机仅对本地发现请求回复本次服务信息，手机固定车机证书后用 TLS 检查实际可达性。发现不授予录像访问权限，首次授权需比对验证码。关闭自动发现可使用原配对码。新增权限用于查询网络和在发现期间接收 Wi-Fi 组播。

双端录制、恢复测试环境和实车注意事项见 [智能互联验证](verification-0.14.md)。测试录屏和配对信息只保留在本地。

### 手动操作和实时观察

已准备两台 AVD、安装调试 APK 和合成录像后，在资源管理器中双击 [manual-test.cmd](manual-test.cmd)，或在仓库根目录运行 `pwsh -NoProfile -File .\docs\manual-test.ps1`。启动器会打开模拟器和应用，显示两个 wlan0 地址，在终端以不同颜色追加应用事件。首行是各端最近的事件。只打开应用可加 `-Once`。若模拟器先前以无窗口方式启动，请先结束对应的无窗口实例再启动。不会自动重装应用、切换角色或授予文件权限。

1. 横屏选「车机端」，竖屏选「手机端」。车机若显示 0 段，点「选择 Recorder 文件夹」，进入 Recorder（不是 Recordings），点 USE THIS FOLDER → ALLOW。应能看见 Event 和 Normal 两段合成片。
2. 先在车机选 Normal，勾选两个视角，拖动手柄选中第 2 到第 7 秒，点击「开始剪裁」。在「任务」看到两个约 5 秒的 MP4。也可再启动一次并中途取消。
3. 两端进入「连接」，手机点选自动发现的车机。需要改测扫码时，在车机点「保存二维码」。点回终端，按 **C**，将车机相册最新的应用码图复制到手机 Pictures/BYD_link_test.png，覆盖上次测试图片。等待几秒后，在手机端点「从相册识别」。核对两端验证码并在车机点「允许」。
4. 手机选择 Event，提交剪裁，观察两端任务进度，再在手机保存成品。车机「停止共享」后，原配对不能再访问。若想用浏览器下载，从车机「任务」选择成品并生成下载码。手机应用的相册识别只接受配对码。虚拟 Wi-Fi 地址不保证能从真实手机直接访问。
5. 在终端按 **L** 保存两端诊断文本至 `returns/`，按 **Q** 结束观察，模拟器仍运行。日志来自调试 APK 的操作记录，不包括所有系统事件。不要公开码图或未检查的日志。

自动回归可运行 `pwsh -NoProfile -File .\docs\test-all.ps1 -Offline -Visible`。此命令会重装调试包并运行测试，可能打断当前应用会话，不要和手动操作同时执行。后台编解码、网络和授权测试看终端结果，不会逐个点击界面。

### 准备测试环境

需要 Windows 版 SDK Command-line Tools（含 `android.exe`、`avdmanager.bat`）、已启用的 WHPX 和完整 JDK。使用 PowerShell 7 在项目根目录运行。脚本从本机 SDK 读取路径，按 AVD 名称定位设备，不依赖固定端口。

```powershell
.\docs\setup-emulators.ps1
.\docs\start-emulators.ps1 -Headless
.\docs\deploy.ps1 -Offline -Smoke
.\docs\prepare-samples.ps1
.\docs\test-network.ps1
```

首次构建未缓存依赖时去掉部署命令的 `-Offline`。安装后可用 `setup-emulators.ps1 -Offline` 检查复用。启动时省略 `-Headless` 可打开交互窗口，已运行的实例会保留原启动方式。启动日志在 `.cache/emulators/`。若需重启，先确认 AVD 名称，再用 `adb -s <序列号> emu kill` 关闭指定实例。使用独立 Gradle 进程，避免复用缺失 jlink 的其他 IDE 运行时。

部署可选 `-Target BYD-Mobile` 或 `-Target BYD-Vehicle`。样本脚本默认往虚拟车机双目录写入 15 秒合成片，按内容摘要区分，不覆盖不同内容。若明确传入 `-Five` 或 `-Evt` 本机录像路径，原片会保存在该虚拟设备共享卷，测试后自行清理。请勿对个人设备执行这些测试。

车机模拟器使用 API 32、1920×1080、240 dpi，手机模拟器使用 API 35、1080×2400、420 dpi。两端需在共享虚拟 Wi-Fi 上直接通信。模拟器测试无法验证实车热点的隔离策略。

### 回归脚本

- [test-all.ps1](test-all.ps1) 依次准备环境、安装 APK、两端各跑一次合成诊断、批量删除与更新回归、校验样本、双向网络、HTTP 和 TLS 测试，最后收集日志。依赖缓存后可加 `-Offline`。通过 `-SkipBuild` 复用本地 APK 和测试 APK，两者须来自同一次构建。
- [test-transfer.ps1](test-transfer.ps1) 在手机实例内使用临时的 181 MiB 合成数据，分别验证整包、分段重组、后缀区间及错误响应。[LinkTest](../app/src/androidTest/java/com/kawav/probe/LinkTest.java) 在车机实例上走本机 Wi-Fi 地址，检查 TLS、识码、授权、重复请求、五个裁剪区域、原视频、副视角附加选项、视角过滤及远程倍速。此测试会临时写入并清理自己的合成视频。这两项均不替代两台设备的实际交互。
- 双端手动回归时在虚拟车机切换到车机端并授权 Recorder。开启配对，检查自动选择的 wlan0 地址，点「保存二维码」，执行 [copy-test-qr.ps1](copy-test-qr.ps1)。在手机端「从相册识别」选择 BYD_link_test.png。若图片索引尚未完成，请稍候重开选择器。对照验证码后允许，提交剪裁，核对下载前后文件 SHA-256。测试后停止共享并删除码图。
- [test-video.ps1](test-video.ps1) 接受 `-Path` 和可选的 `-Width`、`-Height`、`-DurationMs`，检查单轨 AVC、帧数、单调时间戳和时长（容差 100 ms）。[test-originals.ps1](test-originals.ps1) 传入 `-Five` 和 `-Evt` 的完整本地路径，使用 ADB 二进制流和 run-as 送入虚拟车机应用私有测试目录。逐个核对摘要后试切，退出时删除原片及短片。请只在专用 AVD 使用。加入 `-Single` 后改用 [v0.15.0 录像布局和声音验收流程](verification-0.15.md)，按需传入 `-AudioFixture` 和 `-Device`。
- [collect-logs.ps1](collect-logs.ps1) 仅从两个专用调试应用读取现有操作日志、目录统计和检测报告，保存在 `returns/`，不自动收集媒体。用配对测试编号关联两端操作。检查隐私后再手动分享。

## SD 卡测试

在专用设备的共享卷下，分别往 `Recorder/Event` 和 `Recorder/Normal/日期` 放一段测试 MP4。先测试「所有文件访问」直接读取，再关闭该权限，使用「只授权文件夹」选中 `Recorder`。每次重启应用，检查两类计数、首字节读取和试切。另测授权被拒、未挂载、空目录、仅扫描后导出。模拟器使用共享卷验证，实际卡槽须在车机复测。

[StorageIndex.java](../app/src/main/java/com/kawav/probe/StorageIndex.java) 只递归默认双目录或用户指定的目录，扫描上限为 500 个目录、20,000 个条目，最多向下 10 层。忽略 `Android`、`*_split` 子目录。读取 `storage.json` 的 `allFiles`、`checks`、`truncated`、`event` 和 `normal`。系统可能隐藏未授权文件，零条结果不一定表示空卡。

[Events.java](../app/src/main/java/com/kawav/probe/Events.java) 在应用私有目录记录主要操作和异常类型，日志达到约 256 KiB 后重置。日志和目录统计不包含目录文件清单。当前 ZIP 的最终保存结果只能在之后的导出中看到。仅扫描时可能没有 `report.json`，也可能保留上一次视频检测结果，请核对版本和时间。

## 分析车机回传

将回传 ZIP 和解压内容放在 Git 忽略的 `returns/` 目录。先读 `summary.txt`，再检查 `report.json` 的 `complete`、`selection` 和 `checks`。如果测试中断，最后一个 `running` 项能帮助定位问题。原片的文件描述符和 seek 结果用于判断文件提供方的读取能力，外部卷的应用目录写入测试不能代表记录仪卡任意目录可写。

[Diagnostics.java](../app/src/main/java/com/kawav/probe/Diagnostics.java) 枚举能力与输入轨道。[Transcode.java](../app/src/main/java/com/kawav/probe/Transcode.java) 和 [GlPipe.java](../app/src/main/java/com/kawav/probe/GlPipe.java) 逐路执行解码、GPU 裁剪和编码。重点核对实际编解码器名称、`stage`、`rendered`、`encoded`、`nonIncreasingPts` 和 `transcodeMs`。应用会单独测试 800×580 编码器启动，不生成含状态栏的实际视频。

| 测试输出 | 原片左上角坐标 | 尺寸 |
| --- | --- | --- |
| 五向主画面 | (0, 0) | 1920×1080 |
| 五向拼图左上格 | (1920, 0) | 800×540 |
| EVT 左上格 | (0, 0) | 960×540 |

## 提交前检查

```powershell
git status --short
git ls-files --cached --ignored --exclude-standard
git diff --cached --check
git diff --cached --stat
```

第二条命令应无输出。只提交源码、Wrapper、脚本、文档和已检查的合成素材演示。首页引用 `docs/media/` 中的基础演示 MP4 和对应动图，其他测试录屏只保留在仓库外。更新演示时，请检查全部画面和媒体元数据，避开系统通知、二维码、连接地址和真实录像。首次公开前请同时检查所有待推送提交的作者、提交者、提交说明和历史文件。
