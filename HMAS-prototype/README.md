# HMAS - Hostel Management & Accommodation System (Prototype)
Tech stack (as per SPMP): Front-end HTML/CSS/JavaScript | Back-end Java (built-in HttpServer) | Database MySQL (JDBC)
## Run
1. Install JDK 17+ and MySQL 8.
2. In MySQL: `source schema.sql;` (creates database `hmas` with sample data).
3. Download mysql-connector-j-8.4.0.jar from https://dev.mysql.com/downloads/connector/j/ into `lib/`.
4. Set your MySQL password in Main.java (PASS).
5. `javac Main.java` then `java -cp ".;lib/mysql-connector-j-8.4.0.jar" Main` (Windows; use `:` on Linux/Mac).
6. Open http://localhost:8080
Implemented: FR1.2-FR1.11 (10 of 11; login excluded as permitted). Sample IDs: students S101,S102; rooms H1-101,H1-102; warden W1.
