# Payment Desk

Payment Desk is a team-based payment register for IBS, MBS, IMPS, UPI, CBDC, and RRB. The React frontend and Spring Boot Java API are packaged together in a WAR. The Oracle JDBC driver and backend application dependencies are embedded in the WAR; the Oracle database itself and uploaded files are external persistent data and must be backed up separately.

For a concise fresh-computer install and run guide, see [SETUP.md](SETUP.md).
For the API map, environment variables, storage/backup guidance, and hosting notes, see [DEVELOPER_NOTES.md](DEVELOPER_NOTES.md).

The app supports `.xlsx` bulk imports for payment notes and for invoices opened under a selected payment note. Local attachment paths must resolve inside the backend's configured `IMPORT_DIR`; see the setup guide for the workbook headers and examples.

## Build the WAR

Requirements to build: Java 17+, Maven 3.9+, and internet access for the first dependency download. Maven automatically downloads a pinned Node.js runtime for the frontend build, installs its locked npm dependencies, builds the React app, and copies it into the WAR.

From the project root:

```sh
cd backend
mvn clean package
```

The artifact is:

```text
backend/target/payment-tracker-0.0.1-SNAPSHOT.war
```

## Run the WAR directly

The WAR is executable and includes its embedded Tomcat server. On a machine with Java 17+, copy the WAR there and configure access to an Oracle database:

```sh
export ORACLE_URL='jdbc:oracle:thin:@db-host:1521/FREEPDB1'
export ORACLE_USERNAME='payment_app'
export ORACLE_PASSWORD='your-database-password'
export JWT_SECRET='a-random-secret-of-at-least-32-characters'
export ADMIN_PF_NUMBER='1234567'
export ADMIN_PASSWORD='a-strong-admin-password'
export UPLOAD_DIR='/var/lib/payment-tracker/uploads'
java -jar payment-tracker-0.0.1-SNAPSHOT.war
```

Open `http://localhost:8080`. The Oracle database must be reachable from the host running the app. On startup, Hibernate creates/updates application tables. The configured admin account is created if it does not already exist. Admin and team-user PF numbers must contain exactly seven digits. To provision an admin, set `ADMIN_PF_NUMBER` to the admin's seven-digit PF number and `ADMIN_PASSWORD` before starting the app. Sign in with those values through the normal login page; admin role is granted by server configuration, never by public signup. Admins can view all teams, filter by team/type, and search payment and invoice fields. Team-user signup creates regular users only. Keep credentials outside source control and use a durable, backed-up directory for `UPLOAD_DIR`.

Submitted dates must be earlier than today. PF numbers must contain exactly seven ASCII digits; non-numeric characters are discarded while typing and rejected by the API. Invoice dates must be the same as or later than the payment's submitted date. Invoice attachments are optional; uploaded PDFs and images are saved under `UPLOAD_DIR`.

When upgrading an existing database from username login, update each existing `APP_USERS.USERNAME` to that person's unique seven-digit PF number before they sign in again. Password hashes, teams, and payment records are retained. The physical column name `USERNAME` remains for compatibility; the application now treats its value as the PF number.

## Deploy to a local Tomcat server

Use Tomcat 10.1 or later and Java 17+. Configure the environment variables above for the Tomcat service account (Tomcat must be able to reach Oracle and write to `UPLOAD_DIR`), then copy the WAR into Tomcat's `webapps` directory. Start/restart Tomcat. The application is normally available at:

```text
http://localhost:8080/payment-tracker-0.0.1-SNAPSHOT/
```

If you rename the WAR to `ROOT.war`, Tomcat deploys it at `/`. Use HTTPS for any network-accessible deployment.

## Oracle database setup

The Oracle JDBC driver is included in the WAR, but Oracle Database is not. Create a schema user in your Oracle PDB and grant the required privileges:

```sql
CREATE USER payment_app IDENTIFIED BY "use-a-strong-password";
GRANT CREATE SESSION, CREATE TABLE, CREATE SEQUENCE TO payment_app;
ALTER USER payment_app QUOTA UNLIMITED ON USERS;
```

Use the PDB's service name in `ORACLE_URL`, for example `jdbc:oracle:thin:@localhost:1521/FREEPDB1`.

## Local frontend development

Run the backend on port 8080, then in another terminal:

```sh
cd frontend
npm ci
npm run dev
```

Open http://localhost:5173. Vite proxies `/api` requests to the local backend.

## Persistence and backup

Oracle holds users, payment entries, and invoices. Uploaded payment-note and invoice files live under `UPLOAD_DIR`; they are not stored inside Oracle or in the WAR. Back up the Oracle database and upload directory together. Replacing the WAR should not replace either data store.
