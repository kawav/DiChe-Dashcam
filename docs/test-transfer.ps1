#Requires -Version 7.2
[CmdletBinding()]
param()
. "$PSScriptRoot/emulator-common.ps1"
$id = Get-ProjectSerial BYD-Mobile
$result = Invoke-Device $id shell am instrument -w -e suite transfer com.kawav.byddashcamsplitter.probe.test/com.kawav.probe.SmokeTest
$result
if (!($result -match 'INSTRUMENTATION_CODE: -1') -or !($result -match 'PASS 181 MiB')) { throw 'Transfer test failed' }
