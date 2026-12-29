#Requires -Version 7.2
[CmdletBinding()]
param()
. "$PSScriptRoot/emulator-common.ps1"
$vehicle = Get-ProjectSerial 'BYD-Vehicle'
$mobile = Get-ProjectSerial 'BYD-Mobile'
function Test-WifiTransfer([string]$Server, [string]$Client) {
    $from = Get-WifiAddress $Server
    $to = Get-WifiAddress $Client
    if ($from -eq $to) { throw "Shared address $from. Check emulator version and Wi-Fi." }
    $port = Get-Random -Minimum 24000 -Maximum 48000
    $token = [guid]::NewGuid().ToString('N')
    $file = "/data/local/tmp/byd-$token"
    # Run one bounded TCP transfer. The content never goes through adb forward/reverse.
    $listener = $null
    try {
        $digest = Invoke-Device $Server shell "dd if=/dev/urandom of=$file bs=65536 count=16 2>/dev/null && sha256sum $file"
        if ($digest -notmatch '^([a-f0-9]{64}) ') {throw "Cannot create fixture $digest"}
        $expected = $Matches[1]
        $command = "timeout 25 toybox nc -4 -s $from -p $port -l /system/bin/cat $file"
        $listener = Start-Process -WindowStyle Hidden -FilePath $adb -ArgumentList @('-s',$Server,'shell',('"' + $command + '"')) -PassThru
        Start-Sleep -Milliseconds 1200
        $actual = Invoke-Device $Client shell "sleep 5 | timeout 20 toybox nc -4 -s $to -w 8 -W 8 $from $port | sha256sum"
        if (!$listener.WaitForExit(26000) -or $listener.ExitCode -ne 0 -or $actual -notlike "$expected *") {
            throw "Direct TCP failed $from → $to. Expected $expected Received $actual Exit $($listener.ExitCode)"
        }
        Write-Host "PASS direct Wi-Fi $Server ($from) -> $Client ($to) 1048576 bytes SHA256 $expected"
    } finally {
        if ($listener -and !$listener.HasExited) { $listener.WaitForExit(26000) | Out-Null }
        Invoke-Device $Server shell rm -f $file
    }
}
Test-WifiTransfer $vehicle $mobile
Test-WifiTransfer $mobile $vehicle
