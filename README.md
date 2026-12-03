# HMAS - Hostel Management & Accommodation System

Java + MySQL web app. Students apply for rooms, wardens allocate them, admin records fees, and the system calculates dues and reports.

## What you need
- Java JDK 17 or newer: https://adoptium.net
- MySQL 8: https://dev.mysql.com/downloads/installer/

## Setup (one time)
1. Download this repo: **Code -> Download ZIP**, then unzip it.
2. Open MySQL (Command Line Client or Workbench) and run the file `schema.sql`:
   ```
   source C:/path/to/HMS/schema.sql;
   ```
   This creates the `hmas` database with sample data.
3. Open `Main.java` and set your MySQL password on this line:
   ```java
   static String DB = "jdbc:mysql://localhost:3306/hmas", USER = "root", PASS = "root";
   ```

## Run
- **Windows:** double-click `run.bat`
- **Mac/Linux:** run `sh run.sh` in a terminal

Then open **http://localhost:8080** in your browser.

## Sample data
| Type | IDs |
|---|---|
| Students | S101, S102 |
| Rooms | H1-101 (Double, Rs 30000), H1-102 (Single, Rs 40000) |
| Warden | W1 |

## Quick demo
1. **Student tab:** apply as S101, room type Double, any check-in date and a later check-out date -> "Submitted with status Pending".
2. **Warden tab:** click Load (W1), then allocate request `1` to room `H1-101`.
3. **Student tab:** View Decision for S101 -> Allocated.
4. **Admin tab:** record a payment of 10000 for S101.
5. **Student tab:** View Dues -> pending 20000.
6. **Reports tab:** Occupancy -> H1-101 shows 1 occupied.

## Files
| File | Purpose |
|---|---|
| `public/index.html` | Front-end (HTML/CSS/JS) |
| `Main.java` | Back-end Java server (port 8080) |
| `schema.sql` | Creates the MySQL database and tables |
| `mariadb-java-client-2.7.6.jar` | JDBC driver to connect Java with MySQL |
| `run.bat` / `run.sh` | Compile and start the app |

## Reset data
Run in MySQL: `DROP DATABASE hmas;` then run `schema.sql` again.

## Troubleshooting
- **"Access denied for user root"**: wrong password in `Main.java`.
- **"Could not connect ... 3306"**: MySQL is not running; start the MySQL service.
- **"javac is not recognized"**: install the JDK and reopen the terminal.
- **Port 8080 in use**: close the other program using it.
