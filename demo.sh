#!/bin/bash

# UTDSports macOS Demo Launcher

set -u

ROOT="$(cd "$(dirname "$0")" && pwd)"
JAR="$ROOT/target/utdsports.jar"
WEB="$ROOT/dashboard/dist"
CLUSTER="$ROOT/docker-compose.cluster.yml"
SINGLE="$ROOT/docker-compose.yml"

SIGNALS="/tmp/utdsports-demo-$(id -u)"

GAME_DELAY_MS=1200
BROKER="kafka-2"
DB_IMAGE="postgres:17"

DEMO_USER="demo"
DEMO_EMAIL="demo@example.com"
DEMO_PASSWORD="demo1234"
LOCKOUT_MINUTES=2

JAVA="$(/usr/libexec/java_home 2>/dev/null)/bin/java"

[ -x "$JAVA" ] || JAVA="$(command -v java)"

get_class() {
    case "$1" in
        stats1|stats2)
            echo "edu.csc311.utdsports.stats.StatsConsumer"
            ;;
        alerts)
            echo "edu.csc311.utdsports.alerts.AlertConsumer"
            ;;
        producer)
            echo "edu.csc311.utdsports.producer.PlayByPlayProducer"
            ;;
        *)
            echo "Unknown program: $1" >&2
            return 1
            ;;
    esac
}

mkdir -p "$SIGNALS"

# Open a new macOS Terminal window.
open_terminal() {
    osascript - "$1" <<'APPLESCRIPT'
on run argv
    tell application "Terminal"
        activate
        do script (item 1 of argv)
    end tell
end run
APPLESCRIPT
}

# Start a program pane.
pane() {
    local name="$1"
    local start="$SIGNALS/start-$name"
    local CLASS

    CLASS="$(get_class "$name")" || exit 1

    echo "Waiting for $name..."

    while [ ! -f "$SIGNALS/quit" ]; do

        if [ -f "$start" ]; then
            rm -f "$start"

            echo "Starting $name..."

            if [ "$name" = "producer" ]; then
                "$JAVA" "-Dutdsports.demo=$name" \
                    "-Dweb.dir=$WEB" \
                    -cp "$JAR" \
                    "$CLASS" \
                    --delay-ms "$GAME_DELAY_MS"
            else
                "$JAVA" "-Dutdsports.demo=$name" \
                    "-Dweb.dir=$WEB" \
                    -cp "$JAR" \
                    "$CLASS"
            fi

            echo "$name stopped."
        fi

        sleep 0.3
    done
}

# Send a start signal to a program.
start_program() {
    touch "$SIGNALS/start-$1"
}

# Find a running demo Java process.
find_process() {
    pgrep -f "utdsports.demo=$1" | grep -m 1 .
}

# Start the complete environment.
start_everything() {

    echo "Checking Docker..."

    docker info >/dev/null 2>&1 || {
        echo "Please start Docker Desktop first."
        exit 1
    }

    echo "Checking database image..."

    if ! docker image inspect "$DB_IMAGE" >/dev/null 2>&1; then
        docker pull "$DB_IMAGE" || exit 1
    fi

    echo "Starting Kafka brokers..."

    docker compose -f "$SINGLE" down
    docker compose -f "$CLUSTER" down
    docker compose -f "$CLUSTER" up -d || exit 1

    echo "Waiting for Kafka brokers..."

    for i in {1..60}; do
        BROKERS=$(docker exec kafka-1 \
            /opt/kafka/bin/kafka-broker-api-versions.sh \
            --bootstrap-server kafka-1:19092 2>/dev/null |
            grep -c '(id: ')

        [ "$BROKERS" -eq 3 ] && break
        sleep 2
    done

    if [ "${BROKERS:-0}" -ne 3 ]; then
        echo "Kafka brokers did not all become ready."
        exit 1
    fi

    echo "Waiting for PostgreSQL..."

    for i in {1..90}; do
        HEALTH=$(docker inspect \
            -f '{{.State.Health.Status}}' accounts-db 2>/dev/null || true)

        [ "$HEALTH" = "healthy" ] && break
        sleep 1
    done

    if [ "${HEALTH:-}" != "healthy" ]; then
        echo "Accounts database did not become ready."
        exit 1
    fi

    echo "Starting dashboard..."

    "$JAVA" \
        -Dutdsports.demo=dashboard \
        "-Dweb.dir=$WEB" \
        "-Daccounts.seed.username=$DEMO_USER" \
        "-Daccounts.lockout.minutes=$LOCKOUT_MINUTES" \
        "-Daccounts.seed.email=$DEMO_EMAIL" \
        "-Daccounts.seed.password=$DEMO_PASSWORD" \
        -cp "$JAR" \
        edu.csc311.utdsports.dashboard.DashboardServer \
        > "$SIGNALS/dashboard.log" 2>&1 &

    echo $! > "$SIGNALS/dashboard.pid"

    echo "Waiting for dashboard..."

    for i in {1..60}; do
        if curl -fsS http://127.0.0.1:8080 >/dev/null; then
            break
        fi
        sleep 1
    done

    if ! curl -fsS http://127.0.0.1:8080 >/dev/null; then
        echo "Dashboard failed to start. Check $SIGNALS/dashboard.log"
        exit 1
    fi

    echo "Opening Java program terminals..."

    for name in stats1 stats2 alerts producer; do
        COMMAND="cd \"$ROOT\" && bash \"$ROOT/demo.sh\" --pane $name"
        open_terminal "$COMMAND"
    done

    sleep 3

    start_program stats1
    start_program alerts

    open http://localhost:8080

    echo "UTDSports is ready!"
}

# Shut everything down.
stop_everything() {
    echo "Shutting down UTDSports..."

    touch "$SIGNALS/quit"

    if [ -f "$SIGNALS/dashboard.pid" ]; then
        kill "$(cat "$SIGNALS/dashboard.pid")" 2>/dev/null || true
    fi

    docker compose -f "$CLUSTER" down

    echo "Everything stopped."
}

# Interactive menu.
menu() {

    while true; do

        echo
        echo "===================================="
        echo "          UTDSports Demo"
        echo "===================================="
        echo "1  Start the game"
        echo "2  Crash the stats program"
        echo "3  Restart the stats program"
        echo "4  Stop Kafka broker 2"
        echo "5  Restart Kafka broker 2"
        echo "6  Add a second stats program"
        echo "0  Shut everything down"
        echo "===================================="

        read -n 1 -s KEY
        echo
        case "$KEY" in

            1)
                if ! find_process producer >/dev/null; then
                    start_program producer
                    echo "Starting game..."
                else
                    echo "Game is already running."
                fi
                ;;

            2)
                PID=$(find_process stats1 || true)
                if [ -n "$PID" ]; then
                    kill "$PID"
                    echo "Stats program stopped."
                else
                    echo "Stats program is not running."
                fi
                ;;

            3)
                if ! find_process stats1 >/dev/null; then
                    start_program stats1
                    echo "Restarting stats program..."
                else
                    echo "Stats program is already running."
                fi
                ;;

            4)
                docker stop "$BROKER"
                ;;

            5)
                docker start "$BROKER"
                ;;

            6)
                if ! find_process stats2 >/dev/null; then
                    start_program stats2
                    echo "Starting second stats program..."
                else
                    echo "Second stats program is already running."
                fi
                ;;

            0)
                stop_everything
                exit 0
                ;;

        esac
    done
}

# Program entry point.
case "${1:-}" in

    --pane)
        pane "$2"
        ;;

    *)
        if [ ! -f "$JAR" ] || [ ! -f "$WEB/index.html" ]; then
            echo "Project is not built. Run the build first."
            exit 1
        fi

        rm -f "$SIGNALS/quit"
        start_everything
        menu
        ;;

esac