#Requires -Version 7.2
[CmdletBinding()]
param()
. "$PSScriptRoot/emulator-common.ps1"
$folder="$project/returns/avd-$(Get-Date -Format yyyyMMdd-HHmmss)"
foreach($name in $devices.Name) {
    $id=Get-ProjectSerial $name
    New-Item -ItemType Directory -Path "$folder/$name" -Force | Out-Null
    foreach ($file in 'operations.jsonl','storage.json','latest/report.json') {
        $content = & $adb -s $id shell run-as com.kawav.byddashcamsplitter.probe cat "files/$file" 2>$null
        if (!$LASTEXITCODE) {
            Set-Content -LiteralPath "$folder/$name/$([IO.Path]::GetFileName($file))" -Value $content -Encoding utf8NoBOM
        }
    }
}
Write-Host "Private diagnostics: $folder"
