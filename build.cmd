@echo off
rem Builds the React dashboard, then compiles the Java code, runs the tests and creates
rem target\utdsports.jar. Maven comes from your PATH or from inside IntelliJ IDEA.
setlocal
cd /d "%~dp0"

where npm >nul 2>nul
if errorlevel 1 (
    echo Node.js was not found, so the React dashboard is not being built.
) else (
    pushd dashboard
    call npm install --no-fund --no-audit
    if errorlevel 1 exit /b 1
    call npm run build
    if errorlevel 1 exit /b 1
    popd
)

set "MVN="
where mvn >nul 2>nul && set "MVN=mvn"
if not defined MVN for /d %%D in ("C:\Program Files\JetBrains\IntelliJ IDEA*") do set "MVN=%%D\plugins\maven\lib\maven3\bin\mvn.cmd"
if not defined MVN (
    echo Maven was not found. Open this folder in IntelliJ and run the Maven "package" goal.
    exit /b 1
)
call "%MVN%" -B -q clean package
