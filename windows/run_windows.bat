@echo off
cd /d "%~dp0\.."
if exist "windows\.venv\Scripts\python.exe" (
    "windows\.venv\Scripts\python.exe" "windows\main.py"
) else (
    python "windows\main.py"
)
