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

## Accounts

The dashboard asks people to log in. Accounts live in PostgreSQL, which `docker compose up -d` starts
next to Kafka (the `accounts-db` service, in both compose files). The data sits in a Docker volume, so it
survives `docker compose down`.

- **Where it connects.** The defaults match the compose files: `jdbc:postgresql://localhost:5432/utdsports`, user
  and password `utdsports`. This is a local development password and the port is open on this computer only.
  Change them with `-Daccounts.db.url`, `-Daccounts.db.user` and `-Daccounts.db.password`.
- **Sign up, log in, log out.** Passwords are stored as salted PBKDF2 hashes, never as text. A login is an
  HttpOnly, SameSite=Strict cookie that lasts 7 days. Only a hash of the cookie value is stored.
- **Forgot username / forgot password.** The server "sends" an email by printing it in the dashboard's console
  window, because the project has no mail server. A reset link works once and expires after 30 minutes.
  Open the link from the console, or paste it into the browser. To send real mail, write another `Mailer`
  in `accounts/Mailer.java` and pass it to `AuthService` in `DashboardServer`.
- **Favorite teams.** A star next to each team saves it to the account (table `favorite_team`). Games with a
  followed team are highlighted and listed first.
- **Profile page.** Change the email or password, or delete the account. Each asks for the password again.
- **Lockout and history.** Five wrong passwords for one name lock it for 15 minutes (`-Daccounts.lockout.minutes`;
  the demo uses 2), whether or not the name exists. A password reset unlocks it. The profile page lists the latest
  sign-in attempts.
- **Guarded feed.** `/events` answers 401 until the browser is logged in.
- **Tables.** `db/V1.sql` creates `app_user`, `session_token` and `reset_token`. Add `V2.sql` for later changes
  and it runs by itself the next time the dashboard starts.
- **Tests.** The account tests start their own temporary PostgreSQL, so they need neither Docker nor setup.
- **Reset the accounts.** `docker compose down -v` also deletes the volume (and so every account).

## Reset between runs

Stop the Java programs, then:

```powershell
docker compose -f docker-compose.cluster.yml down
```

This erases the topics. Old stats snapshots are detected and ignored automatically.
