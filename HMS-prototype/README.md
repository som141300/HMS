# HMS - Hostel Management System

Java + MySQL web app for students, wardens and the hostel admin. It covers every function in the SRS (3.2.1 - 3.2.11): login, student registration, room and bed allocation, room availability, fees and payments, attendance, visitors, complaints, leave, notices, student records and logout.

## What you need
- Java JDK 17 or newer: https://adoptium.net
- MySQL 8: https://dev.mysql.com/downloads/installer/

## Setup (one time)
1. Download this repo: **Code -> Download ZIP**, then unzip it.
2. Open MySQL (Command Line Client or Workbench) and run `schema.sql`:
   ```
   source C:/path/to/HMS/schema.sql;
   ```
   This creates the `hms` database with sample data. Running it again resets all data.
3. Open `Main.java` and set your MySQL password on this line:
   ```java
   static String DB = "jdbc:mysql://localhost:3306/hms", USER = "root", PASS = "root";
   ```

## Run
Open a terminal in the HMS folder and type:
```
javac -cp "*" Main.java
java -cp ".;*" Main
```
(Mac/Linux: use `java -cp ".:*" Main`)

Then open http://localhost:8080 in your browser.

## Login accounts
| Role | Username | Password |
|---|---|---|
| Student (2026CS045) | STU2026001 | Stu@1234 |
| Warden | warden01 | War@1234 |
| Admin | admin | Adm@1234 |
| Inactive student (for testing) | STU2026009 | Ina@1234 |

## Sample data
- Students: 2026CS045, 2026CS046, 2026CS047, 2026CS048
- Rooms: A-101 (Double, free), A-102 (Single, full), A-103 (Maintenance), B-201 (Triple, free)
- Existing payment reference: TXN100245

## What each role can do
- **Student:** view own profile, room availability, own fees, submit complaints and leave requests, read notices.
- **Warden:** allocate rooms, mark attendance, record visitors, update complaint status, approve/reject leave, publish notices, view/update student records.
- **Admin:** everything the warden can do, plus student registration and fee payments.

## Files
| File | Purpose |
|---|---|
| `public/login.html` | Login page |
| `public/index.html` | Dashboard (menu changes by role) |
| `Main.java` | Back-end Java server (port 8080) |
| `schema.sql` | Creates the MySQL database, tables and sample data |
| `mariadb-java-client-2.7.6.jar` | JDBC driver to connect Java with MySQL |

## Troubleshooting
- **"Access denied for user root"**: wrong password in `Main.java`.
- **"Database unavailable"**: MySQL is not running; start the MySQL service.
- **"javac is not recognized"**: install the JDK and reopen the terminal.
- **Port 8080 in use**: close the other program using it.
