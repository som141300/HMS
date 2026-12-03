-- HMS database (MySQL). Run: source schema.sql;
DROP DATABASE IF EXISTS hms;
CREATE DATABASE hms;
USE hms;

CREATE TABLE students (
  id VARCHAR(15) PRIMARY KEY,          -- roll / registration number
  name VARCHAR(60) NOT NULL,
  department VARCHAR(30),
  contact VARCHAR(10),
  guardian VARCHAR(60),
  admission_date DATE
);

CREATE TABLE users (
  username VARCHAR(20) PRIMARY KEY,
  password_hash CHAR(64) NOT NULL,     -- SHA-256 of the password
  role VARCHAR(10) NOT NULL,           -- student / warden / admin
  active BOOLEAN DEFAULT TRUE,
  student_id VARCHAR(15)               -- filled only for student accounts
);

CREATE TABLE rooms (
  room_no VARCHAR(10) PRIMARY KEY,
  block VARCHAR(5), type VARCHAR(10),
  capacity INT, occupied INT DEFAULT 0, rent INT,
  status VARCHAR(12) DEFAULT 'Available' -- Available / Maintenance
);

CREATE TABLE allocations (
  id INT AUTO_INCREMENT PRIMARY KEY,
  student_id VARCHAR(15) UNIQUE,       -- one room per student
  room_no VARCHAR(10), bed_no INT, allocated_on DATE
);

CREATE TABLE fees (
  id INT AUTO_INCREMENT PRIMARY KEY,
  student_id VARCHAR(15), fee_type VARCHAR(20), amount INT, pay_date DATE,
  txn_ref VARCHAR(20) UNIQUE, status VARCHAR(10) -- Success / Failed
);

CREATE TABLE attendance (
  id INT AUTO_INCREMENT PRIMARY KEY,
  student_id VARCHAR(15), att_date DATE, status VARCHAR(10),
  UNIQUE (student_id, att_date)        -- one entry per student per day
);

CREATE TABLE visitors (
  id INT AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(60), contact VARCHAR(15), purpose VARCHAR(60),
  student_id VARCHAR(15), visit_time DATETIME
);

CREATE TABLE complaints (
  id INT AUTO_INCREMENT PRIMARY KEY,
  student_id VARCHAR(15), category VARCHAR(20), description VARCHAR(200),
  status VARCHAR(12) DEFAULT 'Submitted' -- Submitted / In Progress / Resolved
);

CREATE TABLE leaves (
  id INT AUTO_INCREMENT PRIMARY KEY,
  student_id VARCHAR(15), from_date DATE, to_date DATE, destination VARCHAR(60),
  reason VARCHAR(100), guardian_contact VARCHAR(15),
  status VARCHAR(10) DEFAULT 'Pending', approver VARCHAR(20), remark VARCHAR(100)
);

CREATE TABLE notices (
  id INT AUTO_INCREMENT PRIMARY KEY,
  title VARCHAR(80), description VARCHAR(300), notice_date DATE,
  audience VARCHAR(10)                 -- All / Students / Staff
);

-- ---------- sample data ----------
INSERT INTO students VALUES
 ('2026CS045','Ananya Sen','CSE','9876543210','Mr. S. Sen','2026-07-15'),
 ('2026CS046','Riya Paul','CSE','9876543211','Mrs. P. Paul','2026-07-15'),
 ('2026CS047','Arjun Ghosh','ECE','9876543212','Mr. K. Ghosh','2026-07-16'),
 ('2026CS048','Neha Roy','IT','9876543213','Mr. B. Roy','2026-07-16');

INSERT INTO users VALUES
 ('STU2026001', SHA2('Stu@1234',256), 'student', TRUE,  '2026CS045'),
 ('STU2026002', SHA2('Stu@1234',256), 'student', TRUE,  '2026CS046'),
 ('STU2026009', SHA2('Ina@1234',256), 'student', FALSE, '2026CS048'),
 ('warden01',   SHA2('War@1234',256), 'warden',  TRUE,  NULL),
 ('admin',      SHA2('Adm@1234',256), 'admin',   TRUE,  NULL);

INSERT INTO rooms VALUES
 ('A-101','A','Double',2,0,30000,'Available'),
 ('A-102','A','Single',1,1,40000,'Available'),
 ('A-103','A','Double',2,0,30000,'Maintenance'),
 ('B-201','B','Triple',3,0,25000,'Available');

INSERT INTO allocations(student_id,room_no,bed_no,allocated_on) VALUES ('2026CS046','A-102',1,'2026-07-20');
INSERT INTO fees(student_id,fee_type,amount,pay_date,txn_ref,status) VALUES ('2026CS046','Hostel Rent',20000,'2026-08-01','TXN100245','Success');
INSERT INTO notices(title,description,notice_date,audience) VALUES ('Welcome','Hostel office hours are 10 AM to 5 PM.','2026-07-15','All');
