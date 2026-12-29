#Requires -Version 7.2
# Run on idle project AVDs in Simplified Chinese with no previous pairing. No adb network tunnel.
[CmdletBinding()]
param([switch]$Record)
. "$PSScriptRoot/emulator-common.ps1"
$vehicle = Get-ProjectSerial 'BYD-Vehicle'
$mobile = Get-ProjectSerial 'BYD-Mobile'
$pkg = 'com.kawav.byddashcamsplitter.probe'
$activity = "$pkg/com.kawav.probe.HomeActivity"
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$folder = Join-Path $project "dist/link-test-$stamp"
$remote = "/data/local/tmp/diche-link-$stamp"
$clock = [Diagnostics.Stopwatch]::StartNew()
$captures = @{}
function Write-Stage([string]$Label) {
    $line = '{0,5:N1}s  {1}' -f $clock.Elapsed.TotalSeconds,$Label
    Write-Host $line
    if($Record){Add-Content -LiteralPath "$folder/timeline.txt" -Value $line}
}
function Find-LinkControl([string]$Serial,[string]$Pattern,[int]$Timeout=18) {
    $deadline = $clock.Elapsed.TotalSeconds + $Timeout
    do {
        $xml = (& $adb -s $Serial exec-out "uiautomator dump $remote.xml >/dev/null && cat $remote.xml") -join ''
        if($xml.StartsWith('<?xml')){
            $tree = [xml]$xml
            foreach($control in $tree.SelectNodes('//node')){
                if($control.package -eq $pkg -and $control.text -match $Pattern){return $control}
            }
        }
        Start-Sleep -Milliseconds 350
    } while ($clock.Elapsed.TotalSeconds -lt $deadline)
    throw "Missing UI on $Serial ($Pattern)"
}
function Invoke-Label([string]$Serial,[string]$Pattern) {
    $control = Find-LinkControl $Serial $Pattern
    if($control.bounds -notmatch '^\[(\d+),(\d+)\]\[(\d+),(\d+)\]$'){throw 'Invalid bounds'}
    $x=[int](([int]$Matches[1]+[int]$Matches[3])/2)
    $y=[int](([int]$Matches[2]+[int]$Matches[4])/2)
    Invoke-Device $Serial shell input tap $x $y
}
function Start-Capture([string]$Serial,[string]$Size) {
    if(Invoke-Device $Serial shell 'pidof screenrecord || true'){throw 'Screen recorder already in use'}
    $proc=Start-Process -WindowStyle Hidden -FilePath $adb -ArgumentList @('-s',$Serial,'shell','screenrecord','--bit-rate','4000000','--size',$Size,'--time-limit','150',"$remote.mp4") -PassThru
    Start-Sleep -Milliseconds 450
    $rec = Invoke-Device $Serial shell pidof screenrecord
    if ($rec -notmatch '^\d+$'){throw 'Recorder did not start'}
    $captures[$Serial]=@{Recorder=$rec;Process=$proc}
}
Get-WifiAddress $mobile | Out-Null
Get-WifiAddress $vehicle | Out-Null
if($Record){New-Item -ItemType Directory -Path $folder | Out-Null;Write-Host $folder}
$disabled=$false
try {
    foreach($id in $vehicle,$mobile){Invoke-Device $id shell am start -n $activity | Out-Null}
    Find-LinkControl $vehicle '^录像$' | Out-Null
    Find-LinkControl $mobile '^手机本地$' | Out-Null
    $clock.Restart()
    if($Record){Start-Capture $vehicle '1440x810';Start-Capture $mobile '720x1600'}
    Write-Stage 'Open Connect'
    Invoke-Label $vehicle '^连接$'
    Invoke-Label $mobile '^连接$'
    Find-LinkControl $mobile '^已发现车机' | Out-Null
    Write-Stage 'TLS verified without QR'
    Invoke-Label $mobile '^连接车机\s+迪车录像'
    $code=(Find-LinkControl $mobile '^\d{6}$').text
    $other=(Find-LinkControl $vehicle '^\d{6}$').text
    if($code -cne $other){throw 'Verification codes differ'}
    Write-Stage 'Codes match'
    Invoke-Label $vehicle '^允许$'
    Find-LinkControl $mobile '^车机录像' | Out-Null
    Write-Stage 'Remote library ready'
    Invoke-Label $mobile '^连接$'
    Write-Stage 'Disable phone Wi-Fi'
    $disabled=$true
    Invoke-Device $mobile shell svc wifi disable
    Find-LinkControl $mobile '^未连接 Wi-Fi' | Out-Null
    Find-LinkControl $vehicle '^未收到手机响应' | Out-Null
    Write-Stage 'Both devices show recovery advice'
    Invoke-Device $mobile shell svc wifi enable
    $disabled=$false
    Find-LinkControl $mobile '^已连接车机' 30 | Out-Null
    Write-Stage 'Same session recovered'
    Invoke-Device $vehicle shell am force-stop $pkg
    Write-Stage 'Restart vehicle app'
    Invoke-Device $vehicle shell am start -n $activity | Out-Null
    Find-LinkControl $mobile '连接中断，正在重试' | Out-Null
    Invoke-Label $vehicle '^连接$'
    Find-LinkControl $mobile '^车机录像' 30 | Out-Null
    Find-LinkControl $vehicle '^已连接\s+·' | Out-Null
    Write-Stage 'PASS automatic discovery, pairing, outage, reconnect and trusted restart'
} finally {
    if($disabled){Invoke-Device $mobile shell svc wifi enable}
    foreach($id in $vehicle,$mobile){
        $capture=$captures[$id]
        if($capture -and (Invoke-Device $id shell 'pidof screenrecord || true') -eq $capture.Recorder){
            Invoke-Device $id shell kill -2 $capture.Recorder
        }
        Invoke-Device $id shell rm -f "$remote.xml"
    }
    foreach($id in $captures.Keys){
        if($captures[$id].Process.WaitForExit(8000)){
            $label=if($id -eq $vehicle){'vehicle'}else{'phone'}
            Invoke-Device $id pull "$remote.mp4" "$folder/$label.mp4"
            Invoke-Device $id shell rm -f "$remote.mp4"
        }
    }
}
