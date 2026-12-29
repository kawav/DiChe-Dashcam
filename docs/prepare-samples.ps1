#Requires -Version 7.2
[CmdletBinding()]
param([string]$Five,[string]$Evt)
. "$PSScriptRoot/emulator-common.ps1"
$id = Get-ProjectSerial 'BYD-Vehicle'
if (!$Five -or !$Evt) {
    & "$PSScriptRoot/dependencies.ps1" -Offline
    $ffmpeg = "$project/.cache/ffmpeg-9.0.2-essentials_build/bin/ffmpeg.exe"
    $clip = "$project/app/build/generated/probeAssets/test.mp4"
    if (!(Test-Path -LiteralPath $clip)) {throw 'Build the debug APK first.'}
    if (!$Five) {
        $Five = "$project/.cache/fixture-five.mp4"
        & $ffmpeg -v error -nostdin -y -stream_loop 2 -i $clip -c copy $Five
        if ($LASTEXITCODE) { throw 'Five-view fixture failed' }
    }
    if (!$Evt) {
        $Evt = "$project/.cache/fixture-evt.mp4"
        & $ffmpeg -v error -nostdin -y -stream_loop 2 -i $clip -vf 'crop=1600:1080:1920:0,scale=1920:1080,fps=30' -c:v libx264 -g 30 -preset veryfast $Evt
        if ($LASTEXITCODE) { throw 'EVT fixture failed' }
    }
}
foreach ($sample in @(@($Five,'Normal/20260101','V5IN1H'),@($Evt,'Event','EVT'))) {
    $local = (Resolve-Path -LiteralPath $sample[0]).Path
    $dest = "/sdcard/Recorder/$($sample[1])"
    $hash = (Get-FileHash -LiteralPath $local -Algorithm SHA256).Hash
    $file = "$dest/BYD_TEST_$($sample[2])_$($hash.Substring(0,12)).mp4"
    Invoke-Device $id shell mkdir -p $dest
    if ((Invoke-Device $id shell "if [ -e $file ]; then echo exists; fi") -ne 'exists') {
        Invoke-Device $id push $local $file
    }
    if ((Invoke-Device $id shell sha256sum $file) -notlike "$hash *") {throw "Unexpected sample at $file"}
    Write-Host "Verified $file"
}
