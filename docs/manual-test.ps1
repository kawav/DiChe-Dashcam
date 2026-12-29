#Requires -Version 7.2
[CmdletBinding()]
param([switch]$Once)
. "$PSScriptRoot/emulator-common.ps1"
$package = 'com.kawav.byddashcamsplitter.probe'
Write-Host '启动两个可见的 Android 模拟器。首次启动可能需要几分钟。' -ForegroundColor Cyan
& "$PSScriptRoot/start-emulators.ps1" | Out-Null
$serials = [ordered]@{
    '车机' = Get-ProjectSerial 'BYD-Vehicle'
    '手机' = Get-ProjectSerial 'BYD-Mobile'
}
foreach ($role in $serials.Keys) {
    $deviceId = $serials[$role]
    if (!(& $adb -s $deviceId shell pm path $package)) {
        throw '请先运行 docs/deploy.ps1 和 docs/prepare-samples.ps1 安装应用并准备样本。'
    }
    $launch = Invoke-Device $deviceId shell am start -W -n "$package/com.kawav.probe.HomeActivity"
    if (!($launch -match 'Status: ok')) {throw "$role 启动失败 $launch"}
    Write-Host "$role  $deviceId  wlan0  $(Get-WifiAddress $deviceId)" -ForegroundColor Green
}
Write-Host '横屏选车机端，竖屏选手机端。车机「连接」→「生成配对码」→ 选 wlan0 →「保存二维码」。'
Write-Host '回本窗口按 C 复制最新码图，手机「从相册识别」，两端核对后在车机允许。'
Write-Host 'C 复制二维码   L 收集两端日志   Q 退出观察（模拟器继续运行）' -ForegroundColor Cyan

# Read only the app event journals. Show the last event initially, then new lines.
$last = @{}
function Show-DeviceEvents([string]$Role) {
    $deviceId = $serials[$Role]
    $lines = @(& $adb -s $deviceId shell run-as $package tail -n 80 files/operations.jsonl 2>$null)
    if ($LASTEXITCODE -ne 0 -or !$lines.Count) {return}
    $begin = $lines.Count - 1
    if ($last.ContainsKey($Role)) { $begin = [array]::LastIndexOf($lines,$last[$Role]) + 1 }
    $color = if ($Role -eq '车机') {'Green'} else {'Cyan'}
    for ($i=$begin;$i -lt $lines.Count;$i++) {
        try { $event = $lines[$i].TrimStart([char]0) | ConvertFrom-Json -ErrorAction Stop } catch {continue}
        Write-Host "[$Role] $($event.time)  $($event.action)" -ForegroundColor $color
        $last[$Role] = $lines[$i]
    }
}
do {
    foreach ($role in $serials.Keys) { Show-DeviceEvents $role }
    if ($Once -or [Console]::IsInputRedirected) { break }
    for ($i=0;$i -lt 8 -and ![Console]::KeyAvailable;$i++) { Start-Sleep -Milliseconds 100 }
    if (![Console]::KeyAvailable) {continue}
    try {
        switch ([Console]::ReadKey($true).Key) {
            'C' {
                & "$PSScriptRoot/copy-test-qr.ps1" | Out-Null
                Write-Host '已更新手机 Pictures/BYD_link_test.png。等几秒再从相册识别。'
            }
            'L' { & "$PSScriptRoot/collect-logs.ps1" }
            'Q' { return }
        }
    } catch { Write-Warning $_.Exception.Message }
} while ($true)
