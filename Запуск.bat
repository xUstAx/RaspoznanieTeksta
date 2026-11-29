@echo off
rem ============================================================
rem  Запуск приложения (двойной клик). Если проект ещё не
rem  собран — сначала выполняется сборка.
rem ============================================================
chcp 65001 >nul
setlocal
cd /d "%~dp0"

where java >nul 2>nul
if errorlevel 1 (
    echo Java не найдена. Установите JDK 17+ или откройте проект в IntelliJ IDEA.
    pause
    exit /b 1
)

if not exist "target\classes\raspoznanieteksta\Main.class" (
    echo Первая сборка...
    call "%~dp0Сборка.bat"
)
if not exist "target\cp.txt" (
    call "%~dp0Сборка.bat"
)

set /p CP=<"target\cp.txt"
start "" javaw -Dorg.slf4j.simpleLogger.defaultLogLevel=off -cp "target\classes;%CP%" raspoznanieteksta.Main
