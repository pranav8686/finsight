@echo off
title FinSight
cd /d "%~dp0"
python -c "import flask" 2>nul || python -m pip install flask
if errorlevel 1 exit /b 1
echo FinSight - http://127.0.0.1:5000
python demo.py
