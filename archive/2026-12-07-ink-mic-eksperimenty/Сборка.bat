@echo off
rem ============================================================
rem  Build: compile + dependency classpath for Run
rem  Maven is searched in PATH, then in installed IntelliJ IDEA,
rem  JAVA_HOME is auto-detected from .jdks / Program Files / Java
rem ============================================================
setlocal EnableExtensions
cd /d "%~dp0"

set "MVN="
where mvn >nul 2>nul && set "MVN=mvn"
if not defined MVN for /d %%D in ("%ProgramFiles%\JetBrains\*") do (
    if exist "%%D\plugins\maven\lib\maven3\bin\mvn.cmd" set "MVN=%%D\plugins\maven\lib\maven3\bin\mvn.cmd"
)
if not defined MVN (
    echo [ERROR] Maven not found. Open the project in IntelliJ IDEA to build,
    echo         or install Maven and add it to PATH.
    pause
    exit /b 1
)

rem ---- JAVA_HOME for Maven: any JDK 17+ ----
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\javac.exe" goto :javahome_ok
set "JAVA_HOME="
for /d %%D in ("%USERPROFILE%\.jdks\*") do (
    if exist "%%D\bin\javac.exe" if not defined JAVA_HOME set "JAVA_HOME=%%D"
)
if not defined JAVA_HOME for /d %%D in ("C:\Program Files\Java\*") do (
    if exist "%%D\bin\javac.exe" if not defined JAVA_HOME set "JAVA_HOME=%%D"
)
:javahome_ok
echo Using JAVA_HOME: "%JAVA_HOME%"

echo [1/3] Compiling...
call "%MVN%" -q -B compile
if errorlevel 1 (
    echo [ERROR] Compilation failed.
    pause
    exit /b 1
)

echo [2/3] Building dependency classpath...
call "%MVN%" -q -B dependency:build-classpath "-Dmdep.outputFile=target\cp.txt"
if errorlevel 1 (
    echo [ERROR] Classpath generation failed.
    pause
    exit /b 1
)

echo [3/3] Done. Now run the application (Run / Zapusk.bat).
pause
