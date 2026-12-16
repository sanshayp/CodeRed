# CodeRed — Emergency Room Management System

CodeRed is a modular **Java 17** console-based emergency room management system backed by **MySQL + JDBC** (with an automatic in-memory fallback). It manages patient registration, acuity-based triage queuing, doctor assignment, bed allocation, transactional admission/discharge workflows, audit logging, stream-based analytics, and CSV reporting.

---

## 1. Overview

### Tech Stack
- **Language:** Java 17 (`maven.compiler.source/target = 17`)
- **Build & Execution:** Apache Maven (`pom.xml`, `exec-maven-plugin` 3.4.1)
- **Database:** MySQL via JDBC (`com.mysql:mysql-connector-j:8.4.0` in `pom.xml`, plus `lib/mysql-connector-j-26.10.0.jar`)
- **Testing:** JUnit Jupiter `5.10.2` (`maven-surefire-plugin` 3.2.5)

### Core Capabilities
- **Patient Registry:** Register patients, search by ID/name/contact/symptoms, filter by severity (`CRITICAL`, `URGENT`, `NORMAL`) and care status, and inspect full patient details.
- **Priority Triage Queue:** Orders waiting patients by emergency priority rank (`CRITICAL` → `URGENT` → `NORMAL`), then arrival timestamp, then arrival sequence.
- **Doctor & Bed Resource Management:** Track doctor availability/active workload and bed occupancy across departments (`Emergency Ward`, `ICU`, `Observation`, etc.).
- **Transactional Admission & Discharge:** Atomic DB transactions (`inTransaction`) with duplicate-assignment guards, bed state transitions (`AVAILABLE` → `OCCUPIED` → `CLEANING` → `AVAILABLE`), and persistent audit logging (`codered_audit_log`).
- **Analytics & CSV Export:** Real-time severity breakdown, average waiting time, bed occupancy rate, and CSV report export (`HospitalAnalytics`).
- **Resilient Persistence:** Connects to MySQL at startup, reuses a shared JDBC connection via a dynamic proxy, and falls back to in-memory lists with an explicit warning if MySQL is unreachable.

---

## 2. Architecture

CodeRed follows a layered architecture separating presentation, business logic, persistence, and domain models:

```text
+-------------------------------------------------------------------+
|                        Entry & UI Layer                           |
|  CodeRedApp  -->  ConsoleMenu  -->  ConsoleUI (76-col ANSI/Plain) |
+-------------------------------------------------------------------+
                                |
                                v
+-------------------------------------------------------------------+
|                         Service Layer                             |
|  HospitalService  <-->  TriageManager (PriorityQueue)             |
|                   <-->  BedManager (synchronized / wait / notify) |
|                   <-->  HospitalAnalytics (Streams + CSV export)  |
+-------------------------------------------------------------------+
                                |
                                v
+-------------------------------------------------------------------+
|                       Repository Layer                            |
|  DatabaseInitializer                                              |
|  PatientRepository | DoctorRepository | BedRepository             |
|  AdmissionRepository | AuditLogRepository                         |
+-------------------------------------------------------------------+
                                |
                                v
+-------------------------------------------------------------------+
|                     Infrastructure / Util                         |
|  DatabaseConnectionManager (Shared JDBC Proxy + Transactions)     |
|  DatabaseConfig (Env Vars > config/db.properties > classpath)     |
+-------------------------------------------------------------------+
```

### Project Structure
| Package / Path | Responsibility | Key Files |
|---|---|---|
| `com.codered.app` | Application entry point & DB diagnostics | `CodeRedApp.java`, `DatabaseConnectionTest.java` |
| `com.codered.ui` | Interactive console menus & monochrome renderer | `ConsoleMenu.java`, `ConsoleUI.java` |
| `com.codered.service` | Core workflows, triage queue, bed synchronization | `HospitalService.java`, `TriageManager.java`, `BedManager.java` |
| `com.codered.repository` | Schema DDL & JDBC CRUD with in-memory fallback | `DatabaseInitializer.java`, `PatientRepository.java`, `DoctorRepository.java`, `BedRepository.java`, `AdmissionRepository.java`, `AuditLogRepository.java` |
| `com.codered.model` | Domain entities | `Patient.java`, `Doctor.java`, `Bed.java`, `Admission.java`, `AuditLogEntry.java`, `Department.java`, `MedicalRecord.java`, `TriageRecord.java` |
| `com.codered.enums` | Domain enumerations | `EmergencyLevel.java`, `BedStatus.java`, `Gender.java` |
| `com.codered.analytics` | Stream-based metrics & CSV export | `HospitalAnalytics.java` |
| `com.codered.exception` | Domain & resource exceptions | `BedUnavailableException.java`, `DoctorUnavailableException.java`, `ResourceNotFoundException.java` |
| `com.codered.util` | Configuration loading & JDBC connection lifecycle | `DatabaseConfig.java`, `DatabaseConnectionManager.java` |
| `src/main/resources` | Default classpath DB configuration | `application.properties` |
| `src/test/java/com/codered` | Unit & service tests (JUnit 5) | `BedManagerTest.java`, `ConsoleMenuTest.java`, `ConsoleUIThemeTest.java`, `HospitalAnalyticsTest.java`, `HospitalServiceTest.java`, `TriageManagerTest.java` |

### Persistence, Transactions & Fallback
1. **Configuration Precedence (`DatabaseConfig`):**
   - Environment variables: `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` (highest priority)
   - Local file: `config/db.properties` (git-ignored)
   - Classpath resource: `src/main/resources/application.properties`
   - Built-in defaults: `jdbc:mysql://localhost:3306/mydb?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC`, user `root`, empty password
2. **Shared Connection Proxy (`DatabaseConnectionManager`):**
   - Opens one physical `Connection` on first `getConnection()` call and wraps it in a `java.lang.reflect.Proxy` that ignores `close()` calls from `try-with-resources` blocks in repositories.
   - `HospitalService.close()` closes the underlying physical connection when the session exits.
   - `inTransaction(TransactionWork<T>)` disables auto-commit, commits on success, rolls back on `SQLException`/`RuntimeException`/`InterruptedException`, and restores auto-commit.
   - If driver loading or `DriverManager.getConnection(...)` fails, `getConnection()` logs a one-time `DATABASE: WARNING: ...` message and returns `null`, causing every repository to use its internal `inMemory*` list.
3. **Schema Initialization & Seeding:**
   - `DatabaseInitializer.initialize()` runs `CREATE TABLE IF NOT EXISTS` for `patients`, `doctors`, `beds`, `admissions`, `medical_records`, `triage_records`, `departments`, and `codered_audit_log`.
   - `HospitalService.seedInitialData()` inserts 3 default doctors (`D-101`..`D-103`) and 4 default beds (`B-201`..`B-204`) **only if** `doctors` / `beds` are empty.

---

## 3. UI Design (`ConsoleUI` & `ConsoleMenu`)

The terminal UI is built for readability in both modern ANSI terminals and plain-text consoles:

- **Dark Charcoal / Cyan / Red / Green / Gray 24-bit ANSI Theme:**
  - `#111827` (`BG_CHARCOAL`): Panel & KPI card background.
  - `#22D3EE` (`CYAN` / `CYAN_BOLD`): Headings, box borders, navigation keys (`[1]`–`[0]`), and prompts.
  - `#EF4444` (`RED_BOLD`): Critical alerts (`[ 9 ]`, `!! IMMEDIATE`, `!!! CRITICAL !!!`, `[OCCUPIED]`, `[BUSY]`, errors/warnings).
  - `#22C55E` (`GREEN_BOLD`): Connected DB badge, available beds/doctors, `[AVAILABLE]`, and success messages.
  - `#A1A1AA` (`GRAY`): Secondary labels, card borders, `NORMAL` severity, and dividers.
  - **Plain-Text Fallback:** Automatically disables ANSI escape codes when `NO_COLOR` or `CODERED_NO_COLOR` is set (or when `System.console() == null` without explicit terminal env vars).
- **Layout & Components:**
  - `dashboardBanner(...)`: 76-column double-line header (`CODERED // EMERGENCY OPERATIONS` + `DB: CONNECTED (MySQL)` / `DB: IN-MEMORY`).
  - `kpiCards(...)`: 4 side-by-side KPI cards (`WAITING`, `CRITICAL`, `BEDS FREE`, `DOCTORS FREE`) with `blockBar(...)` (`█`/`░`) utilization gauges.
  - `commandGrid(...)`: 3-column command menu (`OPERATIONS`, `RESOURCES`, `SYSTEM`) supporting `0`–`9` or `admit <patientId>` quick admission.
  - Text-based status indicators: `!!! CRITICAL !!!`, `! URGENT !`, `NORMAL`, `[OCCUPIED]`, `[CLEANING]`, `[AVAILABLE]`.
- **Main Menu (`ConsoleMenu`):**
  - `1` — Patient registry / search (view all, search, filter by severity/status, details, register)
  - `2` — Priority queue (ordered waiting patients + critical alerts)
  - `3` — Doctors and workload (all / available / busy / search)
  - `4` — Beds and occupancy (all / available / occupied / department filter)
  - `5` — Admit patient (select waiting patient, available doctor, available bed, confirm)
  - `6` — Discharge patient (select active admission, confirm, release bed & doctor)
  - `7` — Analytics (patient totals, severity distribution, avg wait time, bed occupancy)
  - `8` — Admission / discharge audit log (`codered_audit_log`)
  - `9` — Export CSV report
  - `0` — Exit

---

## 4. Sample Output

### Database Connectivity Check (`DatabaseConnectionTest --check`)
```text
DATABASE: CONNECTED to MySQL database 'mydb' as user 'root'.
Verified database 'mydb' on MySQL.
Session: database=mydb, account=root@localhost
Verified UPDATE privileges on patients, doctors, beds, and admissions (no rows changed).
admissions: 32 row(s)
beds: 12 row(s)
codered_audit_log: 0 row(s)
doctors: 23 row(s)
patients: 43 row(s)
...
```

### Application Startup Dashboard & Menu (`CodeRedApp`)
```text
DATABASE: CONNECTED to MySQL database 'mydb' as user 'root'.

============================================================================
                       CODERED | EMERGENCY MANAGEMENT
                         LIVE OPERATIONS DASHBOARD
                    Emergency care | Triage | Resources
============================================================================

CURRENT STATUS
+------------------+-------+-------------------+-------+
| Metric           | Value | Metric            | Value |
+------------------+-------+-------------------+-------+
| Patients waiting | 31    | Active admissions | 12    |
| Critical alerts  | 10    | Available doctors | 3     |
| Available beds   | 0     | Total beds        | 12    |
+------------------+-------+-------------------+-------+
[!] WARNING: 10 critical patient(s) require immediate attention.

MAIN MENU
------------------------
 > PATIENTS   1. Patient registry / search 
   TRIAGE     2. Priority queue
   RESOURCES  3. Doctors and workload
              4. Beds and occupancy
   CARE       5. Admit patient
              6. Discharge patient
   INSIGHTS   7. Analytics
              8. Admission / discharge audit log
              9. Export CSV report
   SYSTEM     0. Exit
------------------------
Select an option:
```

### Triage Queue Output (Option `2`)
```text
============================================================================
                       CODERED | EMERGENCY MANAGEMENT
                                TRIAGE QUEUE
          Highest acuity first; equal severity ordered by arrival
============================================================================
[!] WARNING: CRITICAL CASES IN QUEUE - prioritize immediate assessment.

WAITING PATIENTS
+----------+----------------+-----------------+-----------------+----------+
| Priority | Patient ID     | Name            | Severity        | Waiting  |
+----------+----------------+-----------------+-----------------+----------+
| 1        | P-MODULE-15    | Module Sampl... | !!! CRITICAL... | 126h 14m |
| 1        | P-001          | Arjun Sharma    | !!! CRITICAL... | 125h 59m |
| 2        | P-004          | Sneha Pillai    | ! URGENT !      | 125h 59m |
| 3        | P-007          | Rahul Gupta     | NORMAL          | 125h 59m |
+----------+----------------+-----------------+-----------------+----------+
```

---

## 5. Configuration, Build, Run & Testing

### Configure MySQL Credentials
Edit `src/main/resources/application.properties` (or create `config/db.properties`), or set environment variables in PowerShell:
```powershell
$env:DB_URL = "jdbc:mysql://localhost:3306/mydb?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
$env:DB_USERNAME = "root"
$env:DB_PASSWORD = "your_password"
```

### Build & Run
Using **Maven**:
```powershell
mvn clean compile
mvn -q exec:java -Dexec.mainClass="com.codered.app.DatabaseConnectionTest" -Dexec.args="--check"
mvn exec:java
```

Using **Java directly** (Windows PowerShell — include `lib/*` for the MySQL JDBC driver):
```powershell
java -cp "target/classes;lib/*" com.codered.app.DatabaseConnectionTest --check
java -cp "target/classes;lib/*" com.codered.app.CodeRedApp
```

Plain-text mode (disables ANSI escape codes):
```powershell
$env:NO_COLOR = "1"
mvn exec:java
```

### Run Tests
```powershell
mvn test
```
Current test suite (`9` tests across `6` test classes, all passing):
- `BedManagerTest` (1 test)
- `ConsoleMenuTest` (2 tests)
- `ConsoleUIThemeTest` (2 tests)
- `HospitalAnalyticsTest` (1 test)
- `HospitalServiceTest` (1 test)
- `TriageManagerTest` (2 tests)

---

## 6. AI & Developer Reference

This section summarizes the key contracts, invariants, and schema details so an AI assistant or developer can work on the codebase safely without re-discovering everything.

### Key Entry Points & Service API
- **Main CLI:** `com.codered.app.CodeRedApp.main(String[])` → instantiates `ConsoleMenu` → `HospitalService()`.
- **DB Diagnostic CLI:** `com.codered.app.DatabaseConnectionTest.main(String[])` accepts `--check` (table row counts + update privilege check) or `--dump` (prints all table rows).
- **`HospitalService` public operations:**
  - `registerPatient(name, age, gender, contact, symptoms, emergencyLevel)` → generates `P-<nextNumericId>`, saves to `patients`, enqueues in `TriageManager`.
  - `addDoctor(doctorId, name, specialization)` / `addBed(bedId, departmentName)`.
  - `getPatients()`, `getDoctors()`, `getBeds()`, `getTriageQueue()`, `getActiveAdmissions()`, `getAuditLog()`, `getAnalytics()`, `exportAnalytics(Path)`.
  - `admitPatient(patientId, doctorId, bedId)` (synchronized + `inTransaction`) → validates patient not already admitted, doctor available and not in active admissions, bed available and not in active admissions → updates `beds`, `doctors`, `patients`, inserts `admissions` (`ADM-<nextNumericId>`), records `ADMISSION` in `codered_audit_log`.
  - `dischargePatient(patientId)` (synchronized + `inTransaction`) → finds active admission, frees doctor (if no other active admissions), calls `bedManager.releaseBed(bedId)` (`CLEANING` → `500ms` wait → `AVAILABLE`), updates `beds`, `admissions` (`active=false`, `discharged_at=now`), `patients` (`admitted=false`, `doctor_id=null`), records `DISCHARGE` in `codered_audit_log`.

### Database Schema (`DatabaseInitializer`)
- `patients`: `patient_id` (PK), `name`, `age`, `gender`, `contact`, `symptoms`, `emergency_level`, `arrival_time` (BIGINT millis), `admitted` (BOOLEAN), `doctor_id`
- `doctors`: `doctor_id` (PK), `name`, `specialization`, `available` (BOOLEAN)
- `beds`: `bed_id` (PK), `department_name`, `status` (`AVAILABLE`/`OCCUPIED`/`CLEANING`), `patient_id`
- `admissions`: `admission_id` (PK), `patient_id`, `doctor_id`, `bed_id`, `emergency_level`, `admitted_at` (TIMESTAMP), `discharged_at` (TIMESTAMP NULL), `active` (BOOLEAN)
- `codered_audit_log`: `id` (AUTO_INCREMENT PK), `action`, `patient_id`, `patient_name`, `doctor_id`, `bed_id`, `occurred_at` (TIMESTAMP)
- Additional initialized tables: `medical_records`, `triage_records`, `departments`

### Important Invariants & Gotchas for AI Edits
1. **Never close the shared `Connection` inside repositories directly** outside `try-with-resources`: `DatabaseConnectionManager` returns a `Proxy` where `close()` is a no-op; only `DatabaseConnectionManager.close()` closes the physical connection.
2. **Preserve in-memory fallback:** Every repository method checks `if (connection == null)` and falls back to its `inMemory*` collection so unit tests (`HospitalServiceTest`, `ConsoleMenuTest`) run without a live MySQL instance.
3. **Classpath when running `java`:** Always include `lib/*` (or use `mvn exec:java`). Running `java -cp target/classes ...` alone will fail to load `com.mysql.cj.jdbc.Driver` and silently fall back to empty in-memory storage.
4. **Enum compatibility:** `PatientRepository`, `BedRepository`, and `AdmissionRepository` use `Enum.valueOf(...)` for `Gender`, `EmergencyLevel`, and `BedStatus`. Any DB seed rows must use valid enum names (`MALE`/`FEMALE`/`OTHER`, `CRITICAL`/`URGENT`/`NORMAL`, `AVAILABLE`/`OCCUPIED`/`CLEANING`).
5. **Bed state sync:** `HospitalService` loads beds into `BedManager` at startup and updates `BedManager` on `addBed`, `admitPatient`, and `dischargePatient`. `getBeds()` also reconciles `OCCUPIED` state from `getActiveAdmissions()`.
