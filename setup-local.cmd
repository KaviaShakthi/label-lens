@echo off
rem Label Lens one-time setup. Double-click this file, or run it from a terminal.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0setup-local.ps1" %*
echo.
pause
