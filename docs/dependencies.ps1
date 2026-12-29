#Requires -Version 7.2
[CmdletBinding()]
param([switch]$Offline)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$cache = Join-Path $root '.cache'
$env:JAVA_HOME ??= [Environment]::GetEnvironmentVariable('JAVA_HOME','User')
$env:JAVA_HOME ??= "$env:ProgramFiles\Android\Android Studio\jbr"
$env:ANDROID_HOME ??= [Environment]::GetEnvironmentVariable('ANDROID_HOME','User')
$env:ANDROID_HOME ??= "$env:LOCALAPPDATA\Android\Sdk"
$tools = Join-Path $env:ANDROID_HOME 'build-tools/36.0.0'
foreach ($path in @(
    "$env:JAVA_HOME/bin/java.exe", "$env:JAVA_HOME/bin/jlink.exe",
    "$env:ANDROID_HOME/platforms/android-36/android.jar",
    "$tools/apksigner.bat", "$tools/aapt.exe", "$root/gradlew.bat"
)) {
    if (!(Test-Path -LiteralPath $path -PathType Leaf)) { throw "Missing $path. See docs/README.md." }
}

$archive = Join-Path $cache 'ffmpeg.7z'
$bin = Join-Path $cache 'ffmpeg-9.0.2-essentials_build/bin'
$sha = '4705843CCAAF54257C16AD90F3E952ECE33C17DF964ECF7BFDBB0F49C7171077'
$hashes = @{
    'ffmpeg.exe'  = '3256173F3F8BFFD7DF12227C68ADF68025EDB1832273A9530688A7BB1ED8EDEC'
    'ffprobe.exe' = 'F0D36ECBBDD3BCFAC3EFA078C96C7271C2E68B3810595552AC3B7F17E9A65C52'
}
if (!(Test-Path -LiteralPath "$bin/ffmpeg.exe") -or !(Test-Path -LiteralPath "$bin/ffprobe.exe")) {
    New-Item -ItemType Directory -Force -Path $cache | Out-Null
    if (!(Test-Path -LiteralPath $archive)) {
        if ($Offline) { throw 'Missing .cache/ffmpeg.7z. Prepare dependencies online first.' }
        $url = 'https://github.com/GyanD/codexffmpeg/releases/download/9.0.2/ffmpeg-9.0.2-essentials_build.7z'
        curl.exe --fail --silent --show-error --location --retry 3 --connect-timeout 30 --max-time 900 $url --output "$archive.part"
        if ($LASTEXITCODE -ne 0 -or (Get-FileHash -LiteralPath "$archive.part").Hash -ne $sha) {
            throw 'Failed to download or verify FFmpeg.'
        }
        Move-Item -LiteralPath "$archive.part" -Destination $archive
    }
    if ((Get-FileHash -LiteralPath $archive).Hash -ne $sha) { throw 'FFmpeg cache checksum mismatch.' }
    tar.exe -xf $archive -C $cache
    if ($LASTEXITCODE -ne 0) { throw 'Cannot extract FFmpeg with tar.exe.' }
}
foreach ($name in $hashes.Keys) {
    if ((Get-FileHash -LiteralPath "$bin/$name").Hash -ne $hashes[$name]) { throw "Unexpected binary: $name" }
}
Write-Host 'Android SDK, JDK and fixture tools verified.'
