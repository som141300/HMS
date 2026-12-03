import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.sql.*;
import java.util.*;

// HMAS back-end: Java HTTP server + MySQL (JDBC)
public class Main {
    static String DB = "jdbc:mysql://localhost:3306/hmas", USER = "root", PASS = "root"; // change password if needed

    public static void main(String[] a) throws Exception {
        HttpServer s = HttpServer.create(new InetSocketAddress(8080), 0);
        s.createContext("/", ex -> {
            String path = ex.getRequestURI().getPath(), out;
            if (path.startsWith("/api/")) {
                Map<String, String> p = params(ex);
                try (Connection c = DriverManager.getConnection(DB, USER, PASS)) { out = handle(path, p, c); }
                catch (Exception e) { out = msg(false, e.getMessage()); }
            } else out = new String(Files.readAllBytes(Paths.get("public/index.html")));
            byte[] b = out.getBytes("UTF-8");
            ex.sendResponseHeaders(200, b.length); ex.getResponseBody().write(b); ex.close();
        });
        s.start();
        System.out.println("HMAS running at http://localhost:8080");
    }

    static String handle(String path, Map<String, String> p, Connection c) throws Exception {
        switch (path) {
            case "/api/students": // FR1.2
                if (p.get("id").isEmpty() || p.get("name").isEmpty()) return msg(false, "Missing details");
                if (count(c, "SELECT COUNT(*) FROM students WHERE id=?", p.get("id")) > 0) return msg(false, "Duplicate student ID");
                update(c, "INSERT INTO students(id,name,year,hostel) VALUES(?,?,?,?)", p.get("id"), p.get("name"), p.get("year"), p.get("hostel"));
                return msg(true, "Record saved");
            case "/api/rooms": // FR1.3
                if (p.get("id").isEmpty() || p.get("capacity").isEmpty() || p.get("rent").isEmpty()) return msg(false, "Missing details");
                if (count(c, "SELECT COUNT(*) FROM rooms WHERE id=?", p.get("id")) > 0) return msg(false, "Duplicate room");
                update(c, "INSERT INTO rooms(id,hostel,type,capacity,rent) VALUES(?,?,?,?,?)", p.get("id"), p.get("hostel"), p.get("type"), p.get("capacity"), p.get("rent"));
                return msg(true, "Room saved");
            case "/api/apply": { // FR1.4 + FR1.5 validation
                String sid = p.get("studentId"), in = p.get("checkIn"), outD = p.get("checkOut");
                if (sid.isEmpty() || in.isEmpty() || outD.isEmpty()) return msg(false, "Missing details");
                if (outD.compareTo(in) <= 0) return msg(false, "Invalid dates");
                if (count(c, "SELECT COUNT(*) FROM students WHERE id=? AND active", sid) == 0) return msg(false, "Inactive or unknown account");
                if (count(c, "SELECT COUNT(*) FROM requests WHERE student_id=? AND status='Allocated'", sid) > 0) return msg(false, "Already allocated");
                if (count(c, "SELECT COUNT(*) FROM requests WHERE student_id=? AND status='Pending'", sid) > 0) return msg(false, "Duplicate pending request");
                if (count(c, "SELECT COUNT(*) FROM rooms WHERE type=? AND occupied<capacity", p.get("type")) == 0) return msg(false, "No vacancy");
                update(c, "INSERT INTO requests(student_id,type,check_in,check_out,remark) VALUES(?,?,?,?,?)", sid, p.get("type"), in, outD, p.get("remark"));
                return msg(true, "Submitted with status Pending");
            }
            case "/api/pending": // FR1.6
                if (count(c, "SELECT COUNT(*) FROM wardens WHERE id=?", p.get("wardenId")) == 0) return msg(false, "Unauthorised access");
                return query(c, "SELECT r.* FROM requests r JOIN students s ON r.student_id=s.id JOIN wardens w ON s.hostel=w.hostel WHERE w.id=? AND r.status='Pending'", p.get("wardenId"));
            case "/api/decide": { // FR1.7
                String rid = p.get("requestId");
                if (count(c, "SELECT COUNT(*) FROM wardens WHERE id=?", p.get("wardenId")) == 0) return msg(false, "Unassigned warden");
                if (count(c, "SELECT COUNT(*) FROM requests WHERE id=?", rid) == 0) return msg(false, "Invalid request");
                if (count(c, "SELECT COUNT(*) FROM requests WHERE id=? AND status='Pending'", rid) == 0) return msg(false, "Already decided");
                if (p.get("decision").equals("Allocate")) {
                    if (count(c, "SELECT COUNT(*) FROM rooms WHERE id=? AND occupied<capacity", p.get("roomId")) == 0) return msg(false, "Room full or invalid");
                    update(c, "UPDATE rooms SET occupied=occupied+1 WHERE id=?", p.get("roomId"));
                    update(c, "UPDATE requests SET status='Allocated',room_id=?,warden_id=? WHERE id=?", p.get("roomId"), p.get("wardenId"), rid);
                } else update(c, "UPDATE requests SET status='Rejected',warden_id=? WHERE id=?", p.get("wardenId"), rid);
                return msg(true, "Decision saved");
            }
            case "/api/decision": // FR1.8
                return query(c, "SELECT * FROM requests WHERE student_id=?", p.get("studentId"));
            case "/api/pay": // FR1.9
                if (p.get("amount").isEmpty() || Integer.parseInt(p.get("amount")) <= 0) return msg(false, "Invalid amount");
                if (count(c, "SELECT COUNT(*) FROM students WHERE id=?", p.get("studentId")) == 0) return msg(false, "Unknown student");
                update(c, "INSERT INTO fees(student_id,amount,pay_date,mode) VALUES(?,?,?,?)", p.get("studentId"), p.get("amount"), p.get("date"), p.get("mode"));
                return msg(true, "Payment recorded");
            case "/api/dues": // FR1.10: rent - payments
                return query(c, "SELECT r.student_id, m.rent AS total_fee, IFNULL((SELECT SUM(amount) FROM fees f WHERE f.student_id=r.student_id),0) AS paid, m.rent-IFNULL((SELECT SUM(amount) FROM fees f WHERE f.student_id=r.student_id),0) AS pending FROM requests r JOIN rooms m ON r.room_id=m.id WHERE r.status='Allocated' AND r.student_id=?", p.get("studentId"));
            case "/api/report": // FR1.11
                String t = p.get("type");
                if (t.equals("occupancy")) return query(c, "SELECT id,type,capacity,occupied,capacity-occupied AS vacant FROM rooms");
                if (t.equals("allocation")) return query(c, "SELECT * FROM requests");
                return query(c, "SELECT r.student_id, m.rent-IFNULL((SELECT SUM(amount) FROM fees f WHERE f.student_id=r.student_id),0) AS pending FROM requests r JOIN rooms m ON r.room_id=m.id WHERE r.status='Allocated'");
        }
        return msg(false, "Unknown request");
    }

    // ---------- small helpers ----------
    static PreparedStatement prep(Connection c, String sql, String... v) throws SQLException {
        PreparedStatement ps = c.prepareStatement(sql);
        for (int i = 0; i < v.length; i++) ps.setString(i + 1, v[i] == null || v[i].isEmpty() ? null : v[i]);
        return ps;
    }
    static int count(Connection c, String sql, String... v) throws SQLException {
        ResultSet r = prep(c, sql, v).executeQuery(); r.next(); return r.getInt(1);
    }
    static void update(Connection c, String sql, String... v) throws SQLException { prep(c, sql, v).executeUpdate(); }
    static String query(Connection c, String sql, String... v) throws SQLException { // rows -> JSON array
        ResultSet r = prep(c, sql, v).executeQuery(); ResultSetMetaData m = r.getMetaData();
        StringBuilder sb = new StringBuilder("[");
        while (r.next()) {
            sb.append(sb.length() > 1 ? ",{" : "{");
            for (int i = 1; i <= m.getColumnCount(); i++)
                sb.append(i > 1 ? "," : "").append("\"").append(m.getColumnLabel(i)).append("\":\"").append(r.getString(i)).append("\"");
            sb.append("}");
        }
        return sb.append("]").toString();
    }
    static String msg(boolean ok, String m) { return "{\"ok\":" + ok + ",\"message\":\"" + m + "\"}"; }
    static Map<String, String> params(HttpExchange ex) throws IOException { // reads ?a=1&b=2 or form body
        String q = ex.getRequestURI().getRawQuery();
        String body = new String(ex.getRequestBody().readAllBytes());
        String all = (q == null ? "" : q) + "&" + body;
        Map<String, String> m = new HashMap<>();
        for (String kv : all.split("&")) {
            String[] x = kv.split("=", 2);
            if (x[0].length() > 0) m.put(x[0], x.length > 1 ? URLDecoder.decode(x[1], "UTF-8") : "");
        }
        return new HashMap<>(m) { public String get(Object k) { return super.getOrDefault(k, ""); } };
    }
}
