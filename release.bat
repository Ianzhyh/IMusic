@echo off
chcp 65001 >nul
setlocal
title IMusic Release Builder

cd /d "%~dp0"

if not exist "scripts\release.ps1" (
    echo [ERROR] scripts\release.ps1 not found.
    pause
    exit /b 1
)

powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\release.ps1" %*
set "EXIT_CODE=%ERRORLEVEL%"

echo.
if not "%EXIT_CODE%"=="0" (
    echo [FAILED] Release exited with code %EXIT_CODE%.
) else (
    echo [DONE] Release finished successfully.
)

echo %* | findstr /I /C:"-AutoYes" >nul
if errorlevel 1 (
    echo.
    pause
)
exit /b %EXIT_CODE%
