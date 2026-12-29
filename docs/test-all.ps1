#Requires -Version 7.2
[CmdletBinding()]
param([switch]$Offline,[switch]$SkipBuild,[switch]$Visible)
. "$PSScriptRoot/emulator-common.ps1"
& "$PSScriptRoot/setup-emulators.ps1" -Offline:$Offline
& "$PSScriptRoot/start-emulators.ps1" -Headless:(!$Visible)
$results=[ordered]@{}
try {
    & "$PSScriptRoot/deploy.ps1" -Offline:$Offline -SkipBuild:$SkipBuild -Smoke
    $results.media='PASS'
    foreach($target in 'BYD-Vehicle','BYD-Mobile'){
        $id=Get-ProjectSerial $target
        $smart=Invoke-Device $id shell am instrument -w -e suite smart com.kawav.byddashcamsplitter.probe.test/com.kawav.probe.SmokeTest
        $smart
        if(!($smart -match 'INSTRUMENTATION_CODE: -1') -or !($smart -match 'PASS smart')){throw "Smart connection failed on $target"}
        $batch=Invoke-Device $id shell am instrument -w -e suite batch com.kawav.byddashcamsplitter.probe.test/com.kawav.probe.SmokeTest
        $batch
        if(!($batch -match 'INSTRUMENTATION_CODE: -1') -or !($batch -match 'PASS batch')){throw "Batch selection failed on $target"}
        $check=Invoke-Device $id shell am instrument -w -e suite updates com.kawav.byddashcamsplitter.probe.test/com.kawav.probe.SmokeTest
        $check
        if(!($check -match 'INSTRUMENTATION_CODE: -1') -or !($check -match 'PASS updates')){throw "Update regression failed on $target"}
    }
    $results.batch='PASS'
    $results.smart='PASS'
    $results.updates='PASS'
    & "$PSScriptRoot/prepare-samples.ps1"
    $results.samples='PASS'
    & "$PSScriptRoot/test-network.ps1"
    $results.direct='PASS'
    & "$PSScriptRoot/test-transfer.ps1"
    $results.http='PASS'
    $id=Get-ProjectSerial BYD-Vehicle
    $out=Invoke-Device $id shell am instrument -w -e suite link com.kawav.byddashcamsplitter.probe.test/com.kawav.probe.SmokeTest
    $out
    if(!($out -match 'INSTRUMENTATION_CODE: -1') -or !($out -match 'PASS TLS')){throw 'Link regression failed'}
    $results.link='PASS'
} finally {
    foreach($stage in 'media','updates','samples','direct','http','link','smart'){
        if(!$results.Contains($stage)){$results[$stage]='NOT RUN'}
    }
    $first=$results.Keys | Where-Object {$results[$_] -eq 'NOT RUN'} | Select-Object -First 1
    if($first){$results[$first]='FAIL'}
    $results | Format-Table
    & "$PSScriptRoot/collect-logs.ps1"
}
