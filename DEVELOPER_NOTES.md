# Payment Desk — Developer Notes

This file is a technical map of the repository, API, local setup, and deployment considerations. It contains no credentials.

## 1. Architecture

```text
Browser
  React UI
    └── /api/* ──> Spring Boot REST API
                     ├── Oracle: users, payments, invoices, file metadata
                     └── UPLOAD_DIR: uploaded payment notes and invoice files
```

In development, Vite serves React on port `5173` and proxies `/api` to Spring Boot on port `8080`. Maven builds the React app and packages it with Spring Boot as an executable WAR. Oracle and uploaded files remain external to the WAR.

### Request flow

1. The UI posts credentials to `/api/auth/login` or `/api/auth/signup`.
2. The API checks or creates an account, stores passwords as BCrypt hashes, and returns a JWT.
3. The UI sends the JWT as `Authorization: Bearer <token>` on protected requests.
4. The JWT filter loads the account on each request. Inactive users are not authenticated.
5. Services enforce team access, validate dates and fields, save database rows, and store files using generated disk names.

Team users see records for their own team. Admins can view all teams, filter by team, choose a team for new/imported payments, and manage accounts.

## 2. Repository map

- `backend/src/main/java/com/paymenttracker/auth/` — signup and login.
- `backend/src/main/java/com/paymenttracker/payment/` — payment API, services, repositories, upload handling, and Excel import.
- `backend/src/main/java/com/paymenttracker/invoice/` — invoice entity and repository.
- `backend/src/main/java/com/paymenttracker/user/` — user/team models, admin user management, and Oracle team/status migration.
- `backend/src/main/java/com/paymenttracker/security/` — JWT handling, password encoder, authorization, and CORS.
- `backend/src/main/resources/application.yml` — server, Oracle, JWT, admin-seed, and storage settings.
- `backend/src/test/` — backend unit tests.
- `frontend/src/` — React application and CSS.
- `frontend/vite.config.js` — development server and `/api` proxy.
- `postman/Payment Desk.postman_collection.json` — importable Postman requests.
- `backend/target/` and `frontend/dist/` — generated build output; do not edit by hand.
- `UPLOAD_DIR` — persistent uploaded files; do not commit or zip in place while the app uses it.
- `IMPORT_DIR` — staging area for Excel-import attachment paths.

## 3. API reference

All endpoints are under `/api`. Except for signup/login, requests require a bearer token. JSON endpoints use `Content-Type: application/json`; file operations use `multipart/form-data`.

| Method and path | Request | Purpose |
|---|---|---|
| `POST /api/auth/signup` | JSON `{ "pfNumber": "1234567", "password": "...", "team": "MBS" }` | Create an active team user. PF number is exactly seven digits; password is 8–72 characters. Signup cannot create admins. |
| `POST /api/auth/login` | JSON `{ "pfNumber": "1234567", "password": "..." }` | Sign in and receive `{ token, pfNumber, role, team }`. |
| `GET /api/payments` | Optional `?team=ALL` or `?team=RRB` | List records. Admins can filter; team users are always restricted to their team. |
| `POST /api/payments` | Multipart: `submittedDate`, `type`, `details`, `paymentNote`; optional `poNumber`; admin also supplies `team` | Create a payment note. Payment-note file is required. |
| `PUT /api/payments/{id}` | Same multipart fields as create; `paymentNote` is optional | Edit payment fields. A new file replaces the old attachment; omit it to keep the current file. Admins may also change team. |
| `POST /api/payments/import` | Multipart `workbook`; admin also supplies `team` | Import payment rows from `.xlsx`. |
| `GET /api/payments/{id}/payment-note` | Optional `?download=true` | Preview or download the payment-note file. |
| `GET /api/payments/{id}/invoices` | — | List invoices for a payment. |
| `POST /api/payments/{id}/invoices` | Multipart `invoiceNumber`, `invoiceDate`; optional `utrNumber`, `invoiceFile` | Add an invoice. |
| `PUT /api/payments/{id}/invoices/{invoiceId}` | Same multipart fields as invoice create; `invoiceFile` optional | Edit invoice fields and optionally replace its file. |
| `POST /api/payments/{id}/invoices/import` | Multipart `workbook` | Import invoice rows for one payment. |
| `GET /api/payments/{paymentId}/invoices/{invoiceId}/file` | Optional `?download=true` | Preview or download an invoice file. |
| `GET /api/admin/users` | Admin JWT | List user IDs, PF numbers, roles, teams, and active states. Password hashes are never returned. |
| `PUT /api/admin/users/{id}/password` | JSON `{ "password": "new temporary password" }` | Admin resets a password. Use 8–72 characters and share the new password securely outside the app. |
| `PUT /api/admin/users/{id}/status` | JSON `{ "active": false }` or `{ "active": true }` | Soft-deactivate/reactivate an account. Deactivation preserves payment records, invoices, and files. |

Payment, invoice, and admin user responses include `createdAt` and `updatedAt` timestamps. The UI displays them in the respective tables using the browser's local time zone. User creation sets both values together; password resets and account-status changes refresh `updatedAt`.

Payment dates must be before today. An invoice date must be on or after its payment date. Team users can edit records in their own team; admins can edit across teams. The API has no permanent user-delete endpoint. It prevents an admin from deactivating themself or the last active admin.

An admin password reset does not currently revoke already-issued JWTs; existing tokens expire according to `JWT_EXPIRATION_MS` (24 hours by default). There is no self-service password-change endpoint yet.

## 4. Database and file storage

Oracle contains:

- `APP_USERS` — PF number, BCrypt password hash, team, role, active state.
- `PAYMENT_RECORDS` — submitted date, type, details, PO number, team, creator, and payment-note file path.
- `INVOICES` — invoice number/date, UTR, payment relationship, and optional invoice-file path.

The actual files are stored separately under `UPLOAD_DIR`; Oracle stores their names and paths. Excel-import attachments must be inside `IMPORT_DIR`; successful imports copy them into `UPLOAD_DIR`.

The app currently uses `spring.jpa.hibernate.ddl-auto=update`. On startup, `TeamConstraintMigrator` updates existing Oracle team constraints, migrates older accounts to the active status, and adds audit timestamps. Old payment/invoice records are backfilled from their submitted/invoice dates; legacy user accounts receive the migration-time timestamp because their original creation times were not stored. For a production database, prefer reviewed schema migrations and a backup/restore plan over relying indefinitely on automatic schema updates.

### Should the active upload folder be zipped?

**Do not zip or move files inside the active `UPLOAD_DIR` as a space-saving shortcut.** The database refers to individual file paths, and the app expects to open those individual files. Moving them into a ZIP will break previews and downloads. PDFs and images are often already compressed, so ZIP may save little.

Recommended approach:

1. Set `UPLOAD_DIR` to a persistent data folder outside the source checkout, so repository/build folders do not grow with user uploads.
2. Back up the database and upload directory together. A ZIP archive is fine as an offline backup, but restore by extracting files back to their expected paths before starting the app.
3. To relocate existing files, stop writes and migrate the files **and** the corresponding database paths together; changing `UPLOAD_DIR` alone does not rewrite saved paths.
4. For substantial growth or multiple app instances, use object storage or a shared persistent volume and update the application to store object keys instead of local paths.

## 5. Environment variables

Defaults are defined in `backend/src/main/resources/application.yml`.

| Variable | Meaning | Default |
|---|---|---|
| `SERVER_PORT` | Spring Boot HTTP port | `8080` |
| `ORACLE_URL` | Oracle JDBC URL | `jdbc:oracle:thin:@localhost:1521/FREEPDB1` |
| `ORACLE_USERNAME` | Application schema username | `payment_app` |
| `ORACLE_PASSWORD` | Application schema password | `change_me` |
| `JWT_SECRET` | HMAC key for signing JWTs; at least 32 characters | Development placeholder; **replace for every deployment** |
| `JWT_EXPIRATION_MS` | JWT lifetime in milliseconds | `86400000` |
| `ADMIN_PF_NUMBER` | Seven-digit admin PF number to seed | Empty |
| `ADMIN_PASSWORD` | Initial admin password to seed | Empty |
| `UPLOAD_DIR` | Persistent upload location | `./uploads` |
| `IMPORT_DIR` | Excel attachment staging location | `./import-files` |
| `VITE_API_URL` | Frontend API base URL at build time | Relative `/api` |

Set both admin variables or neither. They create an admin only if that PF number is not already registered as an admin. Changing `ADMIN_PASSWORD` later does **not** change an existing stored password; use the admin reset API/UI instead.

Never use the default Oracle password or JWT placeholder in a public deployment. Keep secrets in the host’s secret manager/environment, not source control. Use absolute storage paths in production because relative paths depend on the process working directory.

## 6. Local development

Prerequisites: Java 17+, Maven 3.9+, Oracle reachable at the configured JDBC URL, and Node/npm for directly running the frontend. The Maven frontend plugin pins/downloads Node for WAR builds.

Start Oracle first. Create an application schema with the required privileges (do not connect the app as `SYS`):

```sql
CREATE USER payment_app IDENTIFIED BY "use-a-strong-password";
GRANT CREATE SESSION, CREATE TABLE, CREATE SEQUENCE TO payment_app;
ALTER USER payment_app QUOTA UNLIMITED ON USERS;
```

In a terminal, configure the backend and run it:

```sh
export ORACLE_URL='jdbc:oracle:thin:@localhost:1521/FREEPDB1'
export ORACLE_USERNAME='payment_app'
export ORACLE_PASSWORD='set-this-securely'
export JWT_SECRET="$(openssl rand -base64 48)"
export ADMIN_PF_NUMBER='1234567'
export ADMIN_PASSWORD='set-a-strong-admin-password'
export UPLOAD_DIR="$HOME/.local/share/payment-tracker/uploads"
export IMPORT_DIR="$HOME/.local/share/payment-tracker/import-files"
mkdir -p "$UPLOAD_DIR" "$IMPORT_DIR"
mvn -f backend/pom.xml spring-boot:run
```

In another terminal:

```sh
cd frontend
npm ci
npm run dev
```

Open `http://localhost:5173`. To build and test the deployable WAR from the repository root:

```sh
mvn -f backend/pom.xml clean package
java -jar backend/target/payment-tracker-0.0.1-SNAPSHOT.war
```

The frontend is then served from the backend’s origin, normally `http://localhost:8080`.

## 7. Hosting

### Recommended layout

```text
Users → HTTPS/domain → Java app (WAR) → private Oracle database
                                └────→ persistent uploaded-file storage
```

The WAR contains the built React frontend and Spring Boot API, so they can be hosted together. Oracle and uploaded files remain external to the WAR. Oracle Cloud Infrastructure (OCI) is a natural option for this Oracle-backed app, but another Java host with private Oracle connectivity also works.

### Deploying the WAR

1. **Provision the database and app host.** Use a managed Oracle database or a private Oracle database VM, plus a Linux VM or Java application host with Java 17+. Create a dedicated application schema with only the required privileges; do not connect as `SYS`. For Oracle Autonomous Database, follow Oracle’s JDBC connection and wallet/TCPS instructions.
2. **Build the deployable artifact** from the repository root:

   ```sh
   mvn -f backend/pom.xml clean package
   ```

   The result is `backend/target/payment-tracker-0.0.1-SNAPSHOT.war`. Copy it to the host. It is an executable Spring Boot WAR with embedded Tomcat:

   ```sh
   java -jar payment-tracker-0.0.1-SNAPSHOT.war
   ```

   It can alternatively be deployed to a compatible Tomcat 10.1+ server.
3. **Configure environment variables securely.** Set `ORACLE_URL`, `ORACLE_USERNAME`, `ORACLE_PASSWORD`, `JWT_SECRET`, `UPLOAD_DIR`, and `IMPORT_DIR`; set `ADMIN_PF_NUMBER` and `ADMIN_PASSWORD` together if seeding the initial admin. Use unique production secrets, provided by the cloud secret manager or a protected service configuration. Never use the development defaults or commit credentials. Use absolute paths for upload and import directories, and ensure the service account can write to them.
4. **Run it as a managed service.** Configure the host’s service manager (for example, `systemd`) to start the WAR on boot, restart it when appropriate, and send logs to the host’s logging system. Keep the Java app port (normally `8080`) private to the reverse proxy or load balancer.
5. **Configure DNS and HTTPS.** Point the domain to the host/load balancer and terminate TLS with a managed load balancer or HTTPS reverse proxy. Expose HTTPS (`443`) to users. Restrict database port `1521` to the application network; do not expose it publicly.
6. **Plan backups and recovery.** Back up the Oracle database and the upload directory together, and test restoring both. The database references individual files stored under `UPLOAD_DIR`; the WAR is not a backup of either. The app currently relies on local file paths, so run one app instance unless uploads are moved to shared/object storage and the app is adapted to use it.
7. **Restrict access before public launch.** Signup is currently available to anyone who can reach the app. Before exposing it publicly, restrict access to the intended organization (for example, with a VPN/access gateway) or add an invitation/approved-user process.

With the WAR serving the React app and API from one origin, no separate frontend host or production CORS origin is normally needed. `localhost:5173` is for development only. If hosting the frontend separately, set `VITE_API_URL` to the backend’s HTTPS `/api` URL before building and change CORS to allow only the actual frontend domain—not `*`.

### Hosting without managing a server or manually uploading a WAR

Use a managed Java application platform (PaaS) that can deploy from a Git repository, plus a managed Oracle database. The platform manages the underlying servers; you connect the repository, configure its Java/Maven build and start commands, provide environment variables through its secret settings, and deploy. You do not need to own or administer a VM or manually copy the WAR. The provider will still build and run an application artifact behind the scenes.

The current Maven project is configured to build an executable WAR. If the requirement is to avoid WAR packaging entirely, change the Maven project to produce an executable JAR or deploy a container image instead; that is a code/build configuration change, not just a hosting setting.

Before choosing a platform, verify that it:

- Supports Java 17 and can reach your Oracle database securely, including any Autonomous Database wallet/TCPS requirements.
- Provides persistent attached storage for `UPLOAD_DIR` and `IMPORT_DIR`, or plan to update the app to store uploads in object storage. Many managed platforms have ephemeral local filesystems, which would lose uploaded documents on restart or redeploy.
- Lets the app connect privately to Oracle, or otherwise supports a restricted encrypted connection. Do not make the database publicly accessible to all IP addresses.

Keep the app and UI on one origin where possible. If the platform hosts the frontend separately, configure `VITE_API_URL` and restrict CORS to that frontend’s domain. Managed platforms still run on servers behind the scenes; “no server” means the provider operates them for you.

### Separate frontend, backend, and database

Deploy these in order so each service URL is available for configuring the next one. Prefer providers in the same cloud/region to simplify secure Oracle networking.

1. **Database:** Create an Oracle managed database and a dedicated application schema. Configure the database to accept connections only from the backend’s network or fixed egress address. Record its JDBC URL and credentials in the backend provider’s secret settings. If using Autonomous Database, configure the required wallet/TCPS connection. Back up the database before the app’s startup schema update.
2. **Backend:** Create a managed Java 17 service from the repository. Set the build command to `mvn -f backend/pom.xml clean package` and the start command to `java -jar backend/target/payment-tracker-0.0.1-SNAPSHOT.war`. The platform builds the WAR from source; no local server or manual artifact upload is required. Set `ORACLE_URL`, `ORACLE_USERNAME`, `ORACLE_PASSWORD`, `JWT_SECRET`, `UPLOAD_DIR`, and `IMPORT_DIR`; set both `ADMIN_PF_NUMBER` and `ADMIN_PASSWORD` only if seeding the initial admin. Use persistent storage for the upload/import directories. If the provider offers only ephemeral disk, move uploads to object storage and update the app before relying on it in production. Note the backend’s HTTPS URL.
3. **Frontend:** Create a static-site deployment from the same Git repository, with the `frontend` directory as its root, `npm ci && npm run build` as its build command, and `dist` as its publish directory. Set the build-time variable `VITE_API_URL` to the backend URL followed by `/api`, for example `https://api.example.com/api`. The actual URL must be the one assigned by your backend host.
4. **Allow the frontend origin:** The current backend CORS setting allows only `http://localhost:5173`. Before the separate frontend can call the hosted API, update `SecurityConfig` to allow the exact production frontend origin (for example, `https://app.example.com`), then rebuild and redeploy the backend. Do not allow every origin. Rebuild the frontend after changing `VITE_API_URL`.
5. **Domains and verification:** Add custom domains/DNS and HTTPS at each host if desired. Confirm the browser can load the frontend and call the API without CORS errors. Test login/signup, payments, invoice uploads/downloads, and Excel import. Verify uploaded files still exist after a backend redeploy.

This split hosting arrangement is more configurable but requires cross-service networking, a production CORS origin, and durable file storage. If you do not need independent frontend releases, serving the React frontend from the backend app is simpler and avoids the separate frontend CORS configuration.

### Hosting on a personal PC

For a small team, the app can run on one always-on PC and use that PC's disk for uploaded files. Build/run the executable WAR so the same Spring Boot process serves both React and the API; users should not use the Vite development server for normal access.

On macOS, create persistent data folders and configure the backend to use them:

```sh
mkdir -p "$HOME/Library/Application Support/PaymentTracker/uploads"
mkdir -p "$HOME/Library/Application Support/PaymentTracker/import-files"
export UPLOAD_DIR="$HOME/Library/Application Support/PaymentTracker/uploads"
export IMPORT_DIR="$HOME/Library/Application Support/PaymentTracker/import-files"
java -jar backend/target/payment-tracker-0.0.1-SNAPSHOT.war
```

Configure the Oracle connection and JWT/admin secrets using the environment-variable instructions above. Oracle must be running on the PC or reachable by it. The app defaults to port `8080`; users on the same trusted Wi-Fi/LAN can open `http://<PC-LAN-IP>:8080`. Find the PC's LAN IP in the operating system's network settings, and allow inbound access only from the trusted local network. The PC must stay powered on, awake, and connected for others to use the app.

For access while away from that LAN, prefer a private VPN such as an organization-managed VPN or a properly restricted device VPN. Avoid router port forwarding or exposing the app directly to the public internet: signup is open, and production HTTPS/access controls must be addressed before public exposure. Never expose Oracle port `1521` publicly. Back up the Oracle database and both data folders together; restoring only the database or only the files can break attachment access.

## 8. Postman

Import `postman/Payment Desk.postman_collection.json` using **Postman → Import → Files**. Configure its collection variables for the backend URL, admin password, a unique seven-digit signup PF number, signup password, and team. Run the login request before protected API calls. Requests that create accounts/payments/invoices write persistent data. Excel attachment references must resolve on the backend host under `IMPORT_DIR`.
