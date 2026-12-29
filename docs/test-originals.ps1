#Requires -Version 7.2
[CmdletBinding()]
param([Parameter(Mandatory)][string]$Five,[Parameter(Mandatory)][string]$Evt,
      [string]$Single,[string]$AudioFixture,[ValidateSet('BYD-Vehicle','BYD-Mobile')][string]$Device='BYD-Vehicle')
. "$PSScriptRoot/emulator-common.ps1"
$id=Get-ProjectSerial $Device
$pkg='com.kawav.byddashcamsplitter.probe'
$folder=if($Single){'layouts'}else{'smoke'}
$inputs=if($Single){@(@($Five,'FIVE.mp4'),@($Evt,'QUAD.mp4'),@($Single,'SINGLE.mp4'))}else{@(@($Five,'five.mp4'),@($Evt,'evt.mp4'))}
if($AudioFixture -and !$Single){throw 'Use -AudioFixture with -Single'}
if($AudioFixture){$inputs+=,@($AudioFixture,'AAC.mp4')}
Invoke-Device $id shell run-as $pkg mkdir -p "cache/$folder"
try {
    foreach($item in $inputs) {
        $file=Get-Item -LiteralPath $item[0]
        $dest="cache/$folder/$($item[1])"
        $p=[System.Diagnostics.Process]::new()
        $p.StartInfo.FileName=$adb
        $p.StartInfo.UseShellExecute=$false
        $p.StartInfo.CreateNoWindow=$true
        $p.StartInfo.RedirectStandardInput=$true
        $p.StartInfo.RedirectStandardOutput=$true
        $p.StartInfo.RedirectStandardError=$true
        foreach($arg in @('-s',$id,'exec-in',"run-as $pkg sh -c 'cat > $dest'")) { $p.StartInfo.ArgumentList.Add($arg) }
        $source=$file.OpenRead()
        try {
            [void]$p.Start()
            try { $source.CopyTo($p.StandardInput.BaseStream,32768) } finally { $p.StandardInput.Close() }
            $p.WaitForExit()
            if ($p.ExitCode -ne 0) {throw $p.StandardError.ReadToEnd()}
        } finally { $source.Dispose();$p.Dispose() }
        for($i=0;$i -lt 40;$i++){
            if((Invoke-Device $id shell run-as $pkg stat -c %s $dest) -eq $file.Length){break}
            Start-Sleep -Milliseconds 250
        }
        $hash=(Get-FileHash -LiteralPath $file.FullName).Hash
        if ((Invoke-Device $id shell run-as $pkg sha256sum $dest) -notlike "$hash *") {throw 'Private sample checksum mismatch'}
        Write-Host "Verified $dest $($file.Length) bytes"
    }
    if($Single){
        $suites=@('access','layouts')
        if($AudioFixture){$suites+='audio'}
        foreach($suite in $suites){
            $result=Invoke-Device $id shell am instrument -w -e suite $suite "$pkg.test/com.kawav.probe.SmokeTest"
            $result
            if(!($result -match 'INSTRUMENTATION_CODE: -1') -or !($result -match 'result=PASS')){throw "Failed $suite"}
        }
        return
    }
    $result=Invoke-Device $id shell am instrument -w "$pkg.test/com.kawav.probe.SmokeTest"
    $result
    if (!($result -match 'INSTRUMENTATION_CODE: -1') -or !($result -match '13 项通过，0 项异常')) { throw 'Review original media tests' }
} finally {
    foreach($item in $inputs){Invoke-Device $id shell run-as $pkg rm -f "cache/$folder/$($item[1])"}
    if($Single){
        foreach($name in 'output','copy-aac','copy-mute','crop-aac','crop-mute'){
            Invoke-Device $id shell run-as $pkg rm -f "cache/layouts/$name.mp4"
        }
    }else{
        foreach($i in 1,2){
            foreach($res in '1920x1080','800x540','960x540'){
                Invoke-Device $id shell run-as $pkg rm -f "cache/smoke/sample-$i-$res.mp4"
            }
        }
    }
}
