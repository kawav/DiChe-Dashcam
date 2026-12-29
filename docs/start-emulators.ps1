#Requires -Version 7.2
[CmdletBinding()]
param([switch]$Headless, [int]$TimeoutSec=300, [ValidateSet('auto','software','host')][string]$Gpu='auto')
. "$PSScriptRoot/emulator-common.ps1"
$logDir = "$project/.cache/emulators"
New-Item -ItemType Directory -Path $logDir -Force | Out-Null
& $adb start-server
$available = & $emulator -list-avds
$started = @{}
foreach ($d in $devices) {
    $name = $d.Name
    if ($name -notin $available) {throw "Run setup-emulators.ps1 for $name"}
    if (Find-AvdSerial $name) {continue}
    $params = @('-avd',$name,'-gpu',$Gpu,'-no-audio','-no-snapshot','-no-boot-anim')
    $options = @{}
    if ($Headless) { $params += '-no-window'; $options.WindowStyle = 'Hidden' }
    $log = "$logDir/$name-$(Get-Date -Format yyyyMMddHHmmss)"
    $started[$name] = Start-Process -FilePath $emulator -ArgumentList $params -PassThru @options -RedirectStandardOutput "$log.log" -RedirectStandardError "$log.err.log"
    Write-Host "Starting $name ($log.log)"
    Start-Sleep -Seconds 3
}
foreach ($d in $devices) {
    $name = $d.Name
    $end = [datetime]::Now.AddSeconds($TimeoutSec)
    do {
        if ([datetime]::Now -gt $end -or ($started[$name] -and $started[$name].HasExited)) {
            throw "$name failed to start. See $logDir"
        }
        Start-Sleep -Seconds 2
        $id = Find-AvdSerial $name
    } until ($id -and (& $adb -s $id shell getprop sys.boot_completed) -eq '1')
    $api = Invoke-Device $id shell getprop ro.build.version.sdk
    if ($api -ne $d.Api) {throw "Unexpected API $api on $name"}
    Invoke-Device $id shell input keyevent KEYCODE_WAKEUP
    Invoke-Device $id shell wm dismiss-keyguard
    Invoke-Device $id shell svc wifi enable
    $ip = $null
    for ($i=0; $i -lt 30 -and !$ip; $i++) {
        try { $ip=Get-WifiAddress $id } catch { Start-Sleep 1 }
    }
    if (!$ip) {throw "No Wi-Fi on $name"}
    Write-Host "$name $id API $api / $ip"
    Invoke-Device $id shell wm size
    Invoke-Device $id shell wm density
    Invoke-Device $id shell dumpsys window displays | Select-String 'init=|mAppBounds=' | Select-Object -First 2
}
