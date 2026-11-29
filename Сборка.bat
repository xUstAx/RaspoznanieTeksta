@echo off
rem ============================================================
rem  Сборка проекта: компиляция + список зависимостей для запуска
rem  Maven ищется в PATH, затем среди установленных IntelliJ IDEA
rem ============================================================
chcp 65001 >nul
setlocal
cd /d "%~dp0"

set "MVN="
where mvn >nul 2>nul && set "MVN=mvn"
if not defined MVN (
    for /d %%D in ("%ProgramFiles%\JetBrains\*") do (
        if exist "%%D\plugins\maven\lib\maven3\bin\mvn.cmd" (
            set "MVN=%%D\plugins\maven\lib\maven3\bin\mvn.cmd"
        )
    )
)
if not defined MVN (
    echo Maven не найден. Откройте проект в IntelliJ IDEA и соберите там,
    echo либо установите Maven и добавьте в PATH.
    pause
    exit /b 1
)

echo [1/3] Компиляция...
call "%MVN%" -q -B compile
if errorlevel 1 (
    echo Ошибка компиляции.
    pause
    exit /b 1
)

echo [2/3] Список зависимостей...
call "%MVN%" -q -B dependency:build-classpath "-Dmdep.outputFile=target\cp.txt"
if errorlevel 1 (
    echo Ошибка при сборке списка зависимостей.
    pause
    exit /b 1
)

echo [3/3] Готово. Запускайте через Запуск.bat
pause
