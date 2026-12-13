# CodeRed

CodeRed is a modular Java 17 emergency room management system for a second-year college project. It combines patient registration, triage prioritization, doctor assignment, bed allocation, admission/discharge workflows, JDBC persistence, analytics, and CSV reporting in a console-based application.

## Features
- Patient registration, search, severity/status filters, and patient detail views
- Patient details with the full admission history, active and discharged
- Priority-ordered triage queue with elapsed waiting times and critical-case alerts
- Doctor directory with availability and active workload
- Bed inventory with department/status filters and occupancy summary
- Numbered, confirmed admission and discharge flows with duplicate-assignment guards
- Persistent admission/discharge audit log (`codered_audit_log`)
- Dashboard, severity distribution, waiting-time and bed-occupancy analytics
- MySQL + JDBC persistence through a shared connection with explicit fallback reporting
- Stream-based hospital analytics and CSV export
- Monochrome console interface with ANSI formatting where supported and plain-text fallback

## Project structure
- `src/main/java/com/codered/app` – application entry point and menu flow
- `src/main/java/com/codered/model` – domain models
- `src/main/java/com/codered/enums` – enums for emergency severity and statuses
- `src/main/java/com/codered/repository` – JDBC repositories + schema init
- `src/main/java/com/codered/service` – business logic and queue management
- `src/main/java/com/codered/analytics` – platform analytics and reports
- `src/main/java/com/codered/ui` – console interface
- `src/main/java/com/codered/util` – DB configuration and helper logic

## Run the app
```bash
mvn clean compile
mvn exec:java
```

If `exec-maven-plugin` is not configured, use:
```bash
mvn clean package
java -cp target/classes:target/dependency/* com.codered.app.CodeRedApp
```

## Tests
```bash
mvn test
```
The suite runs triage ordering, bed allocation and release, admission/discharge guards, a full console session against an in-memory connection, and the grayscale theme rules. It does not need a MySQL server.

## CSV export
Menu option 9 writes an analytics summary to `reports/codered_summary.csv` by default (any path can be typed instead). The `reports/` folder is git-ignored so exports never show up as changes.

## Database requirement
The project uses MySQL Connector/J 8.4.0 with JDBC and defaults to `jdbc:mysql://localhost:3306/codered_db` as the `root` user. The password is not stored in the repository. Set `DB_PASSWORD` or create the ignored local file `config/db.properties`:

```properties
db.url=jdbc:mysql://localhost:3306/codered_db?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC
db.username=root
db.password=<your MySQL password>
```

`DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` environment variables override local and classpath properties. Keep the local file private; `.gitignore` excludes it. The app does not clear or reseed non-empty patient, doctor, or bed tables. It creates missing tables if needed.

In PowerShell, provide the password without saving it in source control, verify the live connection, then launch the app:
```powershell
$env:DB_PASSWORD = Read-Host "MySQL password"
mvn -q -DskipTests compile
mvn -q -Dexec.mainClass=com.codered.app.DatabaseConnectionTest -Dexec.args=--check exec:java
mvn exec:java
```

The application reports the database status once at startup, reuses one JDBC connection during that run, and closes it on exit. If the connection fails, the warning makes clear that the in-memory fallback will not persist data.

## Console theme
The terminal UI uses black, white, and grayscale only, with inverse menu focus and severity labels distinguished by text and emphasis. It uses ANSI formatting when supported; set `NO_COLOR=1` or `CODERED_NO_COLOR=1` for plain-text mode.

## Viva notes
This project emphasizes real Java concepts: OOP, collections, custom comparators, multithreading, synchronization, JDBC, exception handling, and analytics.
