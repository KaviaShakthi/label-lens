@echo off
rem Starts the Label Lens backend and frontend and opens the app. Double-click this file.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0start-dev.ps1"
if errorlevel 1 pause
