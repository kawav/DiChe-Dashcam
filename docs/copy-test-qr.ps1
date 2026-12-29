#Requires -Version 7.2
[CmdletBinding()]
param()
. "$PSScriptRoot/emulator-common.ps1"
$car = Get-ProjectSerial BYD-Vehicle
$phone = Get-ProjectSerial BYD-Mobile
$source = Invoke-Device $car shell 'ls -t /sdcard/Pictures/DiChe/DiChe_QR_*.png | head -1'
if ($source -notmatch '^/sdcard/Pictures/DiChe/DiChe_QR_\d+\.png$') {throw 'Save the QR image on BYD-Vehicle first'}
$path = "$project/.cache/qr-$([guid]::NewGuid().ToString('N')).png"
$photo = '/sdcard/Pictures/BYD_link_test.png'
try {
    Invoke-Device $car pull $source $path
    Invoke-Device $phone push $path $photo
    Invoke-Device $phone shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file://$photo"
} finally {if(Test-Path -LiteralPath $path){Remove-Item -LiteralPath $path}}
