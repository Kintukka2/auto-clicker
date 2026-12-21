@echo off
rem Double-click to install Cadence on your phone over USB (see Install-Cadence.ps1).
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0Install-Cadence.ps1" %*
