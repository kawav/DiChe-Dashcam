@echo off
pwsh.exe -NoProfile -File "%~dp0manual-test.ps1"
if errorlevel 1 pause
