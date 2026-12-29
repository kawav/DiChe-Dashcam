package com.kawav.probe;

import java.util.*;

/** UI labels only. Do not translate file names, IDs or diagnostic records. */
final class UiText {
    private static final Map<String,String[]> words=new HashMap<>();
    static {
        String data="""
        已取消授权，原有设置不变。|已取消授權，原有設定不變。|Canceled. Your settings are unchanged.
        请选择 Recorder，里面应有 Normal 或 Event。|請選擇 Recorder，裡面應有 Normal 或 Event。|Choose Recorder containing Normal or Event.
        请选择 SentryMode，里面应有 EVT。|請選擇 SentryMode，裡面應有 EVT。|Choose SentryMode containing EVT.
        系统无法选择文件夹，请切换到右侧标签授权存储访问。|系統無法選擇資料夾，請切換到右側分頁授權儲存空間存取。|Folder picker unavailable. Use the tab on the right to grant storage access.
        未开启存储权限。可重试，或切换到「仅授权录像目录」。|未開啟儲存權限。可重試，或切換到「僅授權錄影目錄」。|Storage access is off. Try again or use Folder access only.
        无法打开系统权限设置，请切换到「仅授权录像目录」。|無法開啟系統權限設定，請切換到「僅授權錄影目錄」。|Cannot open system settings. Use Folder access only.
        选择要更改的录像来源|選擇要更改的錄影來源|Choose a source to customize
        所选目录与录像类型不符，请重新选择。|所選目錄與錄影類型不符，請重新選擇。|This folder belongs to another category. Select a matching folder.
        管理录像来源|管理錄影來源|Manage recording sources
        可移动存储|卸除式儲存空間|Removable storage
        共享存储|共用儲存空間|Shared storage
        %d 条录像|%d 筆錄影|%d clips
        1 条录像|1 筆錄影|1 clip
        三类录像都已授权。更换存储卡后，可为对应目录重新授权。|三類錄影都已授權。更換記憶卡後，可為對應目錄重新授權。|All three categories are authorized. Grant access again if you change the SD card.
        行车记录仪已授权。需要哨兵录像时，再授权 SentryMode。|行車記錄器已授權。需要哨兵錄影時，再授權 SentryMode。|Dashcam access granted. Add SentryMode if you need sentry clips.
        哨兵目录已授权。需要普通或锁定录像时，再授权 Recorder。|哨兵目錄已授權。需要普通或鎖定錄影時，再授權 Recorder。|Sentry access granted. Add Recorder for normal or locked clips.
        已授权的目录可单独使用，缺少其他目录不影响查看。|已授權的目錄可單獨使用，缺少其他目錄不影響查看。|You can use the authorized folders even if others are missing.
        当前页|目前分頁|Selected tab
        存储权限仍已开启。若只想访问指定目录，请先授权下方目录，再到右侧标签关闭系统权限。|儲存權限仍已開啟。若只想存取指定目錄，請先授權下方目錄，再到右側分頁關閉系統權限。|Storage access is still on. For folder-only access, grant the folders below, then turn off storage access in the other tab.
        两个目录可分别授权，按需选择。没有哨兵录像可跳过 SentryMode。|兩個目錄可分別授權，按需選擇。沒有哨兵錄影可略過 SentryMode。|Grant either folder or both. Skip SentryMode if you have no sentry recordings.
        点下方授权按钮，在记录仪 SD 卡进入同名目录，点「使用此文件夹」→「允许」。|點下方授權按鈕，在記錄器 SD 卡進入同名目錄，點「使用這個資料夾」→「允許」。|Tap a button below, open the matching folder on the dashcam SD card, then tap “Use this folder” → “Allow”.
        请检查 SD 卡和目录名称，再点「重新检测」。|請檢查 SD 卡和目錄名稱，再點「重新檢測」。|Check the SD card and folder names, then tap Check again.
        目录名称不同？用「自定义目录」为某一类录像指定路径。|目錄名稱不同？用「自訂目錄」為某一類錄影指定路徑。|Different folder names? Use Custom folder to set a path for one category.
        一次授权，自动查找三类录像|一次授權，自動尋找三類錄影|One permission for all three categories
        自动查找记录仪 SD 卡和共享存储。已指定的目录优先，可在「自定义目录」中恢复自动。|自動尋找記錄器 SD 卡和共用儲存空間。已指定的目錄優先，可在「自訂目錄」中恢復自動。|Searches the SD card and shared storage. Saved paths take priority. Use Custom folder to restore automatic scanning.
        为「迪车录像」开启「允许管理所有文件」，返回后自动扫描。|為「迪車錄像」開啟「允許管理所有檔案」，返回後自動掃描。|Enable “Allow access to manage all files” for DiChe Dashcam, then return to scan automatically.
        此权限可读写共享存储中的其他文件。|此權限可讀寫共用儲存空間中的其他檔案。|This also allows reading and writing other files in shared storage.
        此权限可读取共享存储中的其他文件。|此權限可讀取共用儲存空間中的其他檔案。|This also allows reading other files in shared storage.
        哨兵模式  ·  SentryMode|哨兵模式  ·  SentryMode|Sentry mode  ·  SentryMode
        行车记录仪  ·  Recorder|行車記錄器  ·  Recorder|Dashcam  ·  Recorder
        重新授权 SentryMode|重新授權 SentryMode|Reauthorize SentryMode
        授权 SentryMode|授權 SentryMode|Allow SentryMode
        重新授权 Recorder|重新授權 Recorder|Reauthorize Recorder
        授权 Recorder|授權 Recorder|Allow Recorder
        迪车录像|迪車錄像|DiChe Dashcam
        锁定视频|鎖定影片|Locked
        哨兵录像|哨兵錄影|Sentry
        哨兵|哨兵|Sentry
        锁定|鎖定|Locked
        普通|普通|Normal
        普通 %d 条 · 锁定 %d 条 · 哨兵 %d 条|普通 %d 筆 · 鎖定 %d 筆 · 哨兵 %d 筆|Normal %d · Locked %d · Sentry %d
        锁定视频 %d 条、哨兵录像 %d 条将一并删除|鎖定影片 %d 筆、哨兵錄影 %d 筆將一併刪除|This also deletes %d locked and %d sentry recordings
        锁定 •  哨兵 ◆|鎖定 •  哨兵 ◆|Locked •  Sentry ◆
        单视角|單視角|Single
        四向|四向|4 views
        五向|五向|5 views
        待识别|待辨識|Unconfirmed
        仅支持普通剪裁|僅支援普通剪裁|Trim only
        支持分视角导出|支援分視角匯出|Split views
        不支持分视角导出|不支援分視角匯出|Cannot export separate views
        录像布局|錄影佈局|Layout
        修正录像布局|修正錄影佈局|Change layout
        重新识别|重新辨識|Detect again
        正在等待记录仪存储卡…|正在等待記錄器記憶卡…|Waiting for the SD card…
        点画面播放或暂停，设置起点和终点后剪裁完整画面。|點畫面播放或暫停，設定起點與終點後剪裁完整畫面。|Tap to play or pause. Set the start and end to trim the full frame.
        已开启存储权限|已開啟儲存權限|Storage access enabled
        仅授权录像目录|僅授權錄影目錄|Folder access only
        管理系统权限|管理系統權限|System permissions
        自定义目录|自訂目錄|Custom folder
        授权后默认启用。关闭仅停止扫描，保留原片和目录授权。|授權後預設啟用。關閉僅停止掃描，保留原片和目錄授權。|Granted folders are on by default. Turning one off keeps its files and permission.
        请在录像来源中开启需要查看的目录。|請在錄影來源中開啟需要查看的目錄。|Enable folders in Recording sources to see their videos.
        已禁用|已停用|Off
        已启用|已啟用|On
        已保存录像来源|已儲存錄影來源|Recording sources saved
        允许访问所有文件|允許存取所有檔案|All files access
        允许读取存储|允許讀取儲存空間|Allow storage access
        在系统权限请求中点「允许」。|在系統權限要求中點「允許」。|Tap “Allow” in the permission request.
        打开所有文件访问设置|開啟所有檔案存取設定|Open all files access settings
        在车机上使用？请在「设置 → 设备类型」选择「车机」，再回到录像页授权。|在車機上使用？請在「設定 → 裝置類型」選擇「車機」，再回到錄影頁授權。|Using a head unit? Select Car under Settings → Device type, then return to Clips to grant access.
        无法读取所选目录。请检查存储卡，重新选择或改用另一种方式。|無法讀取所選目錄。請檢查記憶卡，重新選擇或改用另一種方式。|Cannot read this folder. Check the SD card, then retry or use the other option.
        检查录像目录失败，请检查 SD 卡后刷新。|檢查錄影目錄失敗，請檢查 SD 卡後重新整理。|Folder check failed. Check the SD card and refresh.
        正在检查录像目录…|正在檢查錄影目錄…|Checking recording folders…
        未连接 Wi-Fi，请加入车机热点或使用手车互联|未連接 Wi-Fi，請加入車機熱點或使用手車互聯|Join the car hotspot or use phone integration.
        未找到可用地址，请打开车机热点或连接 Wi-Fi|找不到可用位址，請開啟車機熱點或連接 Wi-Fi|No local address. Start the car hotspot or join Wi-Fi.
        车机未响应，请检查两端能否互访，或改用车机热点|車機未回應，請檢查兩端能否互訪，或改用車機熱點|No reply. Check device isolation or use the car hotspot.
        连接中断，正在重试。请保持车机应用开启并检查 Wi-Fi|連線中斷，正在重試。請保持車機應用程式開啟並檢查 Wi-Fi|Reconnecting. Keep the car app open and check Wi-Fi.
        未发现车机，请打开车机「连接」页，或改用扫码|找不到車機，請開啟車機「連線」頁，或改用掃碼|No car found. Open Connect on the head unit or scan its QR.
        地址或配对码已变化，请重新搜索或扫码|位址或配對碼已變更，請重新搜尋或掃碼|Address or code changed. Search again or scan the new QR.
        互联协议不兼容，请更新两端应用|互聯協定不相容，請更新兩端應用程式|Protocol mismatch. Please update both apps.
        请在系统设置中允许局域网访问|請在系統設定中允許區域網路存取|Allow local network access in system settings.
        未收到手机响应，请打开手机应用并检查 Wi-Fi|未收到手機回應，請開啟手機應用程式並檢查 Wi-Fi|No phone response. Open the phone app and check Wi-Fi.
        自动重试已关闭，请重新连接|自動重試已關閉，請重新連接|Automatic retry is off. Reconnect manually.
        车机需要重新确认，请点选车机配对|車機需要重新確認，請點選車機配對|Tap the head unit to request approval again.
        尚未收到网页请求，请用手机浏览器扫码或切换地址|尚未收到網頁請求，請用手機瀏覽器掃碼或切換位址|No browser request. Scan the QR or switch addresses.
        网络已连通，等待手机发起配对|網路已連通，等待手機發起配對|Reachable. Start pairing on your phone.
        自动发现不可用，请改用扫码|自動探索無法使用，請改用掃碼|Discovery unavailable. Scan the QR instead.
        配对超时，请重新搜索|配對逾時，請重新搜尋|Pairing timed out. Search again.
        正在传输|正在傳輸|Sending
        正在播放|正在播放|Playing
        网页已连接|網頁已連線|Browser connected
        等待网页恢复，分享仍有效|等待網頁恢復，分享仍有效|Browser inactive. Sharing remains available.
        等待手机扫码|等待手機掃碼|Waiting for a scan
        等待手机发现或扫码|等待手機探索或掃碼|Open Connect on your phone or scan the QR
        正在准备互联|正在準備互聯|Preparing connection
        正在验证连接|正在驗證連線|Verifying connection
        已发现车机，点选即可配对|已找到車機，點選即可配對|Head unit found. Tap to pair.
        可使用配对码连接|可使用配對碼連線|Use the pairing QR to connect
        正在搜索附近的车机…|正在搜尋附近的車機…|Searching for nearby head units…
        重新搜索|重新搜尋|Search again
        扫码连接|掃碼連線|Connect by QR
        在车机「连接」页找到 Android 配对码，扫码或从相册识别。|在車機「連線」頁找到 Android 配對碼，掃碼或從相簿辨識。|Scan the Android pairing QR on the car’s Connect page or choose a saved image.
        网络诊断|網路診斷|Network check
        请确认两端已打开应用。访客网络可能隔离设备，可改用车机热点后扫码。|請確認兩端已開啟應用程式。訪客網路可能隔離裝置，可改用車機熱點後掃碼。|Open both apps. Guest Wi-Fi may isolate devices. Try the car hotspot and scan again.
        记住此设备，下次自动连接|記住此裝置，下次自動連線|Remember this device and reconnect next time
        智能互联|智慧互聯|Smart connection
        自动发现附近设备|自動探索附近裝置|Discover nearby devices
        自动连接可信设备|自動連線可信裝置|Connect to trusted devices
        断线自动重试|斷線自動重試|Retry when disconnected
        已保存的连接|已儲存的連線|Saved connections
        已保存的连接  %d  %s|已儲存的連線  %d  %s|Saved connections  %d  %s
        记住后，两端会交换设备名称，方便识别和管理连接。|記住後，兩端會交換裝置名稱，方便識別和管理連線。|Remembering this connection shares device names so you can recognize each device.
        暂无已保存的连接。配对时在车机勾选「记住此设备」即可保存。|尚無已儲存的連線。配對時在車機勾選「記住此裝置」即可儲存。|No saved connections. Select Remember this device on the head unit when pairing.
        未连接|未連線|Disconnected
        上次连接|上次連線|Last connected
        删除已保存的连接？|刪除已儲存的連線？|Forget this connection?
        仅删除本机的这条配对记录，下次连接需要重新配对。|僅刪除本機的這筆配對紀錄，下次連線需要重新配對。|Remove only this pairing from this device. You will need to pair again.
        将断开当前连接，未完成的传输会中断。下次连接需要重新配对。|將中斷目前連線及進行中的傳輸。下次連線需要重新配對。|This disconnects the device and interrupts any transfers. You will need to pair again.
        断开并删除|中斷並刪除|Disconnect and forget
        已移除|已移除|Device removed
        打开手机应用点选车机，或扫描左侧配对码，核对两端验证码。|開啟手機應用程式點選車機，或掃描配對碼，核對兩端驗證碼。|Select this head unit in the phone app or scan the QR. Compare both codes.
        新设备请先核对验证码|新裝置請先核對驗證碼|Compare the codes before pairing
        返回连接页重新授权|返回連線頁重新授權|Return to Connect to pair again
        配对已结束，请重新选择车机|配對已結束，請重新選擇車機|Pairing ended. Select the head unit again.
        选片|選片|Open
        多选|多選|Select
        全选|全選|Select all
        选区间|選區間|Range
        仅看已选|僅看已選|Review
        返回列表|返回清單|All clips
        清空|清空|Clear
        已选 %d 条|已選 %d 條|Selected %d
        可选 %d 条|可選 %d 條|%d available
        点选区间的第一条录像|點選區間的第一條錄影|Tap the first clip
        再点最后一条|再點最後一條|Tap the last clip
        已选中|已選取|Selected
        未选中|未選取|Not selected
        无法核实|無法核實|Cannot verify file
        导出成品|匯出成品|Exported video
        近期写入|近期寫入|Recently modified
        重复项|重複項|Duplicate
        车机本地|車機本機|Head unit
        授权此目录|授權此目錄|Allow access
        未获得原目录的写入权限，可继续浏览|未取得原目錄的寫入權限，仍可瀏覽|No write access to the original folder. Browsing is still available.
        请选择原录像目录并允许写入，授权后仍需确认删除。|請選擇原錄影目錄並允許寫入，授權後仍需確認刪除。|Select the same recording folder and allow writes. Deletion still requires confirmation.
        正在删除原片|正在刪除原片|Deleting originals
        核对录像|核對錄影|Checking recordings
        停止|停止|Stop
        正在停止|正在停止|Stopping
        已停止|已停止|Stopped
        文件已变化或无法核实，跳过 %d 条|檔案已變更或無法核實，跳過 %d 條|Changed or unverified files skipped: %d
        只读或无删除权限 %d 条|唯讀或無刪除權限 %d 條|Read-only or not allowed: %d
        删除失败 %d 条|刪除失敗 %d 條|Failed to delete: %d
        没有可删除的录像|沒有可刪除的錄影|No recordings can be deleted
        请检查目录权限或退出多选后刷新。|請檢查目錄權限或退出多選後重新整理。|Check permissions or leave selection mode and refresh.
        预计释放 %s|預計釋放 %s|Estimated space: %s
        原片删除后无法在应用内恢复。已导出的独立成品会保留。|原片刪除後無法在應用程式內復原。已匯出的獨立成品會保留。|Deleted originals cannot be restored in this app. Separate exports are kept.
        删除 %d 条录像原片？|刪除 %d 條錄影原片？|Delete %d original recordings?
        删除 %d 条|刪除 %d 條|Delete %d
        已删除 %d 条|已刪除 %d 條|Deleted %d
        删除结果|刪除結果|Deletion results
        仍选中 %d 条，可核对后重试|仍選取 %d 條，可核對後重試|Still selected: %d. Review before retrying.
        关于|關於|About
        检查更新|檢查更新|Check for updates
        发现新版本|發現新版本|Update available
        查看更新|查看更新|Details
        正在检查更新…|正在檢查更新…|Checking for updates…
        已跳过|已略過|Skipped
        未配置 GitHub 仓库|未設定 GitHub 儲存庫|No GitHub repository configured
        无法检查更新，请联网后重试|無法檢查更新，請連網後重試|Could not check for updates. Check your connection and try again.
        暂无正式版|暫無正式版|No stable release available
        已是最新版本|已是最新版本|Up to date
        当前版本|目前版本|Installed version
        更新内容|更新內容|What’s new
        此版本未提供更新说明|此版本未提供更新說明|No release notes provided
        请前往发布页选择适用的安装包。|請前往發布頁選擇適用的安裝套件。|Visit the release page to choose a compatible APK.
        跳过此版本|略過此版本|Skip this version
        打开发布页|開啟發布頁|View release
        上次成功检查|上次成功檢查|Last successful check
        缓存|快取|Cached
        发布日期|發佈日期|Released
        新版本需要更高的 Android 版本|新版本需要更高的 Android 版本|This release requires a newer Android version
        启动时检查更新|啟動時檢查更新|Check on startup
        下载并安装|下載並安裝|Download & install
        正在下载更新|正在下載更新|Downloading
        取消下载|取消下載|Cancel download
        收起|收起|Minimize
        正在校验安装包|正在驗證安裝包|Verifying APK
        正在准备安装|正在準備安裝|Preparing installation
        正在保存|正在儲存|Saving
        另存安装包|另存安裝包|Save APK as…
        继续安装|繼續安裝|Install now
        已下载，继续安装|已下載，繼續安裝|Ready to install
        任务结束后可安装|工作結束後可安裝|Install when idle
        请先结束任务、编辑或共享|請先結束工作、編輯或分享|Finish active tasks, editing or sharing first.
        下载失败|下載失敗|Download failed
        下载失败，请检查网络|下載失敗，請檢查網路|Check your connection and retry.
        GitHub 请求受限，请稍后重试|GitHub 請求受限，請稍後重試|GitHub rate limit reached. Try later.
        下载地址无效|下載位址無效|Invalid download address
        文件大小不符|檔案大小不符|Incorrect file size
        文件校验失败|檔案驗證失敗|Checksum mismatch
        无法校验安装包|無法驗證安裝包|Cannot verify APK
        安装包不匹配|安裝包不符|Unexpected package
        版本不匹配|版本不符|Unexpected version
        签名不匹配|簽章不符|Signature mismatch
        无法写入更新缓存|無法寫入更新快取|Cannot write update cache
        存储空间不足|儲存空間不足|Not enough space
        无法打开安装权限设置|無法開啟安裝權限設定|Install settings unavailable
        请允许安装应用后重试|請允許安裝應用程式後重試|Allow installs from this app and retry.
        无法启动系统安装器|無法啟動系統安裝程式|Cannot open installer
        已取消安装|已取消安裝|Installation canceled
        系统限制安装|系統限制安裝|Installation blocked
        安装失败|安裝失敗|Installation failed
        感谢清单|感謝清單|Credits
        项目|專案|Project
        作者或团队|作者或團隊|Author or team
        网址|網址|Website
        访问|造訪|Visit
        ZXing 团队|ZXing 團隊|ZXing team
        FFmpeg 开发团队|FFmpeg 開發團隊|FFmpeg developers
        FFmpeg 构建|FFmpeg 組建|FFmpeg builds
        AOSP 社区|AOSP 社群|AOSP community
        FFmpeg 仅用于开发和测试。|FFmpeg 僅用於開發與測試。|FFmpeg is used only for development and testing.
        MIT 许可证|MIT 授權條款|MIT License
        第三方许可|第三方授權|Third-party licenses
        已复制链接|已複製連結|Link copied
        复制链接|複製連結|Copy link
        无法打开浏览器|無法開啟瀏覽器|No browser available
        下载当前视频|下載目前影片|Download this video
        若浏览器无法播放，请下载查看。iPhone 可在「文件」中打开。|若瀏覽器無法播放，請下載查看。iPhone 可在「檔案」中打開。|If playback fails, download the video. On iPhone, open it in Files.
        切换视频|切換影片|Choose another video
        行车录像多视角剪裁，支持手机遥控与扫码保存。|行車錄影多視角剪裁，支援手機遙控與掃碼儲存。|Trim multiple dashcam views, control from your phone and save via QR.
        下载 Android 应用|下載 Android 應用程式|Download Android app
        项目仓库|專案儲存庫|Project repository
        作者的公开仓库|作者的公開儲存庫|Author’s public repositories
        长按复制链接，联网后打开。|長按複製連結，連網後開啟。|Hold to copy the link and open it when online.
        预计占用|預計佔用|Estimated
        可用|可用|Free
        预计剩余|預計剩餘|Time left
        日历|日曆|Calendar
        全部日期|全部日期|All dates
        日期未知|日期未知|Undated
        今天|今天|Today
        重置筛选|重設篩選|Reset
        下方数字为段数|下方數字為段數|Clip count below date
        拖动按时间定位|拖動按時間定位|Drag to seek by time
        上一录像日|上一錄影日|Earlier day
        下一录像日|下一錄影日|Later day
        连接中断，请确认两端版本|連線中斷，請確認兩端版本|Connection lost. Check both app versions.
        重试|重試|Retry
        分享|分享|Share
        生成下载码|產生下載碼|Share QR
        创建共享|建立共享|Starting session
        已选成品|已選成品|Selected exports
        手机遥控|手機遙控|Phone remote
        请用手机应用扫描配对码，核对两端验证码。|請用手機應用程式掃描配對碼，核對兩端驗證碼。|Scan the pairing QR in the phone app, then compare codes.
        等待接入|等待連線|Waiting for a connection
        连不上？切换地址|連不上？切換位址|Can’t connect? Switch address
        传输中，切换会中断|傳輸中，切換會中斷|Switching will interrupt the transfer
        已接入|已連線|Connected
        仍未接入，可尝试切换地址|仍未連線，可嘗試切換位址|No connection yet. Try another address.
        未确认保存|尚未確認儲存|Save unconfirmed
        网页已发送|網頁已傳送|Sent via web
        管理成品|管理成品|Manage exports
        全部成品|全部成品|All exports
        7 天前|7 天前|Older than 7 days
        30 天前|30 天前|Older than 30 days
        90 天前|90 天前|Older than 90 days
        大文件 ≥ 100 MiB|大檔案 ≥ 100 MiB|Large ≥ 100 MiB
        已保留|已保留|Kept
        保留|保留|Keep
        取消保留|取消保留|Unpin
        可清理|可清理|Eligible
        全选可清理项|全選可清理項|Select eligible
        取消全选|取消全選|Deselect all
        删除|刪除|Delete
        删除所选成品？|刪除所選成品？|Delete selected exports?
        原始录像保持不变。|原始錄影保持不變。|Originals stay intact.
        清理成品|清理成品|Removing exports
        已清理|已清理|Removed
        未删除项已保留，请检查文件归属、内容或共享状态。|未刪除項已保留，請檢查檔案歸屬、內容或共享狀態。|Some files were kept. Check ownership, contents or sharing.
        使用中|使用中|In use
        录像|錄影|Clips
        任务|任務|Tasks
        连接|連接|Connect
        设置|設定|Settings
        录制时间|錄制時間|Recorded
        修改时间|修改時間|Modified
        自动|自動|Auto
        车机|車機|Car
        手机|手機|Phone
        设备类型|設備類型|Device role
        应用语言|應用程式語言|Language
        车机文字大小|車機文字大小|Car text size
        外观|外觀|Theme
        大|大|Large
        加大|加大|Larger
        特大|特大|Largest
        明亮|明亮|Light
        黑夜|黑夜|Dark
        录制|錄制|Recording
        全部录像|全部錄影|All clips
        普通录像|普通錄影|Normal
        记录仪录像|記錄儀錄影|Dashcam clips
        车机录像|車機錄影|Car clips
        最新优先，请选择已录完的文件|最新優先，請選擇已錄完的檔案|Newest first · Choose finished recordings
        先连接车机，再选取录像|先連接車機，再選取錄影|Connect to your car to view clips
        前往连接|前往連接|Connect
        文件详情|檔案詳情|File details
        录像来源|錄影來源|Recording sources
        选择 Recorder 文件夹|選擇 Recorder 資料夾|Choose Recorder
        管理录像目录|管理錄影目錄|Edit folders
        选择文件夹|選擇資料夾|Choose folder
        系统文件夹选择器|系統資料夾選擇器|System folder picker
        已连接|已連接|Connected
        待保存|待保存|Unsaved
        待授权|待授權|Access needed
        允许所有文件访问|允許所有檔案訪問|Allow file access
        此权限允许读写共享存储。应用仅扫描录像目录，也可返回选择文件夹。|此權限允許讀寫共享存儲。應用僅掃描錄影目錄，也可返回選擇資料夾。|This permission allows reading and writing shared storage. The app scans only recording folders. You can also select a folder instead.
        恢复自动|恢復自動|Use default
        旧目录待归类|舊目錄待歸類|Classify previous folder
        设为普通录像|設為普通錄影|Use for normal clips
        上一级|上一級|Up
        使用此目录|使用此目錄|Use folder
        未找到录像子目录|未找到錄影子目錄|No Event or Normal subfolder
        未找到目录|未找到目錄|Folder missing
        不可读，请重新授权|不可讀，請重新授權|Unavailable. Grant access again.
        自动模式需要所有文件访问|自動模式需要所有檔案訪問|Grant file access to use automatic detection
        目录重叠|目錄重疊|Folders overlap
        重新检测|重新檢測|Check again
        部分结果|部分結果|Incomplete scan
        保存并刷新|保存并重新整理|Save and refresh
        刷新|重新整理|Refresh
        单独选片|單獨選片|Open clip
        诊断与日志|診斷與日志|Diagnostics
        环境检测、试切和导出诊断包|環境檢測、試切和匯出診斷包|Run checks, test trimming and export logs
        打开诊断|打開診斷|Diagnostics
        仅在驻车时使用|僅在駐車時使用|Use only while parked
        当前为车机端|當前為車機端|Using car mode
        当前为手机端|當前為手機端|Using phone mode
        更改来源前将停止共享。|更改來源前將停止共享。|Sharing will stop before changing sources.
        将断开现有连接并记住选择。|將斷開現有連接并記住選擇。|Disconnect and remember this choice?
        请先结束当前操作|請先結束當前操作|Finish the current task first
        请先在连接页停止共享|請先在連接頁停止共享|Stop sharing on the Connect screen first
        确定|確定|OK
        确认|確認|Confirm
        完成|完成|Done
        取消|取消|Cancel
        下一步|下一步|Next
        返回|返回|Back
        退出|退出|Exit
        退出应用？|退出應用？|Exit app?
        退出将断开连接。剪裁期间请留在前台。|退出將斷開連接。剪裁期間請留在前臺。|Leaving disconnects the session. Keep the app open during export.
        没有符合条件的录像|沒有符合條件的錄影|No matching recordings
        显示全部|顯示全部|Show all
        至少保留一种录像|至少保留一種錄影|Select at least one clip type
        从记录仪存储卡开始|從記錄儀存儲卡開始|Connect the recorder card
        选择 SD 卡中的 Recorder 文件夹，或允许扫描 Event 和 Normal。剪裁保留原片。|選擇 SD 卡中的 Recorder 資料夾，或允許掃描 Event 和 Normal。剪裁保留原片。|Choose Recorder on the card or allow access to scan Event and Normal. Trimming keeps originals.
        当前没有获得授权的录像|當前沒有獲得授權的錄影|No recordings available
        请在车机上重新选择目录并发起配对。|請在車機上重新選擇目錄并發起配對。|Check the folders on the car and pair again.
        来源|來源|Source
        格式|格式|Format
        时长|時長|Duration
        分辨率|解析度|Resolution
        音轨|音軌|Audio
        目录|目錄|Folder
        文件大小|檔案大小|Size
        未知|未知|Unknown
        有|有|Yes
        导出声音|匯出聲音|Include audio
        有声 MP4|有聲 MP4|MP4 with audio
        逐路导出有声 MP4|逐路匯出有聲 MP4|One MP4 with audio per view
        段有声视频|段有聲影片|clips with audio
        音轨不可用|音軌無法使用|Audio unavailable
        所选区间没有可用声音|所選區間沒有可用聲音|No audio in the selected range
        无音轨|無音軌|No audio
        音量|音量|Volume
        预览音量|預覽音量|Volume
        远程静音预览|遠端靜音預覽|Silent preview
        静帧预览|靜幀預覽|Still preview
        播放|播放|Play
        暂停|暫停|Pause
        全屏|全螢幕|Full
        剪裁录像|剪裁錄影|Trim clip
        远程剪裁|遠端剪裁|Remote trim
        剪裁区间|剪裁區間|Trim range
        导出视角|匯出視角|Export views
        选择画面|選擇畫面|Select views
        主画面|主畫面|Main
        左上|左上|Top left
        左下|左下|Bottom left
        右上|右上|Top right
        右下|右下|Bottom right
        上一视角|上一視角|Previous view
        下一视角|下一視角|Next view
        切换预览视角|切換預覽視角|Switch preview
        设为起点|設為起點|Set start
        设为终点|設為終點|Set end
        起点须早于终点|起點須早于終點|Start must precede end
        整段|整段|Full clip
        开始剪裁|開始剪裁|Export
        提交到车机|提交到車機|Send to car
        确认剪裁|確認剪裁|Confirm export
        逐路导出无声 MP4|逐路匯出無聲 MP4|One silent MP4 per selected view
        操作说明|操作說明|Help
        点画面播放或暂停。左上角调倍速，点倍率恢复 1×。右上角或滑动切换原视频和已选视角。取消全部视角即可导出完整画面。五向副视角可实时预览拉伸与状态栏。倍速和音量只影响预览。|點畫面播放或暫停。左上角調倍速，點倍率恢復 1×。右上角或滑動切換原影片和已選視角。取消全部視角即可匯出完整畫面。五向副視角可即時預覽拉伸與狀態列。倍速和音量只影響預覽。|Tap the video to play or pause. Adjust speed at the top left or tap the rate to reset. Swipe or use the top right to preview the original and selected views. Clear all views for the full frame. Stretch and status are shown live on secondary views. Speed and volume only affect preview.
        手机本地|手機本機|On phone
        车机遥控|車機遙控|Remote
        本地任务|本機任務|Local jobs
        本地录像|本機錄影|Local recordings
        选择录像文件夹，或直接从相册打开一段视频。|選擇錄影資料夾，或直接從相簿開啟一段影片。|Choose a recordings folder or open a video from your gallery.
        更换目录|更換目錄|Change folder
        录像目录|錄影目錄|Video folder
        从相册选择|從相簿選擇|Open gallery
        移除手机目录授权|移除手機目錄授權|Forget local folder
        没有找到 MP4，请检查目录或重新授权。|沒有找到 MP4，請檢查目錄或重新授權。|No MP4 found. Check the folder or grant access again.
        请先更新车机应用|請先更新車機應用|Update the vehicle app first
        原尺寸优先，设备无法编码时等比缩至 1760×540。|原尺寸優先，裝置無法編碼時等比縮至 1760×540。|Original resolution when possible. Otherwise the device scales to 1760×540.
        原视频|原影片|Original
        不选视角时导出原视频|不選視角時匯出原影片|Clear all views to keep the full frame
        无声 MP4|無聲 MP4|Silent MP4
        导出为 16:9|匯出為 16:9|Stretch to 16:9
        携带主画面的时间和车辆状态栏|攜帶主畫面的時間和車輛狀態列|Include time and vehicle status from the main view
        状态栏|狀態列|Status bar
        副视角|副視角|Secondary
        减慢播放|減慢播放|Slower
        加快播放|加快播放|Faster
        恢复正常速度|恢復正常速度|Reset speed
        设备不支持该倍速|裝置不支援此倍速|Speed unavailable on this device
        车机任务|車機任務|Car tasks
        远程任务|遠端任務|Remote tasks
        暂无任务|暫無任務|No tasks yet
        尚无远程任务|尚無遠端任務|No remote tasks yet
        取消剪裁|取消剪裁|Cancel export
        车机成品|車機成品|Exports
        已保存到本机|已儲存至本機|Saved locally
        临时|暫存|Local
        已接收|已接收|Received
        请前往相册查看成品|請前往相簿查看成品|Open the gallery to view this export
        文件保存在应用专属目录|檔案儲存在應用程式專屬目錄|Saved in the app’s private folder
        请选择成品|請選擇成品|Select an export
        共享已结束|共享已結束|Sharing ended
        准备内置短片|準備內建短片|Preparing sample video
        保存二维码失败|儲存 QR 碼失敗|Could not save QR
        下载成品|下載成品|Downloading export
        识别配对码|辨識配對碼|Reading QR code
        请使用车机生成的 Android 配对码|請使用車機產生的 Android 配對碼|Use the car’s Android pairing code
        连接中断，正在重试。若共享已结束，请重新配对|連線中斷，正在重試。若共享已結束，請重新配對|Reconnecting. Pair again if the session ended.
        配对失败，请检查网络和配对码|配對失敗，請檢查網路和配對碼|Check the network and pairing code
        配对已被拒绝|配對已被拒絕|Pairing declined
        正在处理，请稍候|正在處理，請稍候|Please wait
        本机成品|本機成品|Local exports
        手机已保存|手機已保存|Saved to phone
        选择成品并生成下载码|選擇成品并生成下載碼|Share selected exports by QR
        选择允许下载的成品|選擇允許下載的成品|Choose exports to share
        手机互联|手機互聯|Connect a phone
        连接车机|連接車機|Connect to car
        Android 手机遥控|Android 手機遙控|Android remote
        允许手机浏览已授权的录像并提交剪裁，原文件保留在车机上。|允許手機瀏覽已授權的錄影并提交剪裁，原檔案保留在車機上。|A paired phone can browse approved clips and submit exports. Originals stay on the car.
        生成配对码|生成配對碼|Create pairing code
        网页下载|網頁下載|Browser download
        无需安装应用。车机剪裁完成后，选择允许手机扫码下载的成品。|無需安裝應用。車機剪裁完成后，選擇允許手機掃碼下載的成品。|No app required. Select exports for QR download after trimming.
        选择成品|選擇成品|Choose exports
        用内置短片测试下载|用內置短片測試下載|Test with sample clip
        扫一扫|掃一掃|Scan QR
        从相册识别|從相冊識別|Choose from gallery
        选择热点或 Wi-Fi 地址|選擇熱點或 Wi-Fi 地址|Select Wi-Fi address
        开启|開啟|Start
        先连接手机和车机，任选一种方式|先連接手機和車機，任選一種方式|Connect your phone and head unit in one of these ways
        使用手车互联连接手机|使用手車互聯連接手機|Use the car’s phone integration
        车机开热点，手机连此热点|車機開熱點，手機連此熱點|Join the head unit’s hotspot on your phone
        手机和车机连同一 Wi-Fi|手機和車機連同一 Wi-Fi|Join the same Wi-Fi network on both devices
        连好后，用手机相机扫码，在浏览器中播放或下载。|連好後，用手機相機掃碼，在瀏覽器中播放或下載。|Once connected, scan with the phone camera to play or download in a browser.
        连接后，扫描车机配对码|連接後，掃描車機配對碼|Then scan the pairing code
        在车机「连接」页点「生成配对码」，再用下方按钮扫码或从相册识别。|在車機「連接」頁點「產生配對碼」，再用下方按鈕掃碼或從相簿辨識。|On the head unit, open Connect and tap Create pairing code. Scan it below or select a saved image.
        请先按上方提示连接手机和车机|請先按上方提示連接手機和車機|Connect your phone and head unit as shown above
        手机下载前，任选一种连接方式：手车互联、手机连车机热点，或两端连同一 Wi-Fi。|手機下載前，任選一種連接方式：手車互聯、手機連車機熱點，或兩端連同一 Wi-Fi。|To download, use phone integration, join the car hotspot or connect both devices to the same Wi-Fi.
        下载时请保持手机与车机连接。|下載時請保持手機與車機連接。|Stay connected to the head unit until the download finishes.
        扫码下载|掃碼下載|QR download
        Android 已配对|Android 已配對|Android paired
        Android 配对码|Android 配對碼|Android pairing
        已授权该手机，任务页可查看剪裁进度。|已授權該手機，任務頁可查看剪裁進度。|Phone authorized. Follow progress on the Tasks screen.
        保存二维码|保存QR 碼|Save QR
        停止共享|停止共享|Stop sharing
        等待车机确认|等待車機確認|Waiting for approval
        请在车机确认相同验证码|請在車機確認相同驗證碼|Check that the car shows the same code
        已连接车机|已連接車機|Connected
        通过加密连接遥控车机|通過加密連接遙控車機|Encrypted remote session
        查看录像|查看錄影|Browse clips
        断开连接|斷開連接|Disconnect
        允许此手机遥控？|允許此手機遙控？|Allow remote control?
        允许|允許|Allow
        拒绝|拒絕|Reject
        可移动|可移動|Removable
        共享|共享|Shared
        指定|指定|Custom
        扫描录像|掃描錄影|Scanning clips
        读取车机录像|讀取車機錄影|Loading car clips
        读取预览|讀取預覽|Loading preview
        提交剪裁|提交剪裁|Submitting export
        正在检查原片|正在檢查原片|Checking source
        车机正在剪裁|車機正在剪裁|Export in progress
        任务已取消|任務已取消|Cancelled
        请等待当前操作完成|請等待當前操作完成|Please wait
        请检查网络、授权或文件，详情见诊断|請檢查網路、授權或檔案，詳情見診斷|Check network, permissions and file access
        无法读取预览|無法讀取預覽|Preview unavailable
        播放器不可用，仍可拖动定位|播放器不可用，仍可拖動定位|Player unavailable. Drag to preview still frames.
        播放器未就绪，请拖动定位|播放器未就緒，請拖動定位|Player not ready. Drag to seek.
        连接中断，请拖动定位或重试|連接中斷，請拖動定位或重試|Disconnected. Drag to seek or retry.
        部分目录未读取，请检查诊断记录|部分目錄未讀取，請檢查診斷記錄|Some folders are unreadable. See diagnostics.
        可在录像页切换到手机本地|可在錄影頁切換到手機本機|Choose On phone in Recordings for local editing
        默认不开放网络访问|預設不開放網路訪問|Network access starts off
        已保存到相册，请在配对后删除二维码|已保存到相冊，請在配對后刪除QR 碼|Saved to gallery. Delete the QR after pairing.
        大小未知|大小未知|Unknown size
        请使用文件夹授权|請使用資料夾授權|Choose a folder instead
        下载到手机|下載到手機|Save to phone
        选择目录|選擇目錄|Select folder
        文件校验通过，已保存|檔案校驗通過，已保存|File verified and saved
        请核对手机上的验证码|請核對手機上的驗證碼|Check this code on your phone
        授权浏览本次录像列表、剪裁和下载成品。|授權瀏覽本次錄影列表、剪裁和下載成品。|Allow browsing, trimming and downloading exports.
        保存失败|保存失敗|Could not save
        查看视频|查看影片|Play video
        相册|相冊|Gallery
        最近 50 条|最近 50 條|Latest 50
        剪裁|剪裁|Trimming
        已保存|已保存|Saved
        段无声视频|段無聲影片|silent clips
        任务中断|任務中斷|Interrupted
        剪裁失败|剪裁失敗|Export failed
        不支持此画面布局|不支持此畫面布局|Unsupported video layout
        音频无法解码|音頻無法解碼|Audio unavailable
        仅预览，原片不变|僅預覽，原片不變|Preview only. Originals are unchanged.
        """;
        for(String line:data.split("\n")){
            String[] parts=line.split("\\|");
            words.put(parts[0],parts);
        }
    }
    static String get(int language,String msg){
        if(language==0||msg==null)return msg;
        String[] parts=words.get(msg);
        if(parts!=null)return parts[language];
        if(msg.matches("(共享|可移动)\\d+")){
            String prefix=msg.startsWith("共享")?"共享":"可移动";
            return get(language,prefix)+" "+msg.substring(prefix.length());
        }
        if(msg.startsWith("剪裁 ")||msg.startsWith("已保存 ")||msg.startsWith("下载到手机")||
           msg.startsWith("相册  /")||msg.contains("   ·   查看视频")||msg.startsWith("仅在驻车时使用  ·")){
            for(String label:new String[]{"剪裁","已保存","段无声视频","段有声视频","下载到手机","相册","最近 50 条","查看视频",
                "主画面","左上","左下","右上","右下","仅在驻车时使用","默认不开放网络访问","可在录像页切换到手机本地","原视频"})
                msg=msg.replace(label,get(language,label));
        }
        return msg;
    }
}
