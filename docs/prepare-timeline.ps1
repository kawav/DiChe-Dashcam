#Requires -Version 7.2
# Creates only synthetic recordings on the dedicated vehicle emulator.
[CmdletBinding()]
param()
. "$PSScriptRoot/emulator-common.ps1"
$id=Get-ProjectSerial BYD-Vehicle
& "$PSScriptRoot/prepare-samples.ps1"
$stamp=Get-Date -Format yyyyMMddHHmmss
$base="/sdcard/Recorder"
foreach($kind in 'Normal','Event'){
    $target="$base/$kind/DiCheDemo-$stamp"
    Invoke-Device $id shell mkdir $target
    $fixture=if($kind -eq 'Normal'){'fixture-five.mp4'}else{'fixture-evt.mp4'}
    Invoke-Device $id push "$project/.cache/$fixture" "$target/.sample"
}
$start=[datetime]::Today.AddHours(21)
$commands=foreach($i in 0..119){
    $moment=$start.AddHours(-($i%12)).AddDays(-[math]::Floor($i/12))
    if($i%5 -eq 4){
        $file="EVT_$($moment.ToString('yyyyMMdd_HH'))2730_Demo.mp4"
        $kind='Event'
    }else{
        $file="V5IN1H-$($moment.ToString('yyyy-MM-dd-HH'))-15-00-Demo.mp4"
        $kind='Normal'
    }
    $dir="$base/$kind/DiCheDemo-$stamp"
    "cp $dir/.sample $dir/$file"
}
# Batch to avoid one adb process per file.
foreach($block in 0..5){
    $first=$block*20
    Invoke-Device $id shell ($commands[$first..($first+19)] -join ' && ')
}
foreach($kind in 'Normal','Event'){
    Invoke-Device $id shell rm "$base/$kind/DiCheDemo-$stamp/.sample"
}
Write-Host "Added 120 synthetic clips under Recorder/{Normal,Event}/DiCheDemo-$stamp on $id."
