#Requires -Version 7.2
[CmdletBinding()]
param([switch]$Offline,[switch]$SkipBuild,[switch]$Smoke,[ValidateSet('BYD-Vehicle','BYD-Mobile')][string[]]$Target=@('BYD-Vehicle','BYD-Mobile'))
. "$PSScriptRoot/emulator-common.ps1"
if (!$SkipBuild) {
    & "$PSScriptRoot/dependencies.ps1" -Offline:$Offline
    $tasks = @('--no-daemon',':app:assembleDebug',':app:assembleDebugAndroidTest')
    if ($Offline) {$tasks += '--offline'}
    & "$project/gradlew.bat" -p $project @tasks
    if ($LASTEXITCODE) {throw 'Build failed'}
}
$dir = "$project/app/build/outputs/apk"
$failed = @()
foreach ($name in $Target) {
    $id = Get-ProjectSerial $name
    Write-Host "Installing on $name ($id)"
    Invoke-Device $id install -r "$dir/debug/app-debug.apk"
    Invoke-Device $id install -r "$dir/androidTest/debug/app-debug-androidTest.apk"
    if ($Smoke) {
        $output = (Invoke-Device $id shell am instrument -w com.kawav.byddashcamsplitter.probe.test/com.kawav.probe.SmokeTest) -join [Environment]::NewLine
        Write-Host $output
        if ($output -notmatch 'INSTRUMENTATION_CODE: -1\b' -or $output -match '[1-9]\d* 项异常|INSTRUMENTATION_FAILED|INSTRUMENTATION_RESULT: error=') { $failed+=$name }
    }
}
if ($failed.Count) { throw "Review media tests: $failed" }
