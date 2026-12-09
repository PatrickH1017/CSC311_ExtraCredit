# UTDSports: Up To Date Sports

Real-Time Event Streaming with Java and Apache Kafka, for CSC311 Advanced Programming. A simulated football
telemetry feed: one Java producer, two independent Java consumers (live stats and big-play alerts), and a
React dashboard served by Java.

There are two ways to start it:

- **[Download and run](#download-and-run):** a ready-made zip, nothing to build.
- **[Build it yourself](#build-it-yourself):** from this source code.

Both need **Docker Desktop** and **Java 21 or newer**, and internet access the first time.

## Setup (once per computer)

Install Java 21 or newer. This command shows the version you have:

```
java -version
```

Then install Docker Desktop. On a Mac, use the Docker Desktop installer from docker.com.

On Windows, Docker needs WSL first. In PowerShell opened **as Administrator**:

```powershell
wsl --install --no-distribution
```

Restart the computer, then:

```powershell
winget install -e --id Docker.DockerDesktop
```

Open Docker Desktop once and wait until it says it is running.

## Download and run

1. From [Releases](https://github.com/PatrickH1017/CSC311_ExtraCredit/releases), download
   `UTDSports-ready-to-run.zip`. Do not pick "Source code", which has no built program in it.
2. Extract the whole zip (on Windows: right-click it, then **Extract All**). It does not run from inside the zip.
3. Start Docker Desktop and wait until it says it is running.
4. Start the demo, as below for your computer.

### Windows

Double-click `demo.cmd` in the extracted folder. If Windows warns that the file came from the internet, choose
to run it anyway (**More info**, then **Run anyway**). It needs Windows Terminal, which Windows 11 includes.

It starts three brokers and the programs in one Windows Terminal window and opens the dashboard. Keys in the top
pane start the game, crash and restart the stats program, stop and start a broker, add a second stats program,
and shut everything down (press 0 twice). Each key shows the command it runs.

### Mac

Open Terminal, go to the extracted folder (type `cd `, drag the folder onto the window, press Enter), then run:

```bash
bash demo.sh
```

It opens the dashboard and a Terminal window for each program. Go back to the window where you typed the
command and press 1 to start the game, 2 and 3 to stop and restart the stats program, 4 and 5 to stop and start
a broker, 6 to add a second stats program, and 0 to shut down. After 0, close the other Terminal windows.

### Logging in

Choose **Create an account** on the login page. The demo scripts also create a demo account; its name and
password are set near the top of `demo.ps1` and `demo.sh`.

### If it does not start

- **The first start is slow.** Kafka and PostgreSQL are downloaded once. This can take several minutes, and the
  window may look stuck while it does.
- **"Not built" message.** You probably downloaded "Source code". Get `UTDSports-ready-to-run.zip`, or build it
  yourself.
- **Port already in use.** Ports 5432, 8080, 9092, 9094 and 9096 must be free. A PostgreSQL already installed on
  the computer uses 5432, so stop it first.

## Build it yourself

Besides Docker Desktop and Java, you need Node.js (to build the dashboard) and Maven or IntelliJ IDEA.

On Windows, from the project folder:

```powershell
.\build.cmd
```

On a Mac, from the project folder:

```bash
cd dashboard
npm install
npm run build
cd ..
mvn clean package
```

Without Maven installed, open the project in IntelliJ IDEA and run the Maven **package** goal in place of the
last line.

Then start the demo the same way as above: `demo.cmd` on Windows, `bash demo.sh` on a Mac.

### By hand

Start Kafka with three brokers, then wait about 20 seconds:

```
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

On a Mac, use `sh run.sh` in place of `.\run.cmd`, for example `sh run.sh dashboard`.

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
