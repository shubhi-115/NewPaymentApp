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
Set-Location "$HOME\NewPaymentApp\backend"
mvn spring-boot:run
```

For a new database, the admin login is PF **1234567** and the password entered in step 3. Wait for `Started PaymentTrackerApplication`; keep this window running.

## 5. Start the frontend

Open a **second PowerShell window**:

```powershell
Set-Location "$HOME\NewPaymentApp\frontend"
npm ci
npm run dev
```

Open **http://localhost:5173**. The frontend proxies API calls to the backend on port `8080`. Leave both PowerShell windows and Docker running.

## 6. Optional: test with Postman

Install [Postman](https://www.postman.com/downloads/) and import [the Payment Desk collection](postman/Payment%20Desk.postman_collection.json). Set `adminPfNumber` to `1234567` and `adminPassword` to the password from step 3. Set a different, unused seven-digit `signupPfNumber` and a signup password, then run requests in order. Select local PDF files for payment notes and invoice attachments. PDFs and image invoice attachments have a **Preview** action in the invoice table.

## Notes

- The PF number is an ID, not a password. Public signup creates team users, not admins.
- On an existing database, setting `ADMIN_PASSWORD` does not overwrite an existing admin account's password.
- This shared password is for local testing only. Do not use it for production or expose Oracle ports to the internet.
