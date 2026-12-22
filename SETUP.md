# Payment Desk setup (Windows)

Use Windows 10/11 with PowerShell. These steps install the tools, start Oracle, and run the website. Use one PowerShell window for Oracle/backend and a second for the frontend.

## 1. Install tools

Open PowerShell and install Java 17, Docker Desktop, Maven, Node.js (npm included), and Git:

```powershell
winget install --id EclipseAdoptium.Temurin.17.JDK --exact
winget install --id Docker.DockerDesktop --exact
winget install --id Apache.Maven --exact
winget install --id OpenJS.NodeJS.LTS --exact
winget install --id Git.Git --exact
```

Accept installer prompts. Restart Windows if requested, then open Docker Desktop and wait for it to finish starting. Open a new PowerShell window and check:

```powershell
java -version
mvn -version
node -v
npm -v
docker --version
```

If `winget` is unavailable, install from the official pages: [Java 17](https://adoptium.net/temurin/releases/?version=17), [Docker Desktop](https://www.docker.com/products/docker-desktop/), [Maven](https://maven.apache.org/download.cgi), [Node.js LTS](https://nodejs.org/en/download/), and [Git](https://git-scm.com/downloads).

## 2. Download the project

```powershell
Set-Location $HOME
git clone https://github.com/shubhi-115/NewPaymentApp.git
Set-Location "$HOME\NewPaymentApp"
```

Sign in to GitHub first if repository access is requested.

## 3. Start Oracle and enter the shared local password

In this PowerShell window, enter the local test password at the hidden prompt. Use the same value for Oracle `SYS`/`SYSTEM`, the `payment_app` database account, and the website admin. The password is not written into project files.

```powershell
$securePassword = Read-Host "Enter local test password" -AsSecureString
$env:APP_PASSWORD = [System.Net.NetworkCredential]::new("", $securePassword).Password

docker run -d --name payment-oracle --restart unless-stopped `
  -p 1521:1521 `
  -e "ORACLE_PASSWORD=$env:APP_PASSWORD" `
  -e APP_USER=payment_app `
  -e "APP_USER_PASSWORD=$env:APP_PASSWORD" `
  -v payment-oracle-data:/opt/oracle/oradata `
  gvenzl/oracle-free:latest
```

Wait for Oracle's ready message:

```powershell
docker logs -f payment-oracle
```

Press **Ctrl+C** after the ready message; Oracle keeps running. Database service: `localhost:1521/FREEPDB1`.

If you already have an Oracle container, do **not** run `docker run` again. Check its name with `docker ps -a`, then start it, for example:

```powershell
docker start oracle-xe
```

Docker environment values do not change passwords in an already-initialized database. Use the actual database password for an existing container. Do not remove the container or volume to troubleshoot.

## 4. Start the backend

Use the **same PowerShell window** as step 3 so `$env:APP_PASSWORD` remains set:

```powershell
$env:ORACLE_URL = "jdbc:oracle:thin:@localhost:1521/FREEPDB1"
$env:ORACLE_USERNAME = "payment_app"
$env:ORACLE_PASSWORD = $env:APP_PASSWORD
$env:JWT_SECRET = "replace-with-a-random-secret-at-least-32-characters"
$env:ADMIN_PF_NUMBER = "1234567"
$env:ADMIN_PASSWORD = $env:APP_PASSWORD
$env:UPLOAD_DIR = ".\uploads"
$env:IMPORT_DIR = ".\import-files"
Set-Location "$HOME\NewPaymentApp\backend"
mvn spring-boot:run
```

For a new database, the admin login is PF **1234567** and the password entered in step 3. Wait for `Started PaymentTrackerApplication`; keep this window running.

On an existing Oracle database, the backend updates team check constraints at startup so the supported teams, including RRB, can be used for signup and payment notes.

## 5. Start the frontend

Open a **second PowerShell window**:

```powershell
Set-Location "$HOME\NewPaymentApp\frontend"
npm ci
npm run dev
```

Open **http://localhost:5173**. The frontend proxies API calls to the backend on port `8080`. Leave both PowerShell windows and Docker running.

## 6. Import Excel data

Copy the payment-note PDFs and invoice attachments to `backend\import-files` on the computer running the backend. In Excel, refer to these files by a path relative to that folder, such as `notes\payment-note-001.pdf`. Files outside the configured import folder are rejected; successful imports copy them into the app's uploads folder.

Create `.xlsx` workbooks with headers in the first row:

**Payment notes** — in the dashboard, choose **Import Excel**. Admins select the team for the imported rows; regular users import into their own team.

| date_submitted | type | details | po_number | payment_note_file |
|---|---|---|---|---|
| 2025-12-01 | Revenue | Example payment | PO-001 | notes\payment-note-001.pdf |

**Invoices** — open **Invoices** for the target payment note, then choose the invoice workbook. Each invoice row is attached to that payment note; no extra matching ID is needed.

| invoice_no | invoice_date | UTR_no | invoice_file |
|---|---|---|---|
| INV-001 | 2025-12-01 | UTR-001 | invoices\invoice-001.pdf |

Dates may be Excel date cells or `yyyy-MM-dd`. Type must be `Revenue` or `Expenditure`. Payment dates must be before today, and invoice dates must be on/after their payment date. Payment-note files must be PDF; invoice files may be PDF, PNG, JPG, or JPEG. Workbooks support up to 5,000 data rows and must be 15 MB or smaller; each attachment is limited to 15 MB and combined attachments to 512 MB per workbook. Import is all-or-nothing: if any row is invalid or a file is missing, none of that workbook is inserted and the error identifies the affected rows.

## 7. Optional: test with Postman

Install [Postman](https://www.postman.com/downloads/) and import [the Payment Desk collection](postman/Payment%20Desk.postman_collection.json). Set `adminPfNumber` to `1234567` and `adminPassword` to the password from step 3. Set a different, unused seven-digit `signupPfNumber` and a signup password, then run requests in order. Select local PDF files for payment notes and invoice attachments. PDFs and image invoice attachments have a **Preview** action in the invoice table.

## Notes

- The PF number is an ID, not a password. Public signup creates team users, not admins.
- On an existing database, setting `ADMIN_PASSWORD` does not overwrite an existing admin account's password.
- Admins can use **Manage users** to reset passwords or deactivate/reactivate accounts. Deactivation is reversible and preserves payment history.
- This shared password is for local testing only. Do not use it for production or expose Oracle ports to the internet.
