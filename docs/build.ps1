#Requires -Version 7.2
[CmdletBinding()]
param([string]$Name, [switch]$Offline, [switch]$Clean, [switch]$Release)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
if ($Name -and $Name -notmatch '^[A-Za-z0-9][A-Za-z0-9_-]*$') { throw 'Invalid package folder name.' }
& "$PSScriptRoot/dependencies.ps1" -Offline:$Offline

$variant = if ($Release) { 'release' } else { 'debug' }
if ($Release) {
    if (!$env:BYD_RELEASE_STORE -or !(Test-Path -LiteralPath $env:BYD_RELEASE_STORE -PathType Leaf) -or
        !$env:BYD_RELEASE_ALIAS -or !$env:BYD_STORE_PASSWORD -or !$env:BYD_KEY_PASSWORD) {
        throw 'Set BYD_RELEASE_STORE, BYD_RELEASE_ALIAS, BYD_STORE_PASSWORD and BYD_KEY_PASSWORD outside Git.'
    }
    $tasks = @('--no-daemon', ':app:assembleRelease', ':app:lintRelease')
} else { $tasks = @('--no-daemon', ':app:assembleDebug', ':app:lintDebug') }
if ($Clean) { $tasks = @('clean') + $tasks }
if ($Offline) { $tasks += '--offline' }
Push-Location -LiteralPath $root
try {
    & "$root/gradlew.bat" @tasks
    if ($LASTEXITCODE -ne 0) { throw 'Android build failed.' }
} finally { Pop-Location }

$apkDir = Join-Path $root "app/build/outputs/apk/$variant"
$meta = Get-Content -Raw -LiteralPath "$apkDir/output-metadata.json" | ConvertFrom-Json
$expectedFile = if ($Release) { 'app-release-unsigned.apk' } else { 'app-debug.apk' }
if ($meta.variantName -ne $variant -or $meta.elements.Count -ne 1 -or $meta.elements[0].outputFile -ne $expectedFile) {
    throw "Expected one universal $variant APK."
}
$version = $meta.elements[0].versionName
if ($version -notmatch '^\d+\.\d+\.\d+$') { throw "Unexpected version $version" }
$base = "DiChe-v$version-$variant"
if (!$Name) { $Name = "$base-$(Get-Date -Format 'yyyyMMdd-HHmmss')" }
$out = Join-Path $root "dist/$Name"
foreach ($path in @($out,"$out.zip","$out.zip.sha256")) {
    if (Test-Path -LiteralPath $path) { throw "Output exists. Choose another -Name. $path" }
}
New-Item -ItemType Directory -Path $out | Out-Null
$apk = Join-Path $out "$base.apk"
if ($Release) {
    $tools = "$env:ANDROID_HOME/build-tools/36.0.0"
    & "$tools/zipalign.exe" -c 4 "$apkDir/$expectedFile"
    if ($LASTEXITCODE) { throw 'Unaligned release APK' }
    & "$tools/apksigner.bat" sign --ks $env:BYD_RELEASE_STORE --ks-key-alias $env:BYD_RELEASE_ALIAS --ks-pass env:BYD_STORE_PASSWORD --key-pass env:BYD_KEY_PASSWORD --v4-signing-enabled false --out $apk "$apkDir/$expectedFile"
    if ($LASTEXITCODE) { throw 'Release signing failed' }
} else { Copy-Item -LiteralPath "$apkDir/$expectedFile" -Destination $apk }
Copy-Item -LiteralPath "$PSScriptRoot/车机使用说明.txt","$root/LICENSE","$PSScriptRoot/ZXing-Core.txt" -Destination $out
function Write-ProbeChecksum([string]$File) {
    $hash = (Get-FileHash -LiteralPath $File -Algorithm SHA256).Hash
    "$hash  $([IO.Path]::GetFileName($File))" | Set-Content -LiteralPath "$File.sha256" -Encoding ascii
}
Write-ProbeChecksum $apk
& "$PSScriptRoot/test.ps1" -Apk $apk -Offline -Release:$Release
[IO.Compression.ZipFile]::CreateFromDirectory($out, "$out.zip", [IO.Compression.CompressionLevel]::Optimal, $true)
Write-ProbeChecksum "$out.zip"
Write-Host "APK  $apk"
Write-Host "ZIP  $out.zip"
