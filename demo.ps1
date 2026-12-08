# The classroom demo. Double-click demo.cmd; this script does the rest.
#
# It opens one Windows Terminal window with a menu on top and one pane per Java program below it.
# Each menu key prints the real command it runs. The programs are the same ones run.cmd starts.
#
# The same file plays three parts, chosen by the parameters:
#   (nothing)   checks the computer, then opens the window
#   -Menu       the top pane: starts Kafka and the dashboard, then waits for keys
#   -Pane name  one program pane: waits to be told to start its program
#   -Key n      do what menu key n does, without the menu
param(
    [switch]$Menu,
    [ValidateSet('stats1', 'stats2', 'alerts', 'producer')][string]$Pane,
    [ValidateSet('0', '1', '2', '3', '4', '5', '6')][string]$Key
)

$ErrorActionPreference = 'Continue'
$ProgressPreference = 'SilentlyContinue'

$GameDelayMs = 1200   # pause between plays: 1200 gives a game of about 3.5 minutes
$Broker = 'kafka-2'   # the broker that keys 4 and 5 stop and start
$DbImage = 'postgres:17'   # the accounts database (see docker-compose.cluster.yml)
$DemoUser = 'demo'         # an account the dashboard creates for the demo, so nobody has to sign up live
$DemoEmail = 'demo@example.com'
$DemoPassword = 'demo1234'
$LockoutMinutes = 2        # 5 wrong passwords lock an account; 2 minutes here (15 by default) so a slip cannot stall the demo

$root = $PSScriptRoot
$jar = Join-Path $root 'target\utdsports.jar'
$web = Join-Path $root 'dashboard\dist'
$cluster = Join-Path $root 'docker-compose.cluster.yml'
$single = Join-Path $root 'docker-compose.yml'
$signals = Join-Path $env:TEMP 'utdsports-demo'   # how the menu talks to the panes

$classes = @{
    stats1    = 'edu.csc311.utdsports.stats.StatsConsumer'
    stats2    = 'edu.csc311.utdsports.stats.StatsConsumer'
    alerts    = 'edu.csc311.utdsports.alerts.AlertConsumer'
    producer  = 'edu.csc311.utdsports.producer.PlayByPlayProducer'
    dashboard = 'edu.csc311.utdsports.dashboard.DashboardServer'
}
$titles = @{
    stats1 = 'STATS program'; stats2 = 'SECOND STATS program'
    alerts = 'ALERTS program'; producer = 'PRODUCER (the game)'
}

function Find-Docker {
    $command = Get-Command docker.exe -ErrorAction SilentlyContinue
    if ($command) { return $command.Source }
    foreach ($path in "$env:LOCALAPPDATA\Programs\DockerDesktop\resources\bin\docker.exe",
                      "$env:ProgramFiles\Docker\Docker\resources\bin\docker.exe") {
        if (Test-Path -LiteralPath $path) {
            $env:PATH = "$(Split-Path $path);$env:PATH"
            return $path
        }
    }
    return $null
}
$docker = Find-Docker

# Every Java program this demo starts carries -Dutdsports.demo=<name>, which is how we find it again.
function Get-DemoProcess($name) {
    $found = @(Get-CimInstance Win32_Process -Filter "Name='java.exe'" |
        Where-Object { $_.CommandLine -match "utdsports\.demo=$name(\s|""|$)" })
    # "java" on the PATH can be a small launcher that starts the real one. Prefer the real one:
    # its process id is the number the program prints.
    $ids = @($found | ForEach-Object { $_.ProcessId })
    $real = @($found | Where-Object { $ids -contains $_.ParentProcessId })
    if ($real.Count) { return $real[0] }
    if ($found.Count) { return $found[0] }
    return $null
}

function Stop-DemoProcesses {
    Get-CimInstance Win32_Process -Filter "Name='java.exe'" |
        Where-Object { $_.CommandLine -match 'utdsports\.demo=' } |
        ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
}

function Send-Start($name) {
    New-Item -ItemType File -Force -Path (Join-Path $signals "start-$name") | Out-Null
}

# ---------------------------------------------------------------- one program pane

function Invoke-Pane($name) {
    $waiting = @{
        stats1 = 'starting soon'; alerts = 'starting soon'
        stats2 = 'press 6 in the menu to add it'; producer = 'press 1 in the menu to start the game'
    }
    Write-Host "$($titles[$name]): $($waiting[$name])" -ForegroundColor DarkGray
    $start = Join-Path $signals "start-$name"
    $quit = Join-Path $signals 'quit'

    while (-not (Test-Path -LiteralPath $quit)) {
        if (-not (Test-Path -LiteralPath $start)) { Start-Sleep -Milliseconds 300; continue }
        Remove-Item -LiteralPath $start
        Write-Host "===== $($titles[$name]) =====" -ForegroundColor Cyan

        $javaArgs = @("-Dutdsports.demo=$name", "-Dweb.dir=$web", '-cp', $jar, $classes[$name])
        if ($name -eq 'producer') { $javaArgs += @('--delay-ms', "$GameDelayMs") }
        & java @javaArgs

        if (Test-Path -LiteralPath $quit) { break }
        switch ($name) {
            'producer' { Write-Host 'The game is over. Key 1 plays it again.' -ForegroundColor Cyan }
            'stats1' { Write-Host "$($titles[$name]) IS DOWN. Key 3 restarts it." -ForegroundColor Red }
            default { Write-Host "$($titles[$name]) IS DOWN." -ForegroundColor Red }
        }
    }
}

# ---------------------------------------------------------------- what each key does

# Returns the command that was run (or a note) and what to point at.
function Invoke-Key($number) {
    $java = 'java -cp target\utdsports.jar '
    switch ($number) {
        '1' {
            if (Get-DemoProcess 'producer') { return @{ Note = 'The game is already running.' } }
            Send-Start 'producer'
            return @{ Command = "$java$($classes.producer) --delay-ms $GameDelayMs"
                      Watch = 'plays arrive; each game always goes to the same partition' }
        }
        '2' {
            $stats = Get-DemoProcess 'stats1'
            if (-not $stats) { return @{ Note = 'The stats program is not running. Key 3 starts it.' } }
            & taskkill.exe /F /PID $stats.ProcessId | Out-Null
            $watch = 'after about 10 seconds: no stats instance and lag climbing; alerts keep going'
            if (Get-DemoProcess 'stats2') { $watch = 'after about 10 seconds the second stats program takes over' }
            return @{ Command = "taskkill /F /PID $($stats.ProcessId)"; Watch = $watch }
        }
        '3' {
            if (Get-DemoProcess 'stats1') { return @{ Note = 'The stats program is already running.' } }
            Send-Start 'stats1'
            return @{ Command = "$java$($classes.stats1)"
                      Watch = '"totals restored, resuming at offset", then the waiting messages' }
        }
        '4' {
            & $docker stop $Broker | Out-Null
            return @{ Command = "docker stop $Broker"
                      Watch = '2 brokers, new leaders, 2 of 3 in sync; plays still arrive' }
        }
        '5' {
            & $docker start $Broker | Out-Null
            return @{ Command = "docker start $Broker"; Watch = '3 brokers again, 3 of 3 in sync' }
        }
        '6' {
            if (Get-DemoProcess 'stats2') { return @{ Note = 'The second stats program is already running.' } }
            Send-Start 'stats2'
            return @{ Command = "$java$($classes.stats2)"
                      Watch = 'the 3 partitions are shared between the two stats programs' }
        }
    }
}

function Stop-Demo {
    Write-Host 'Shutting down...'
    New-Item -ItemType Directory -Force -Path $signals | Out-Null
    New-Item -ItemType File -Force -Path (Join-Path $signals 'quit') | Out-Null
    Stop-DemoProcesses
    & $docker compose -f $cluster down 2>&1 | Out-Null
    Write-Host 'Everything is stopped.'
}

# ---------------------------------------------------------------- the menu pane

function Start-Everything {
    # The login database image is downloaded once. Do that now, with a clear message, rather than as a
    # silent pause inside "docker compose up". Without internet it only works if the image is already here.
    & $docker image inspect $DbImage 2>&1 | Out-Null
    if ($LASTEXITCODE -ne 0) {
        Write-Host "Downloading $DbImage for the login database (first run only)..." -ForegroundColor Cyan
        & $docker pull $DbImage
        if ($LASTEXITCODE -ne 0) { throw "Could not download $DbImage. Connect to the internet once, then try again." }
    }

    Write-Host 'Starting three fresh Kafka brokers...' -ForegroundColor Cyan
    & $docker compose -f $single down 2>&1 | Out-Null
    & $docker compose -f $cluster down 2>&1 | Out-Null
    & $docker compose -f $cluster up -d 2>&1 | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Docker could not start the brokers.' }

    # All three must have joined before any program creates the topics, or they get fewer copies.
    Write-Host 'Waiting for all 3 brokers...'
    $deadline = (Get-Date).AddSeconds(120)
    do {
        Start-Sleep -Seconds 2
        $answer = & $docker exec kafka-1 /opt/kafka/bin/kafka-broker-api-versions.sh --bootstrap-server kafka-1:19092 2>$null
        $joined = @($answer | Select-String '\(id: \d').Count
        if ((Get-Date) -gt $deadline) { throw "Only $joined of 3 brokers joined." }
    } until ($joined -eq 3)

    # The dashboard cannot start without its accounts database, so wait until PostgreSQL says it is ready.
    Write-Host 'Waiting for the login database...'
    $deadline = (Get-Date).AddSeconds(90)
    do {
        Start-Sleep -Seconds 1
        $health = & $docker inspect -f '{{.State.Health.Status}}' accounts-db 2>$null
        if ((Get-Date) -gt $deadline) { throw "The login database (accounts-db) did not become ready. Last status: $health" }
    } until ($health -eq 'healthy')

    Write-Host 'Starting the dashboard...'
    $line = "-Dutdsports.demo=dashboard `"-Dweb.dir=$web`" -Daccounts.seed.username=$DemoUser -Daccounts.lockout.minutes=$LockoutMinutes " +
        "-Daccounts.seed.email=$DemoEmail -Daccounts.seed.password=$DemoPassword -cp `"$jar`" $($classes.dashboard)"
    Start-Process java -ArgumentList $line -WindowStyle Hidden `
        -RedirectStandardOutput (Join-Path $signals 'dashboard.log') `
        -RedirectStandardError (Join-Path $signals 'dashboard.err')
    $deadline = (Get-Date).AddSeconds(60)
    while ($true) {
        Start-Sleep -Seconds 1
        # 127.0.0.1, not localhost: on Windows, localhost first tries IPv6 for 2 seconds.
        try { $null = Invoke-WebRequest 'http://127.0.0.1:8080' -UseBasicParsing -TimeoutSec 2; break }
        catch { if ((Get-Date) -gt $deadline) { throw "The dashboard did not start. See $signals\dashboard.err" } }
    }

    Write-Host 'Starting the stats and alerts programs...'
    Send-Start 'stats1'
    Send-Start 'alerts'
    Start-Sleep -Seconds 5
    Start-Process 'http://localhost:8080'
}

function Show-Menu($result) {
    Clear-Host
    Write-Host 'UTDSports demo' -ForegroundColor Cyan
    Write-Host '  1  Start the game               4  Stop a broker'
    Write-Host '  2  Crash the stats program      5  Bring the broker back'
    Write-Host '  3  Restart the stats program    6  Add a second stats program'
    Write-Host '  0  Shut everything down'
    Write-Host 'Below: stats | second stats, then alerts, then producer' -ForegroundColor DarkGray
    Write-Host "Dashboard login: $DemoUser / $DemoPassword" -ForegroundColor DarkGray
    Write-Host ''
    if (-not $result) { Write-Host 'Ready.' -ForegroundColor Green; return }
    if ($result.Command) { Write-Host "> $($result.Command)" -ForegroundColor Yellow }
    if ($result.Watch) { Write-Host "  Watch: $($result.Watch)" -ForegroundColor Green }
    if ($result.Note) { Write-Host $result.Note -ForegroundColor Magenta }
}

# Waits for a key. Returns nothing if the demo was shut down from outside (demo.cmd -Key 0).
function Read-DemoKey {
    while (-not [Console]::KeyAvailable) {
        if (Test-Path -LiteralPath (Join-Path $signals 'quit')) { return $null }
        Start-Sleep -Milliseconds 100
    }
    return [string][Console]::ReadKey($true).KeyChar
}

function Invoke-Menu {
    try {
        Start-Everything
    } catch {
        Write-Host $_.Exception.Message -ForegroundColor Red
        Write-Host 'Press any key to clean up and close.'
        $null = Read-DemoKey
        Stop-Demo
        return
    }
    Show-Menu
    while ($true) {
        # Ignore keys pressed while the last step was still running.
        while ([Console]::KeyAvailable) { $null = [Console]::ReadKey($true) }
        $pressed = Read-DemoKey
        if ($null -eq $pressed) { return }
        if ($pressed -eq '0') {
            Show-Menu @{ Note = 'Press 0 again to shut everything down, or any other key to stay.' }
            if ((Read-DemoKey) -eq '0') { Stop-Demo; return }
            Show-Menu
        } elseif ($pressed -and '123456'.Contains($pressed)) {
            Show-Menu (Invoke-Key $pressed)
        }
    }
}

# ---------------------------------------------------------------- the double-click

function Stop-WithMessage($message) {
    Write-Host $message -ForegroundColor Red
    exit 1
}

function Open-Window {
    if (-not (Test-Path -LiteralPath $jar) -or -not (Test-Path -LiteralPath (Join-Path $web 'index.html'))) {
        Stop-WithMessage 'The project is not built yet. In this folder run:  .\build.cmd'
    }
    if (-not (Get-Command wt.exe -ErrorAction SilentlyContinue)) { Stop-WithMessage 'Windows Terminal is not installed.' }
    if (-not $docker) { Stop-WithMessage 'Docker is not installed.' }
    & $docker info 2>&1 | Out-Null
    if ($LASTEXITCODE -ne 0) {
        Stop-WithMessage 'Docker is not running. Open Docker Desktop, wait until it says it is running, then try again.'
    }

    Stop-DemoProcesses   # anything left over from last time
    Start-Sleep -Milliseconds 500
    $byHand = @(Get-CimInstance Win32_Process -Filter "Name='java.exe'" |
        Where-Object { $_.CommandLine -match 'edu\.csc311\.utdsports' })
    if ($byHand.Count) { Stop-WithMessage 'Close the UTDSports programs you started by hand, then try again.' }

    if (Test-Path -LiteralPath $signals) { Get-ChildItem -LiteralPath $signals -File | Remove-Item }
    New-Item -ItemType Directory -Force -Path $signals | Out-Null

    $run = "powershell -NoProfile -ExecutionPolicy Bypass -File `"$PSCommandPath`""
    $here = "-d `"$root`""
    # Four rows: menu, the two stats programs side by side, alerts, producer.
    # -H puts the new pane below, -V beside; -s is the new pane's share of the one being split.
    # Pane numbers count from 0 in creation order. -M opens maximized, so the panes have room.
    $layout = "-w new -M new-tab --title UTDSports --suppressApplicationTitle $here $run -Menu ; " +
        "split-pane -H -s 0.70 $here $run -Pane stats1 ; " +
        "split-pane -H -s 0.57 $here $run -Pane alerts ; " +
        "split-pane -H -s 0.50 $here $run -Pane producer ; " +
        "focus-pane -t 1 ; split-pane -V -s 0.50 $here $run -Pane stats2 ; " +
        "focus-pane -t 0"
    Start-Process wt.exe -ArgumentList $layout
}

if ($Pane) { Invoke-Pane $Pane }
elseif ($Menu) { Invoke-Menu }
elseif ($Key -eq '0') { Stop-Demo }
elseif ($Key) { Invoke-Key $Key }
else { Open-Window }
