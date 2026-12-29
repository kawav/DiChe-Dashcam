#Requires -Version 7.2
$ErrorActionPreference = 'Stop'
$env:ANDROID_HOME ??= [Environment]::GetEnvironmentVariable('ANDROID_HOME','User')
$env:ANDROID_HOME ??= "$env:LOCALAPPDATA\Android\Sdk"
$env:JAVA_HOME ??= [Environment]::GetEnvironmentVariable('JAVA_HOME','User')
$env:JAVA_HOME ??= "$env:ProgramFiles\Android\Android Studio\jbr"
$adb = "$env:ANDROID_HOME\platform-tools\adb.exe"
$emulator = "$env:ANDROID_HOME\emulator\emulator.exe"
$cli = "$env:ANDROID_HOME\cmdline-tools\latest\bin"
$project = Split-Path -Parent $PSScriptRoot
$avdHome = $env:ANDROID_AVD_HOME ?? (Join-Path ($env:ANDROID_USER_HOME ?? "$HOME\.android") 'avd')
$devices = @(
    @{Name='BYD-Vehicle';Api=32;Profile='pixel_c';Width=1920;Height=1080;Dpi=240;Ram=6144;Storage='64G';Orientation='landscape'},
    @{Name='BYD-Mobile';Api=35;Profile='pixel_6';Width=1080;Height=2400;Dpi=420;Ram=4096;Storage='32G';Orientation='portrait'}
)
function Invoke-Device([string]$Serial) {
    if ($Serial -notmatch '^emulator-\d+$') { throw "Invalid emulator serial $Serial" }
    $result = & $adb -s $Serial @args
    if ($LASTEXITCODE -ne 0) { throw "ADB failed on $Serial ($($args[0])) $result" }
    $result
}
function Find-AvdSerial([string]$Name) {
    if ($Name -notin $devices.Name) { throw "Not a project device: $Name" }
    $lines = & $adb devices
    if ($LASTEXITCODE) { throw 'ADB devices failed' }
    foreach ($line in $lines) {
        if ($line -match '^(emulator-\d+)\s+device\s*$') {
            $id = $Matches[1]
            if ((& $adb -s $id emu avd name | Select-Object -First 1) -ceq $Name) {return $id}
        }
    }
}
function Get-ProjectSerial([string]$Name) {
    $id = Find-AvdSerial $Name
    if (!$id -or (Invoke-Device $id shell getprop sys.boot_completed) -ne '1') { throw "Start $Name first." }
    $id
}
function Get-WifiAddress([string]$Serial) {
    $info = (Invoke-Device $Serial shell ip -4 addr show wlan0) -join ' '
    if ($info -match '\binet (\d+\.\d+\.\d+\.\d+)/') { return $Matches[1] }
    throw "No wlan0 IPv4 on $Serial"
}
