#Requires -Version 7.2
[CmdletBinding()]
param([Parameter(Mandatory)][string]$Five,[Parameter(Mandatory)][string]$Evt)
. "$PSScriptRoot/emulator-common.ps1"
$id=Get-ProjectSerial BYD-Vehicle
$pkg='com.kawav.byddashcamsplitter.probe'
Invoke-Device $id shell run-as $pkg mkdir -p cache/smoke
try {
    foreach($item in @(@($Five,'five.mp4'),@($Evt,'evt.mp4'))) {
        $file=Get-Item -LiteralPath $item[0]
        $dest="cache/smoke/$($item[1])"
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
        $hash=(Get-FileHash -LiteralPath $file.FullName).Hash
        if ((Invoke-Device $id shell run-as $pkg sha256sum $dest) -notlike "$hash *") {throw 'Private sample checksum mismatch'}
        Write-Host "Verified $dest $($file.Length) bytes"
    }
    $result=Invoke-Device $id shell am instrument -w "$pkg.test/com.kawav.probe.SmokeTest"
    $result
    if (!($result -match 'INSTRUMENTATION_CODE: -1') -or !($result -match '13 项通过，0 项异常')) { throw 'Review original media tests' }
} finally {
    Invoke-Device $id shell run-as $pkg rm -f cache/smoke/five.mp4 cache/smoke/evt.mp4
    foreach($i in 1,2){foreach($res in '1920x1080','800x540','960x540'){Invoke-Device $id shell run-as $pkg rm -f "cache/smoke/sample-$i-$res.mp4"}}
}
