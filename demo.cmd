@echo off
rem Double-click for the classroom demo. Docker Desktop must be running and the project built.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0demo.ps1" %*
if errorlevel 1 pause
