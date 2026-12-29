#Requires -Version 7.2
[CmdletBinding()]
param([switch]$Offline)
. "$PSScriptRoot/emulator-common.ps1"
$missing = @(
    if (!(Test-Path -LiteralPath $emulator)) {'emulator'}
    if (!(Test-Path -LiteralPath $adb)) {'platform-tools'}
    foreach ($d in $devices) {
        $pkg = "system-images/android-$($d.Api)/default/x86_64"
        if (!(Test-Path -LiteralPath "$env:ANDROID_HOME/$pkg/system.img")) {$pkg}
    }
)
if ($missing.Count) {
    if ($Offline) { throw "Missing SDK components: $missing" }
    & "$cli/android.exe" sdk install @missing
    if ($LASTEXITCODE) { throw "SDK install failed: $missing" }
}
& $emulator -accel-check
if ($LASTEXITCODE) { throw 'Enable Windows Hypervisor Platform and restart Windows first.' }
foreach ($d in $devices) {
    $name = $d.Name
    $ini = "$avdHome/$name.ini"
    $config = "$avdHome/$name.avd/config.ini"
    $settings = [ordered]@{
        'hw.lcd.width'=$d.Width; 'hw.lcd.height'=$d.Height; 'hw.lcd.density'=$d.Dpi
        'hw.initialOrientation'=$d.Orientation; 'hw.ramSize'=$d.Ram; 'hw.cpu.ncore'=4
        'hw.gpu.enabled'='yes'; 'hw.gpu.mode'='auto'; 'hw.keyboard'='yes'
        'disk.dataPartition.size'=$d.Storage; 'showDeviceFrame'='no'
        'skin.name'="$($d.Width)x$($d.Height)"; 'skin.path'="_no_skin"
        'hw.camera.back'='virtualscene'; 'hw.camera.front'='none'
    }
    if (Test-Path -LiteralPath $ini) {
        $cfg = @{}
        foreach ($line in Get-Content -LiteralPath $config) {
            if ($line -match '^([^= ]+)\s*=\s*(.*)$') { $cfg[$Matches[1]] = $Matches[2] }
        }
        if ($cfg['image.sysdir.1'].Replace('\','/') -notlike "*android-$($d.Api)/default/x86_64*") {throw "$name image conflict"}
        foreach ($k in @('hw.lcd.width','hw.lcd.height','hw.lcd.density','hw.cpu.ncore','hw.ramSize')) {
            if ($cfg[$k] -ne $settings[$k]) {throw "$name $k conflict. Existing AVD preserved."}
        }
        Write-Host "Reusing $name"
        continue
    }
    if (Test-Path -LiteralPath "$avdHome/$name.avd") {throw "Existing AVD directory: $name"}
    $image = "system-images;android-$($d.Api);default;x86_64"
    'no' | & "$cli/avdmanager.bat" create avd -n $name -k ('"'+$image+'"') -d $d.Profile
    if ($LASTEXITCODE -or !(Test-Path -LiteralPath $config)) {throw "Cannot create $name"}
    $lines = @(Get-Content -LiteralPath $config | Where-Object { !$settings.Contains(($_ -split '=',2)[0].Trim()) })
    foreach ($k in $settings.Keys) { $lines += "$k=$($settings[$k])" }
    Set-Content -LiteralPath $config -Value $lines -Encoding utf8NoBOM
    Write-Host "Created $name"
}
& $emulator -list-avds
