@echo off
rem Usage: run producer ^| stats ^| alerts ^| dashboard
rem Producer options go after the name, for example: run producer --delay-ms 300 --plays 40
setlocal
set "JAR=%~dp0target\utdsports.jar"
if not exist "%JAR%" (
    echo Build first: .\build.cmd
    exit /b 1
)
set "MAIN="
if /i "%~1"=="producer" set "MAIN=edu.csc311.utdsports.producer.PlayByPlayProducer"
if /i "%~1"=="stats"    set "MAIN=edu.csc311.utdsports.stats.StatsConsumer"
if /i "%~1"=="alerts"   set "MAIN=edu.csc311.utdsports.alerts.AlertConsumer"
if /i "%~1"=="dashboard" set "MAIN=edu.csc311.utdsports.dashboard.DashboardServer"
if not defined MAIN (
    echo Usage: run producer ^| stats ^| alerts ^| dashboard
    exit /b 1
)
java -Dweb.dir="%~dp0dashboard\dist" -cp "%JAR%" %MAIN% %2 %3 %4 %5 %6 %7
