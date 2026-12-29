#Requires -Version 7.2
[CmdletBinding()]
param([Parameter(Mandatory)][string]$Path, [int]$Width, [int]$Height, [long]$DurationMs)
$ErrorActionPreference='Stop'
& "$PSScriptRoot/dependencies.ps1" -Offline
$tool = "$PSScriptRoot/../.cache/ffmpeg-9.0.2-essentials_build/bin/ffprobe.exe"
$data = & $tool -v error -show_entries 'stream=codec_name,width,height,duration:frame=best_effort_timestamp_time' -of json (Resolve-Path -LiteralPath $Path).Path
if ($LASTEXITCODE) {throw 'ffprobe failed'}
$report=$data | ConvertFrom-Json
$s=$report.streams[0]
if ($report.streams.Count -ne 1 -or $s.codec_name -ne 'h264' -or !$report.frames.Count) {throw 'Expected silent AVC'}
if (($Width -and $s.width -ne $Width) -or ($Height -and $s.height -ne $Height)) {throw 'Dimensions mismatch'}
if ($DurationMs -and [Math]::Abs([double]$s.duration * 1000 - $DurationMs) -gt 100) {throw "Duration mismatch: $($s.duration)s"}
$last=-1
foreach ($frame in $report.frames) {
    $t=[double]$frame.best_effort_timestamp_time
    if ($t -le $last -or ($last -eq -1 -and $t -ne 0)) {throw "Unexpected timestamp $t"}
    $last=$t
}
Write-Host "PASS $($s.width)x$($s.height) frames=$($report.frames.Count) duration=$($s.duration)s"
