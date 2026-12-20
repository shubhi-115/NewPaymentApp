# Payment Desk — phase one

A simple payment-note register for IBS, MBS, IMPS, UPI, and CBDC teams. Team users only see their own team's records; the configured administrator sees every team. Each record can include a payment-note file and multiple invoice/date/UTR references.

Excel import is intentionally deferred to phase two.

## Requirements

- Java 17+
- Maven 3.9+
- Node.js 20+ and npm
- Oracle Database (Oracle 19c+ or an Oracle Free container)

## Oracle setup

Create a schema user in your Oracle database, for example:

```sql
CREATE USER payment_app IDENTIFIED BY "use-a-strong-password";
GRANT CONNECT, RESOURCE, CREATE VIEW, CREATE SEQUENCE, CREATE TABLE TO payment_app;
ALTER USER payment_app QUOTA UNLIMITED ON USERS;
```

The application creates/updates its tables and sequences on startup. For production, manage schema changes with reviewed database migrations rather than `ddl-auto=update`.

## Run locally

Set environment variables for your database and admin account (change the JWT secret to a random value of at least 32 bytes):

```sh
export ORACLE_URL='jdbc:oracle:thin:@localhost:1521/FREEPDB1'
export ORACLE_USERNAME='payment_app'
export ORACLE_PASSWORD='use-a-strong-password'
export JWT_SECRET='replace-with-a-random-secret-at-least-32-bytes-long'
export ADMIN_USERNAME='admin'
export ADMIN_PASSWORD='change-this-admin-password'
```

Start the backend:

```sh
cd backend
mvn spring-boot:run
```

Start the frontend in another terminal:

```sh
cd frontend
npm install
npm run dev
```

Open http://localhost:5173. New users can sign up with a team and a password of at least eight characters. The admin account is created from `ADMIN_USERNAME` and `ADMIN_PASSWORD` on first startup; admin accounts cannot be created through public signup. Set `UPLOAD_DIR` to durable storage if payment-note uploads must survive application redeploys. The default upload size limit is 15 MB.

The API listens on port 8080 by default. Set `VITE_API_URL` at frontend build/dev time to override `http://localhost:8080/api`.
