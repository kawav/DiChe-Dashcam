#Requires -Version 7.2
[CmdletBinding()]
param([Parameter(Mandatory)][string]$Apk, [switch]$Offline, [switch]$Release)
$ErrorActionPreference = 'Stop'
& "$PSScriptRoot/dependencies.ps1" -Offline:$Offline
$root = Split-Path -Parent $PSScriptRoot
$tools = Join-Path $env:ANDROID_HOME 'build-tools/36.0.0'
$apkPath = (Resolve-Path -LiteralPath $Apk).Path
$expected = Get-Content -LiteralPath "$apkPath.sha256" -Raw
$actual = (Get-FileHash -LiteralPath $apkPath -Algorithm SHA256).Hash
if ($expected.Trim() -ne "$actual  $([IO.Path]::GetFileName($apkPath))") { throw 'APK checksum mismatch.' }
& "$tools/apksigner.bat" verify $apkPath
if ($LASTEXITCODE -ne 0) { throw 'APK signature verification failed.' }
$info = & "$tools/aapt.exe" dump badging $apkPath
if ($LASTEXITCODE -ne 0 -or !($info -match "^package: name='com\.kawav\.byddashcamsplitter\.probe' ") -or
    ([bool]($info -match '^application-debuggable') -eq $Release.IsPresent) -or !($info -match "^sdkVersion:'23'") -or
    !($info -match "^launchable-activity: name='com\.kawav\.probe\.HomeActivity'")) {
    throw 'Unexpected package, build type, minSdk or activity.'
}
$permissions = @($info -match '^uses-permission')
$allowed = @(
    "uses-permission: name='android.permission.CAMERA'",
    "uses-permission: name='android.permission.INTERNET'",
    "uses-permission: name='android.permission.WRITE_EXTERNAL_STORAGE' maxSdkVersion='28'",
    "uses-permission: name='android.permission.READ_EXTERNAL_STORAGE' maxSdkVersion='29'",
    "uses-permission: name='android.permission.MANAGE_EXTERNAL_STORAGE'"
)
if ($permissions.Count -ne $allowed.Count -or (Compare-Object $allowed $permissions)) {
    throw "Unexpected permissions: $permissions"
}
$zip = [IO.Compression.ZipFile]::OpenRead($apkPath)
try {
    foreach ($resource in 'res/raw/mit.txt','res/raw/zxing.txt') {
        if (!$zip.GetEntry($resource)) { throw "Missing packaged license: $resource" }
    }
    $assets = @($zip.Entries | Where-Object FullName -Like 'assets/*')
    if ($assets.Count -ne 1 -or $assets[0].FullName -cne 'assets/test.mp4' -or $assets[0].Length -gt 2000000) {
        throw 'Expected only the generated test clip in assets/.'
    }
    $tempFile = Join-Path $root ('.cache/check-' + [Guid]::NewGuid().ToString('N') + '.mp4')
    [IO.Compression.ZipFileExtensions]::ExtractToFile($assets[0], $tempFile)
    try {
        $probe = Join-Path $root '.cache/ffmpeg-9.0.2-essentials_build/bin/ffprobe.exe'
        $json = & $probe -v error -count_frames -show_entries stream=codec_name,width,height,nb_read_frames,avg_frame_rate -of json $tempFile
        if ($LASTEXITCODE -ne 0) { throw 'Cannot decode test clip.' }
        $tracks = ($json | ConvertFrom-Json).streams
        $s = $tracks[0]
        if ($tracks.Count -ne 1 -or $s.codec_name -ne 'h264' -or $s.width -ne 3520 -or $s.height -ne 1080 -or
            $s.nb_read_frames -ne 125 -or $s.avg_frame_rate -ne '25/1') { throw 'Unexpected test clip format.' }
    } finally { Remove-Item -LiteralPath $tempFile }
} finally { $zip.Dispose() }
Write-Host "APK checks passed. SHA-256 $actual"
