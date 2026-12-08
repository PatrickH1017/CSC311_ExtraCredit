#!/bin/sh
# Mac/Linux version of run.cmd. Build first with: mvn package
# Usage: sh run.sh producer|stats|alerts|dashboard [options]
here="$(dirname "$0")"
case "$1" in
  producer)  main=edu.csc311.utdsports.producer.PlayByPlayProducer ;;
  stats)     main=edu.csc311.utdsports.stats.StatsConsumer ;;
  alerts)    main=edu.csc311.utdsports.alerts.AlertConsumer ;;
  dashboard) main=edu.csc311.utdsports.dashboard.DashboardServer ;;
  *) echo "Usage: sh run.sh producer|stats|alerts|dashboard"; exit 1 ;;
esac
shift
exec java -Dweb.dir="$here/dashboard/dist" -cp "$here/target/utdsports.jar" "$main" "$@"
