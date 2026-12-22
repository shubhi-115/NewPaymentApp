# Deploy Payment Desk on a LAN PC

This guide is for running Payment Desk on one organization-approved PC and storing uploaded payment notes and invoices on that PC's disk. Other approved PCs on the same LAN open it in a browser.

## What the hosting PC needs

- An always-on, organization-approved Windows or macOS PC with a stable LAN IP address.
- Java 17 or newer.
- A reachable Oracle database and an application schema. Oracle can be on the hosting PC or another approved database host.
- Writable, persistent disk space for uploaded files and backups.
- IT/network approval for an inbound TCP connection to the app from the specific client IPs or subnet.

**When using the already-built WAR, the hosting PC does not need Docker, Node.js, npm, Maven, or a separately installed Tomcat.** React and embedded Tomcat are packaged in the WAR. Java and Oracle connectivity are still required. Build the WAR on a development/build PC that has the required build tools and dependencies, then transfer it to the hosting PC using an organization-approved method.

## Deployment steps

### 1. Get IT approval and reserve the PC

Before installing or opening a port, ask IT to approve this PC as an internal application host. Confirm:

- The PC may run a long-lived Java service and store the payment documents.
- The client PCs have stable source IPs or an approved source subnet.
- The host PC can have a reserved/static LAN IP, such as through a DHCP reservation.
- The host will not sleep, hibernate, or be shut down during working hours.
- The organization has an approved backup location and retention policy for the Oracle database and uploaded files.

Do not expose the app through router port forwarding or a public IP.

### 2. Build and transfer the WAR

On the development/build PC, from the repository root:

```sh
mvn -f backend/pom.xml clean package
```

The output is:

```text
backend/target/payment-tracker-0.0.1-SNAPSHOT.war
```

Copy this WAR to a permanent application folder on the hosting PC, for example:

- Windows: `C:\PaymentTracker\app\payment-tracker-0.0.1-SNAPSHOT.war`
- macOS: `/Users/Shared/PaymentTracker/app/payment-tracker-0.0.1-SNAPSHOT.war`

Do not run the app from a temporary downloads folder.

### 3. Install/check Java on the hosting PC

Ask IT to install an approved Java 17+ runtime if it is not already available. No Node or Docker installation is needed on the host for this WAR deployment.

Open PowerShell or Terminal and verify:

```sh
java --version
```

If the command is not found, Java is not installed or is not on the system PATH; ask IT to correct that before proceeding.

### 4. Prepare persistent data folders

Choose folders on a disk that will remain in place and be backed up.

Windows example:

```text
C:\PaymentTracker\data\uploads
C:\PaymentTracker\data\import-files
```

macOS example:

```text
/Users/Shared/PaymentTracker/data/uploads
/Users/Shared/PaymentTracker/data/import-files
```

Create the folders and grant write access to the Windows/service account or macOS account that will run Java. Set:

- `UPLOAD_DIR` to the `uploads` folder.
- `IMPORT_DIR` to the `import-files` folder.

The database stores file paths; it does not store the actual uploaded documents. Do not move or rename files after upload unless the corresponding database paths are migrated too.

### 5. Configure database access and application secrets

Set these variables in the hosting service's protected environment configuration. Do not put passwords in source control or share them in chat:

| Variable | What to set |
|---|---|
| `ORACLE_URL` | The Oracle JDBC URL provided by IT/database administrator. The default assumes Oracle is on the same PC and may not match your setup. |
| `ORACLE_USERNAME` | Dedicated app schema username; do not use `SYS` or `SYSTEM`. |
| `ORACLE_PASSWORD` | Password for the app schema. |
| `JWT_SECRET` | A unique, random secret of at least 32 characters. |
| `UPLOAD_DIR` | Absolute path to the persistent uploads folder. |
| `IMPORT_DIR` | Absolute path to the persistent import-files folder. |
| `SERVER_PORT` | Optional; defaults to `8080`. |
| `ADMIN_PF_NUMBER` and `ADMIN_PASSWORD` | Optional initial-admin seed; set both together only if the required admin does not already exist. |

If Oracle is on another machine, ask IT to allow database connections from the hosting PC only. Do not make Oracle port `1521` open to the whole LAN or internet.

The app updates its schema at startup. Before the first production start or an upgrade, have the database administrator take a database backup.

### 6. Start the app for an initial test

From PowerShell or Terminal, run the WAR from its permanent application folder. Example:

```sh
java -jar payment-tracker-0.0.1-SNAPSHOT.war
```

Keep the terminal open during this test and check its output for startup or Oracle connection errors. On the hosting PC, open:

```text
http://localhost:8080
```

The WAR serves both the React website and backend API, so users on the LAN do not need access to the Vite development address `localhost:5173`.

### 7. Find the host's LAN IP and request restricted firewall access

Find the hosting PC's LAN IPv4 address:

- Windows: run `ipconfig` and look for the active adapter's IPv4 address.
- macOS: open **System Settings → Network** and inspect the active connection.

Ask IT to add an inbound firewall/network rule:

- Protocol: TCP
- Destination: the hosting PC's reserved LAN IP
- Destination port: `8080` (or the configured `SERVER_PORT`)
- Source: only the approved client PC IPs or approved subnet
- Deny other sources

Do not create a rule that allows all sources. Ensure the host OS firewall and any network/VLAN firewall both enforce the intended source restriction. If client IPs change, coordinate updated DHCP reservations or firewall rules with IT.

Approved users then browse to:

```text
http://<HOST-LAN-IP>:8080
```

For example, replace `<HOST-LAN-IP>` with the reserved address assigned to the hosting PC. Test from each approved client PC, not only from the host.

### 8. Configure it to start after reboot

After the initial test succeeds, ask IT to configure Java to run at startup under a dedicated, least-privilege account (for example, a Windows service or macOS `launchd` service). The service must receive the environment variables above and have write access to the data folders. Do not store database credentials in a public script or an account's shell history.

### 9. Verify the complete workflow

From an approved client PC, test:

1. Open the LAN URL and sign in.
2. Create a test payment note and upload its file.
3. Add an invoice and upload its file.
4. Preview/download both files.
5. Restart the app and confirm the records and files are still available.
6. Confirm a non-allowlisted PC cannot reach the app.

Remove test records/files according to your organization's data policy.

## Operating and security notes

- The hosting PC must remain powered on, awake, connected to the LAN, and available. If it is offline, the app is unavailable.
- Use HTTPS on the LAN if required by organizational policy; coordinate an internal certificate/reverse proxy with IT. The default app URL is HTTP.
- Signup is currently open to anyone who can reach the app. A LAN firewall limits reachability but does not replace account approval; consider restricting signup before wider internal use.
- Do not expose port `8080` or Oracle port `1521` to the public internet. For remote access, use an organization-managed VPN rather than port forwarding.
- Back up the Oracle database and the entire `UPLOAD_DIR` together. Test restoring both. An archive is suitable as a backup copy, but do not zip or move files in the live upload folder.
- Keep the WAR, database backups, and uploaded payment documents in organization-approved locations with appropriate access controls and retention.
