# UTDSports: Up To Date Sports

Real-Time Event Streaming with Java and Apache Kafka, for CSC311 Advanced Programming. A simulated football
telemetry feed: one Java producer, two independent Java consumers (live stats and big-play alerts), and a
React dashboard served by Java.

## Setup (once per computer)

You need Java 21 or newer, Node.js (to build the dashboard), IntelliJ IDEA or Maven, and Docker Desktop.

On Windows, Docker needs WSL first. In PowerShell opened **as Administrator**:

```powershell
wsl --install --no-distribution
```

Restart the computer, then:

```powershell
winget install -e --id Docker.DockerDesktop
```

Open Docker Desktop once and wait until it says it is running.

## Run

From this folder, build once:

```powershell
.\build.cmd
```

### One-click demo (Windows)

With Docker Desktop running, double-click `demo.cmd`. It starts three brokers and the programs in one Windows
Terminal window and opens the dashboard. Keys in the top pane start the game, crash and restart the stats
program, stop and start a broker, add a second stats program, and shut everything down. Each key shows the
command it runs.

### By hand

Start Kafka with three brokers, then wait about 20 seconds:

```powershell
docker compose -f docker-compose.cluster.yml up -d
```

Open a separate terminal for each of these:

```powershell
.\run.cmd dashboard
```

```powershell
.\run.cmd stats
```

```powershell
.\run.cmd alerts
```

```powershell
.\run.cmd producer --delay-ms 700
```

Then open http://localhost:8080.

For one broker instead of three, use `docker compose up -d`.

## Reset between runs

Stop the Java programs, then:

```powershell
docker compose -f docker-compose.cluster.yml down
```

This erases the topics. Old stats snapshots are detected and ignored automatically.
