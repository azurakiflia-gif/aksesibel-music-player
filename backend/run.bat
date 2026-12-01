@echo off
title KIFFLY MUSIC BACKEND
echo ========================================================
echo        KIFFLY MUSIC - BACKEND SERVICE (yt-dlp)
echo ========================================================
cd /d %~dp0
set PYTHONPATH=C:\Users\Zulkifli\Downloads\KFL MUSIK\yt-dlp-master\yt-dlp-master;%PYTHONPATH%

where py >nul 2>&1
if %ERRORLEVEL% equ 0 (
    py -m uvicorn app.main:app --host 0.0.0.0 --port 8000 --reload
) else (
    python -m uvicorn app.main:app --host 0.0.0.0 --port 8000 --reload
)
pause
