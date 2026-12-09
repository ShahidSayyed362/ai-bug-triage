# AI-Powered IT Support & Bug Triage Assistant

A full-stack web application built with **Core Java (JDK 17+)**, **JDBC**, **MySQL**, **Google Gemini API**, and **Vanilla HTML/CSS/JavaScript** — with **zero external frameworks or build tools** (no Spring Boot, no Maven/Gradle, no external JSON libraries).

## Project Structure

```text
ai-bug-triage/
├── database/
│   └── schema.sql          # MySQL database and tickets table definition
├── lib/
│   └── README_DRIVER.txt   # Instructions to download mysql-connector-j JAR
├── src/
│   ├── Main.java           # Embedded HttpServer entrypoint on port 8080
│   ├── DatabaseHelper.java # JDBC CRUD operations & JSON array serializer
│   ├── AiTriageService.java# Gemini 2.5 Flash HTTP client & pure-Java JSON parser
│   └── TicketHandler.java  # REST API handler (/api/tickets) with CORS
├── frontend/
│   ├── index.html          # Dashboard UI
│   ├── style.css           # Responsive styling
│   └── app.js              # Fetch API client, filters, search, and DOM rendering
└── README.md
```

---

## Prerequisites

- **Java Development Kit (JDK) 17 or higher** (`java -version`, `javac -version`)
- **MySQL Server 8.x+** (running locally on port `3306`)
- **MySQL Connector/J JAR** (`mysql-connector-j-X.X.X.jar`)
- **Google Gemini API Key** (from Google AI Studio) — optional, as the app gracefully falls back to offline triage mode if omitted.

---

## Step-by-Step Setup Guide

### 1. Download the MySQL JDBC Driver (`mysql-connector-j`)
1. Download the platform-independent `mysql-connector-j-X.X.X.jar` (for example `mysql-connector-j-8.4.0.jar`) from:
   - https://dev.mysql.com/downloads/connector/j/
   - or Maven Central: `https://repo1.maven.org/maven2/com/mysql/mysql-connector-j/8.4.0/mysql-connector-j-8.4.0.jar`
2. Place the `.jar` file inside the `lib/` folder:
   ```text
   ai-bug-triage/lib/mysql-connector-j-8.4.0.jar
   ```
   *(See [lib/README_DRIVER.txt](lib/README_DRIVER.txt) for details.)*

### 2. Set Up MySQL Database
1. Start your MySQL server.
2. Run the schema script to create the `ai_triage_db` database and `tickets` table:
   ```bash
   mysql -u root -p < database/schema.sql
   ```
   *(Or copy-paste the contents of `database/schema.sql` into MySQL Workbench and execute it.)*
3. Configure your local credentials by copying `.env.example` to `.env` in `ai-bug-triage/`:
   ```env
   DB_USER=root
   DB_PASSWORD=your_mysql_password
   GEMINI_API_KEY=YOUR_ACTUAL_GEMINI_API_KEY
   ```
   *(Alternatively, set `DB_USER`, `DB_PASSWORD`, and `GEMINI_API_KEY` as OS environment variables, or update the constants in `src/DatabaseHelper.java` and `src/AiTriageService.java`.)*

### 3. Configure the Google Gemini API Key
You can set `GEMINI_API_KEY` in any of three ways (checked in this order):
- **Option A (`.env` file — Recommended):** Add `GEMINI_API_KEY=...` to `ai-bug-triage/.env` (ignored by `.gitignore`).
- **Option B (Environment Variable):**
  - Windows PowerShell:
    ```powershell
    $env:GEMINI_API_KEY="YOUR_ACTUAL_GEMINI_API_KEY"
    ```
  - macOS / Linux:
    ```bash
    export GEMINI_API_KEY="YOUR_ACTUAL_GEMINI_API_KEY"
    ```
- **Option C (In Source Code):**
  Open `src/AiTriageService.java` and replace `YOUR_GEMINI_API_KEY`:
  ```java
  private static final String GEMINI_API_KEY = "YOUR_ACTUAL_GEMINI_API_KEY";
  ```

> **Note:** If no API key is configured or your machine is offline, `AiTriageService` automatically uses a built-in fallback triage template so the application remains fully functional.

### 4. Compile with `javac`
Navigate into `ai-bug-triage/` and compile all Java source files into an `out/` directory:

- **Windows (PowerShell / CMD):**
  ```powershell
  cd ai-bug-triage
  javac -d out src\*.java
  ```
- **macOS / Linux:**
  ```bash
  cd ai-bug-triage
  javac -d out src/*.java
  ```

### 5. Run the Java Backend Server
Include both `out` and the MySQL Connector JAR on the classpath (note `;` on Windows vs `:` on macOS/Linux):

- **Windows (PowerShell / CMD):**
  ```powershell
  java -cp "out;lib\mysql-connector-j-8.4.0.jar" Main
  ```
  *(Or using wildcard for any version in `lib/`: `java -cp "out;lib\*" Main`)*
- **macOS / Linux:**
  ```bash
  java -cp "out:lib/*" Main
  ```

You should see:
```text
==========================================================
 AI-Powered IT Support & Bug Triage Assistant
==========================================================
 Server running at   : http://localhost:8080
 REST API endpoint   : http://localhost:8080/api/tickets
 Supported methods   : GET, POST, PUT, DELETE, OPTIONS
 Frontend UI         : Open frontend/index.html in browser
 Press Ctrl+C to stop the server.
==========================================================
```

### 6. Launch the Frontend Dashboard
Open `frontend/index.html` directly in any modern browser (Chrome, Edge, Firefox) — or serve `frontend/` with any static file server. Because `TicketHandler` enables full CORS headers (`Access-Control-Allow-Origin: *`), `fetch("http://localhost:8080/api/tickets")` works seamlessly even from `file://`.

---

## Testing All 4 REST Endpoints in Postman

Base URL: `http://localhost:8080/api/tickets`

### 1. Create a Ticket & Run AI Triage (`POST`)
- **Method:** `POST`
- **URL:** `http://localhost:8080/api/tickets`
- **Headers:** `Content-Type: application/json`
- **Body (`raw` -> `JSON`):**
  ```json
  {
    "title": "Checkout fails with HTTP 500 for promo codes",
    "description": "When applying discount code SAVE20 at checkout, the payment endpoint throws a NullPointerException and returns HTTP 500."
  }
  ```
- **Expected Response:** `201 Created`
  ```json
  {
    "id": 1,
    "title": "Checkout fails with HTTP 500 for promo codes",
    "description": "When applying discount code SAVE20 at checkout...",
    "severity": "High",
    "ai_analysis": "Severity Level: High\n\nL1 Troubleshooting Steps:\n...",
    "status": "OPEN"
  }
  ```

### 2. List All Tickets (`GET`)
- **Method:** `GET`
- **URL:** `http://localhost:8080/api/tickets`
- **Expected Response:** `200 OK` with a JSON array of all tickets ordered by `id DESC`.

### 3. Mark a Ticket as Resolved (`PUT`)
- **Method:** `PUT`
- **URL:** `http://localhost:8080/api/tickets?id=1`
- **Expected Response:** `200 OK`
  ```json
  {
    "message": "Ticket marked as RESOLVED",
    "id": 1,
    "status": "RESOLVED"
  }
  ```

### 4. Delete a Ticket (`DELETE`)
- **Method:** `DELETE`
- **URL:** `http://localhost:8080/api/tickets?id=1`
- **Expected Response:** `200 OK`
  ```json
  {
    "message": "Ticket deleted successfully",
    "id": 1
  }
  ```

### Error Responses
- Missing/invalid `id` or missing `title`/`description`: `400 Bad Request` (`{"error":"..."}`)
- Unknown ticket ID on `PUT` or `DELETE`: `404 Not Found` (`{"error":"..."}`)
- Unsupported HTTP method (e.g. `PATCH`): `405 Method Not Allowed` (`{"error":"..."}`)
- Database connection failure: `500 Internal Server Error` (`{"error":"..."}`)

