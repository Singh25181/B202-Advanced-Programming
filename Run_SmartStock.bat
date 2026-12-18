@echo off
setlocal
cd /d "%~dp0"
if exist "%~dp0runtime\bin\javaw.exe" (
    start "" "%~dp0runtime\bin\javaw.exe" -jar "%~dp0SmartStock.jar"
    exit /b
)
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\javaw.exe" (
    start "" "%JAVA_HOME%\bin\javaw.exe" -jar "%~dp0SmartStock.jar"
    exit /b
)
where javaw.exe >nul 2>nul
if not errorlevel 1 (
    start "" javaw.exe -jar "%~dp0SmartStock.jar"
    exit /b
)
powershell.exe -NoProfile -WindowStyle Hidden -Command "Add-Type -AssemblyName System.Windows.Forms; [void][System.Windows.Forms.MessageBox]::Show('Install Java 17 or Java 21, then open Run_SmartStock.bat again.','SmartStock')"
exit /b
