import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.sql.*;
import java.util.*;

/*
 * HMS - Hostel Management System (prototype back-end)
 * Java built-in HTTP server + MySQL through JDBC.
 * Every feature of the SRS (3.2.1 - 3.2.11) is one "case" in handle().
 */
public class Main {
    // ---- change these to match your MySQL ----
    static String DB = "jdbc:mysql://localhost:3306/hms", USER = "root", PASS = "root";

    // logged-in users: session token -> {username, role, studentId}
    static Map<String, String[]> sessions = new HashMap<>();

    public static void main(String[] args) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0);
        server.createContext("/", Main::serve);
        server.start();
        System.out.println("HMS running at http://localhost:8080");
    }

    // Handles every browser request
    static void serve(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        String[] user = sessions.get(cookie(ex));
        ex.getResponseHeaders().add("Cache-Control", "no-store"); // Back button cannot show old pages after logout

        if (!path.startsWith("/api/")) {                      // web pages
            if (!path.equals("/login.html") && user == null) { redirect(ex, "/login.html"); return; }
            if (path.equals("/") || path.equals("/login.html") && user != null) { redirect(ex, "/index.html"); return; }
            Path file = Paths.get("public", Paths.get(path).getFileName().toString());
            if (!Files.exists(file)) { send(ex, 404, "Page not found"); return; }
            ex.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
            send(ex, 200, new String(Files.readAllBytes(file), "UTF-8"));
            return;
        }

        Map<String, String> p = params(ex);
        String out;
        try (Connection c = DriverManager.getConnection(DB, USER, PASS)) {
            out = handle(ex, path, p, user, c);
        } catch (SQLNonTransientConnectionException e) {
            out = msg(false, "Database unavailable. Please try again later.");
        } catch (SQLException e) {
            out = msg(false, e.getMessage().contains("connect") ? "Database unavailable. Please try again later." : "Invalid data: " + e.getMessage());
        } catch (Exception e) {
            out = msg(false, "Invalid data");
        }
        ex.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
        send(ex, 200, out);
    }

    static String handle(HttpExchange ex, String path, Map<String, String> p, String[] u, Connection c) throws Exception {
        // ---------- 3.2.1 Login ----------
        if (path.equals("/api/login")) {
            String id = p.get("username"), pw = p.get("password");
            if (id.isEmpty() || pw.isEmpty()) return msg(false, "Please enter ID and password");
            List<Map<String, String>> r = rows(c, "SELECT * FROM users WHERE username=? AND password_hash=?", id, sha256(pw));
            if (r.isEmpty()) return msg(false, "Invalid credentials");
            if (r.get(0).get("active").equals("0")) return msg(false, "Account inactive");
            String token = UUID.randomUUID().toString();
            sessions.put(token, new String[]{id, r.get(0).get("role"), r.get(0).get("student_id")});
            ex.getResponseHeaders().add("Set-Cookie", "SID=" + token + "; Path=/; HttpOnly");
            return "{\"ok\":true,\"message\":\"Login successful\",\"role\":\"" + r.get(0).get("role") + "\"}";
        }
        if (u == null) return msg(false, "Please log in first");
        String role = u[1], me = u[2];
        boolean staff = role.equals("warden") || role.equals("admin");

        switch (path) {
            // ---------- 3.2.11 Logout ----------
            case "/api/logout":
                sessions.remove(cookie(ex));
                return msg(true, "Logged out");

            case "/api/me":
                return "{\"ok\":true,\"username\":\"" + u[0] + "\",\"role\":\"" + role + "\",\"studentId\":\"" + me + "\"}";

            // ---------- 3.2.2 Student Registration (admin) ----------
            case "/api/register": {
                if (!role.equals("admin")) return msg(false, "Unauthorized access");
                if (p.get("id").isEmpty() || p.get("name").isEmpty()) return msg(false, "Missing information: name and roll number are required");
                if (!p.get("contact").matches("\\d{10}")) return msg(false, "Invalid contact number (10 digits required)");
                if (count(c, "SELECT COUNT(*) FROM students WHERE id=?", p.get("id")) > 0) return msg(false, "Duplicate student ID");
                update(c, "INSERT INTO students VALUES(?,?,?,?,?,?)", p.get("id"), p.get("name"), p.get("department"), p.get("contact"), p.get("guardian"), p.get("admission"));
                return msg(true, "Student profile created");
            }
            case "/api/students": // list of students (staff only)
                if (!staff) return msg(false, "Unauthorized access");
                return json(rows(c, "SELECT * FROM students ORDER BY id"));

            // ---------- 3.2.3 Room Allocation (warden / admin) ----------
            case "/api/allocate": {
                if (!staff) return msg(false, "Unauthorized access");
                String sid = p.get("studentId"), room = p.get("roomNo");
                if (count(c, "SELECT COUNT(*) FROM students WHERE id=?", sid) == 0) return msg(false, "Invalid student record");
                if (count(c, "SELECT COUNT(*) FROM allocations WHERE student_id=?", sid) > 0) return msg(false, "Duplicate allocation: student already has a room");
                List<Map<String, String>> r = rows(c, "SELECT * FROM rooms WHERE room_no=?", room);
                if (r.isEmpty()) return msg(false, "Invalid room number");
                int cap = Integer.parseInt(r.get(0).get("capacity")), occ = Integer.parseInt(r.get(0).get("occupied"));
                if (r.get(0).get("status").equals("Maintenance") || occ >= cap) return msg(false, "No vacant bed in room " + room);
                int bed = 0;                                    // use preferred bed if free, else first free bed
                String pref = p.get("bed");
                if (!pref.isEmpty() && Integer.parseInt(pref) <= cap && count(c, "SELECT COUNT(*) FROM allocations WHERE room_no=? AND bed_no=?", room, pref) == 0)
                    bed = Integer.parseInt(pref);
                for (int b = 1; bed == 0 && b <= cap; b++)
                    if (count(c, "SELECT COUNT(*) FROM allocations WHERE room_no=? AND bed_no=?", room, "" + b) == 0) bed = b;
                update(c, "INSERT INTO allocations(student_id,room_no,bed_no,allocated_on) VALUES(?,?,?,CURDATE())", sid, room, "" + bed);
                update(c, "UPDATE rooms SET occupied=occupied+1 WHERE room_no=?", room);
                return msg(true, "Room " + room + ", bed " + bed + " allocated to " + sid + ". Bed status: Occupied");
            }
            case "/api/allocations":
                if (!staff) return msg(false, "Unauthorized access");
                return json(rows(c, "SELECT a.student_id, s.name, a.room_no, a.bed_no, a.allocated_on FROM allocations a JOIN students s ON a.student_id=s.id"));

            // ---------- 3.2.4 Room and Bed Availability (everyone) ----------
            case "/api/availability":
                return json(rows(c, "SELECT room_no, block, type, capacity, occupied, capacity-occupied AS vacant_beds, "
                        + "CASE WHEN status='Maintenance' THEN 'Maintenance' WHEN occupied>=capacity THEN 'Occupied' ELSE 'Available' END AS status "
                        + "FROM rooms WHERE (?='' OR block=?) AND (?='' OR type=?) ORDER BY room_no",
                        p.get("block"), p.get("block"), p.get("type"), p.get("type")));

            // ---------- 3.2.5 Fee and Payment Management ----------
            case "/api/pay": {
                if (!role.equals("admin")) return msg(false, "Unauthorized access");
                String sid = p.get("studentId"), txn = p.get("txnRef");
                if (count(c, "SELECT COUNT(*) FROM students WHERE id=?", sid) == 0) return msg(false, "Invalid payment details: unknown student");
                if (!p.get("amount").matches("\\d+") || Integer.parseInt(p.get("amount")) <= 0) return msg(false, "Invalid payment details: amount must be more than 0");
                if (txn.isEmpty() || p.get("date").isEmpty()) return msg(false, "Invalid payment details: date and transaction reference are required");
                if (count(c, "SELECT COUNT(*) FROM fees WHERE txn_ref=?", txn) > 0) return msg(false, "Duplicate entry: transaction reference already exists");
                if (p.get("simulateFailure").equals("yes")) {   // gateway failed: store attempt, dues stay the same
                    update(c, "INSERT INTO fees(student_id,fee_type,amount,pay_date,txn_ref,status) VALUES(?,?,?,?,?,'Failed')", sid, p.get("feeType"), p.get("amount"), p.get("date"), txn);
                    return msg(false, "Failed transaction. Fee status: " + dues(c, sid).get("fee_status"));
                }
                update(c, "INSERT INTO fees(student_id,fee_type,amount,pay_date,txn_ref,status) VALUES(?,?,?,?,?,'Success')", sid, p.get("feeType"), p.get("amount"), p.get("date"), txn);
                Map<String, String> d = dues(c, sid);
                return msg(true, "Payment saved. Fee status: " + d.get("fee_status") + ", pending dues: Rs " + d.get("pending_dues"));
            }
            case "/api/fees": { // student sees own fees, staff can see anyone's
                String sid = role.equals("student") ? me : p.get("studentId");
                List<Map<String, String>> list = new ArrayList<>();
                list.add(dues(c, sid));
                list.addAll(rows(c, "SELECT fee_type, amount, pay_date, txn_ref, status FROM fees WHERE student_id=?", sid));
                return json(list);
            }

            // ---------- 3.2.6 Attendance and Visitor Management (staff) ----------
            case "/api/attendance": {
                if (!staff) return msg(false, "Unauthorized access");
                String sid = p.get("studentId"), date = p.get("date");
                if (count(c, "SELECT COUNT(*) FROM students WHERE id=?", sid) == 0) return msg(false, "Invalid ID");
                if (count(c, "SELECT COUNT(*) FROM attendance WHERE student_id=? AND att_date=?", sid, date) > 0) return msg(false, "Duplicate entry: attendance already marked for this date");
                update(c, "INSERT INTO attendance(student_id,att_date,status) VALUES(?,?,?)", sid, date, p.get("status"));
                return msg(true, "Attendance saved");
            }
            case "/api/attendanceReport":
                if (!staff) return msg(false, "Unauthorized access");
                return json(rows(c, "SELECT student_id, att_date, status FROM attendance ORDER BY att_date DESC"));
            case "/api/visitor":
                if (!staff) return msg(false, "Unauthorized access");
                if (p.get("name").isEmpty() || p.get("contact").isEmpty() || p.get("purpose").isEmpty()) return msg(false, "Incomplete visitor details");
                update(c, "INSERT INTO visitors(name,contact,purpose,student_id,visit_time) VALUES(?,?,?,?,?)", p.get("name"), p.get("contact"), p.get("purpose"), p.get("studentId"), p.get("time").replace("T", " "));
                return msg(true, "Visitor entry saved");
            case "/api/visitors":
                if (!staff) return msg(false, "Unauthorized access");
                return json(rows(c, "SELECT * FROM visitors ORDER BY visit_time DESC"));

            // ---------- 3.2.7 Complaint Management ----------
            case "/api/complaint":
                if (!role.equals("student")) return msg(false, "Only students can submit complaints");
                if (p.get("description").trim().isEmpty()) return msg(false, "Empty complaint details");
                update(c, "INSERT INTO complaints(student_id,category,description) VALUES(?,?,?)", me, p.get("category"), p.get("description"));
                return msg(true, "Complaint recorded with status Submitted");
            case "/api/complaints":
                return json(role.equals("student") ? rows(c, "SELECT * FROM complaints WHERE student_id=?", me) : rows(c, "SELECT * FROM complaints"));
            case "/api/complaintStatus":
                if (!staff) return msg(false, "Unauthorized access");
                if (count(c, "SELECT COUNT(*) FROM complaints WHERE id=?", p.get("id")) == 0) return msg(false, "Invalid complaint ID");
                update(c, "UPDATE complaints SET status=? WHERE id=?", p.get("status"), p.get("id"));
                return msg(true, "Complaint status updated to " + p.get("status"));

            // ---------- 3.2.8 Leave Management ----------
            case "/api/leave":
                if (!role.equals("student")) return msg(false, "Only students can request leave");
                if (p.get("from").isEmpty() || p.get("to").isEmpty() || p.get("to").compareTo(p.get("from")) < 0) return msg(false, "Invalid dates");
                if (p.get("reason").isEmpty() || p.get("destination").isEmpty()) return msg(false, "Incomplete request: destination and reason are required");
                update(c, "INSERT INTO leaves(student_id,from_date,to_date,destination,reason,guardian_contact) VALUES(?,?,?,?,?,?)", me, p.get("from"), p.get("to"), p.get("destination"), p.get("reason"), p.get("guardian"));
                return msg(true, "Leave request saved with status Pending");
            case "/api/leaves":
                return json(role.equals("student") ? rows(c, "SELECT * FROM leaves WHERE student_id=?", me) : rows(c, "SELECT * FROM leaves"));
            case "/api/leaveDecision":
                if (!staff) return msg(false, "Unauthorized approval");
                if (count(c, "SELECT COUNT(*) FROM leaves WHERE id=? AND status='Pending'", p.get("id")) == 0) return msg(false, "Invalid or already decided request");
                if (p.get("decision").equals("Rejected") && p.get("remark").isEmpty()) return msg(false, "Please enter a reason for rejection");
                update(c, "UPDATE leaves SET status=?, approver=?, remark=? WHERE id=?", p.get("decision"), u[0], p.get("remark"), p.get("id"));
                return msg(true, "Leave " + p.get("decision") + " by " + u[0]);

            // ---------- 3.2.9 Notice and Announcement ----------
            case "/api/notice":
                if (!staff) return msg(false, "Unauthorized access");
                if (p.get("title").isEmpty() || p.get("description").isEmpty()) return msg(false, "Missing notice details");
                update(c, "INSERT INTO notices(title,description,notice_date,audience) VALUES(?,?,?,?)", p.get("title"), p.get("description"), p.get("date"), p.get("audience"));
                return msg(true, "Notice published to " + p.get("audience"));
            case "/api/notices": // each user sees only notices meant for them
                return json(rows(c, "SELECT title, description, notice_date, audience FROM notices WHERE audience='All' OR audience=? ORDER BY id DESC",
                        role.equals("student") ? "Students" : "Staff"));

            // ---------- 3.2.10 Student Records ----------
            case "/api/record": {
                String sid = p.get("studentId");
                if (role.equals("student") && !sid.equals(me)) return msg(false, "Unauthorized modification");
                return json(rows(c, "SELECT s.*, a.room_no, a.bed_no FROM students s LEFT JOIN allocations a ON s.id=a.student_id WHERE s.id=?", sid));
            }
            case "/api/updateRecord":
                if (!staff) return msg(false, "Unauthorized modification");
                if (count(c, "SELECT COUNT(*) FROM students WHERE id=?", p.get("studentId")) == 0) return msg(false, "Invalid data: student not found");
                if (!p.get("contact").matches("\\d{10}")) return msg(false, "Invalid data: contact must be 10 digits");
                update(c, "UPDATE students SET contact=?, department=?, guardian=? WHERE id=?", p.get("contact"), p.get("department"), p.get("guardian"), p.get("studentId"));
                return msg(true, "Student record updated");
        }
        return msg(false, "Unknown request");
    }

    // pending dues = room rent - successful payments
    static Map<String, String> dues(Connection c, String sid) throws SQLException {
        List<Map<String, String>> r = rows(c, "SELECT IFNULL((SELECT r.rent FROM allocations a JOIN rooms r ON a.room_no=r.room_no WHERE a.student_id=?),0) AS total_fee, "
                + "IFNULL((SELECT SUM(amount) FROM fees WHERE student_id=? AND status='Success'),0) AS paid", sid, sid);
        Map<String, String> d = r.get(0);
        int pending = Integer.parseInt(d.get("total_fee")) - Integer.parseInt(d.get("paid"));
        d.put("pending_dues", "" + Math.max(pending, 0));
        d.put("fee_status", d.get("paid").equals("0") ? "Pending" : pending <= 0 ? "Paid" : "Partially Paid");
        return d;
    }

    // ---------------- small helpers ----------------
    static PreparedStatement prep(Connection c, String sql, String... v) throws SQLException {
        PreparedStatement ps = c.prepareStatement(sql);             // ? placeholders block SQL injection
        for (int i = 0; i < v.length; i++) ps.setString(i + 1, v[i] == null || v[i].isEmpty() ? null : v[i]);
        return ps;
    }
    static int count(Connection c, String sql, String... v) throws SQLException {
        ResultSet r = prep(c, sql, v).executeQuery(); r.next(); return r.getInt(1);
    }
    static void update(Connection c, String sql, String... v) throws SQLException { prep(c, sql, v).executeUpdate(); }
    static List<Map<String, String>> rows(Connection c, String sql, String... v) throws SQLException {
        // empty strings must stay '' (not NULL) for the optional filters in availability
        PreparedStatement ps = c.prepareStatement(sql);
        for (int i = 0; i < v.length; i++) ps.setString(i + 1, v[i] == null ? "" : v[i]);
        ResultSet r = ps.executeQuery(); ResultSetMetaData m = r.getMetaData();
        List<Map<String, String>> list = new ArrayList<>();
        while (r.next()) {
            Map<String, String> row = new LinkedHashMap<>();
            for (int i = 1; i <= m.getColumnCount(); i++) row.put(m.getColumnLabel(i), r.getString(i) == null ? "" : r.getString(i));
            list.add(row);
        }
        return list;
    }
    static String json(List<Map<String, String>> list) {           // list of rows -> JSON array
        StringBuilder sb = new StringBuilder("[");
        for (Map<String, String> row : list) {
            sb.append(sb.length() > 1 ? ",{" : "{");
            int i = 0;
            for (Map.Entry<String, String> e : row.entrySet())
                sb.append(i++ > 0 ? "," : "").append("\"").append(e.getKey()).append("\":\"").append(esc(e.getValue())).append("\"");
            sb.append("}");
        }
        return sb.append("]").toString();
    }
    static String msg(boolean ok, String m) { return "{\"ok\":" + ok + ",\"message\":\"" + esc(m) + "\"}"; }
    static String esc(String s) { return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " "); }
    static String sha256(String s) throws Exception {
        StringBuilder h = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(s.getBytes("UTF-8"))) h.append(String.format("%02x", b));
        return h.toString();
    }
    static String cookie(HttpExchange ex) {
        String c = ex.getRequestHeaders().getFirst("Cookie");
        if (c != null) for (String part : c.split(";")) if (part.trim().startsWith("SID=")) return part.trim().substring(4);
        return "";
    }
    static Map<String, String> params(HttpExchange ex) throws IOException {   // reads ?a=1&b=2 and form body
        String q = ex.getRequestURI().getRawQuery();
        String all = (q == null ? "" : q) + "&" + new String(ex.getRequestBody().readAllBytes(), "UTF-8");
        Map<String, String> m = new HashMap<String, String>() {
            public String get(Object k) { return getOrDefault(k, ""); }  // missing value -> ""
        };
        for (String kv : all.split("&")) {
            String[] x = kv.split("=", 2);
            if (!x[0].isEmpty()) m.put(x[0], x.length > 1 ? URLDecoder.decode(x[1], "UTF-8").trim() : "");
        }
        return m;
    }
    static void redirect(HttpExchange ex, String to) throws IOException {
        ex.getResponseHeaders().add("Location", to); ex.sendResponseHeaders(302, -1); ex.close();
    }
    static void send(HttpExchange ex, int code, String body) throws IOException {
        byte[] b = body.getBytes("UTF-8");
        ex.sendResponseHeaders(code, b.length); ex.getResponseBody().write(b); ex.close();
    }
}
