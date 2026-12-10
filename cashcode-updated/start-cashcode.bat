@echo off
rem CashCode launcher - starts the backend server and opens the browser.
cd /d "%~dp0backend\.."
echo Starting CashCode server...
start "CashCode server" /min java -cp backend CashCodeServer
timeout /t 2 /nobreak >nul
start http://localhost:8080/login.html
echo CashCode is opening in your browser. Keep the server window (minimized) running.
