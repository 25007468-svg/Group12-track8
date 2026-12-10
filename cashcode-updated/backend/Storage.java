/* Text-file storage: users, sessions, OTP codes, expenses, AI log.
   COURSE RULE: objects are stored in plain Java arrays with a separate
   int counter for each array; searching, adding and deleting use loops.
   No java.util collection class is used anywhere in this class - the
   administrator views below are serialized with JsonObj/JsonArr, which
   are themselves plain arrays with counters.
   Every change is written to disk immediately. Formats in README.txt. */
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

public class Storage {

    static final Path DATA_DIR = Paths.get("data");
    static final Path USERS_FILE = DATA_DIR.resolve("users.txt");
    static final Path EXPENSES_FILE = DATA_DIR.resolve("expenses.txt");
    static final Path AI_LOG_FILE = DATA_DIR.resolve("ai_log.txt");
    static final long OTP_VALID_MS = 5 * 60 * 1000;
    static final long SESSION_VALID_MS = 24 * 60 * 60 * 1000;

    /* ---------- plain arrays + one int counter per array ---------- */
    static User[] users = new User[64];
    static int userCount = 0;
    static Transaction[] txs = new Transaction[512];
    static int txCount = 0;
    static String[][] otps = new String[64][];      // {email, code, expiresAt, used}
    static int otpCount = 0;
    static String[][] sessions = new String[128][]; // {token, email, expiresAt}
    static int sessionCount = 0;
    static int nextId = 1;

    /* Grow a full array by doubling it (still a plain array, just larger). */
    static User[] grow(User[] a) {
        User[] bigger = new User[a.length * 2];
        for (int i = 0; i < a.length; i++) bigger[i] = a[i];
        return bigger;
    }

    static Transaction[] grow(Transaction[] a) {
        Transaction[] bigger = new Transaction[a.length * 2];
        for (int i = 0; i < a.length; i++) bigger[i] = a[i];
        return bigger;
    }

    static String[][] grow(String[][] a) {
        String[][] bigger = new String[a.length * 2][];
        for (int i = 0; i < a.length; i++) bigger[i] = a[i];
        return bigger;
    }

    /* Remove the element at index i by shifting everything after it left. */
    static void removeAt(User[] a, int count, int i) {
        for (int j = i; j < count - 1; j++) a[j] = a[j + 1];
        a[count - 1] = null;
    }

    static void removeAt(Transaction[] a, int count, int i) {
        for (int j = i; j < count - 1; j++) a[j] = a[j + 1];
        a[count - 1] = null;
    }

    static void removeAt(String[][] a, int count, int i) {
        for (int j = i; j < count - 1; j++) a[j] = a[j + 1];
        a[count - 1] = null;
    }

    /* ---------- load everything at start ---------- */
    static synchronized void loadAll() {
        userCount = 0; txCount = 0; otpCount = 0; sessionCount = 0;
        try {
            if (Files.exists(USERS_FILE)) {
                for (String line : linesOf(USERS_FILE)) {
                    if (line.isBlank()) continue;
                    String[] p = line.split("\\|", -1);
                    if (p.length < 11 || !p[0].equals("USER")) continue;
                    User u;
                    if (p[5].equals("ADMIN")) {
                        u = new Administrator(p[1], p[2], p[3], p[4].equals("1"), Double.parseDouble(p[6]),
                                p[7], (int) Double.parseDouble(p[8]), p[9].length() >= 7 ? p[9] : "2026-11", p[10]);
                    } else {
                        u = new Student(p[1], p[2], p[3], p[4].equals("1"), Double.parseDouble(p[6]),
                                p[7], (int) Double.parseDouble(p[8]), p[9].length() >= 7 ? p[9] : "2026-11", p[10]);
                    }
                    if (userCount == users.length) users = grow(users);
                    users[userCount++] = u;
                }
            }
        } catch (Exception e) {
            System.out.println("Could not read users.txt: " + e.getMessage());
        }
        try {
            if (Files.exists(EXPENSES_FILE)) {
                for (String line : linesOf(EXPENSES_FILE)) {
                    if (line.isBlank()) continue;
                    Transaction t = Transaction.fromFileLine(line);
                    if (t != null) {
                        if (txCount == txs.length) txs = grow(txs);
                        txs[txCount++] = t;
                    }
                }
            }
        } catch (Exception e) {
            System.out.println("Could not read expenses.txt: " + e.getMessage());
        }
        nextId = 1;
        for (int i = 0; i < txCount; i++) if (txs[i].id >= nextId) nextId = txs[i].id + 1;
        try {
            if (Files.exists(USERS_FILE)) {
                for (String line : linesOf(USERS_FILE)) {
                    String[] p = line.split("\\|", -1);
                    if (p[0].equals("OTP") && p.length >= 5) {
                        if (otpCount == otps.length) otps = grow(otps);
                        otps[otpCount++] = new String[]{p[1], p[2], p[3], p[4]};
                    }
                    if (p[0].equals("SESSION") && p.length >= 4) {
                        if (sessionCount == sessions.length) sessions = grow(sessions);
                        sessions[sessionCount++] = new String[]{p[1], p[2], p[3]};
                    }
                }
            }
        } catch (Exception e) {
            System.out.println("Could not read session lines: " + e.getMessage());
        }
    }

    static synchronized void saveUsers() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < userCount; i++) {
            User u = users[i];
            b.append("USER|").append(u.email).append("|").append(u.hash).append("|").append(u.salt)
             .append("|").append(u.verified ? "1" : "0").append("|").append(u.getRole())
             .append("|").append(u.income).append("|").append(u.currency).append("|").append(u.goal)
             .append("|").append(u.month).append("|").append(u.createdAt).append("\n");
        }
        for (int i = 0; i < otpCount; i++) {
            b.append("OTP|").append(otps[i][0]).append("|").append(otps[i][1]).append("|")
             .append(otps[i][2]).append("|").append(otps[i][3]).append("\n");
        }
        for (int i = 0; i < sessionCount; i++) {
            b.append("SESSION|").append(sessions[i][0]).append("|").append(sessions[i][1]).append("|")
             .append(sessions[i][2]).append("\n");
        }
        write(USERS_FILE, b.toString());
    }

    static synchronized void saveExpenses() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < txCount; i++) b.append(txs[i].toFileLine()).append("\n");
        write(EXPENSES_FILE, b.toString());
    }

    /* ---------- users ---------- */
    static synchronized User findUser(String email) {
        for (int i = 0; i < userCount; i++)
            if (users[i].email.equalsIgnoreCase(email)) return users[i];
        return null;
    }

    static synchronized void addUser(User u) {
        if (userCount == users.length) users = grow(users);
        users[userCount++] = u;
        saveUsers();
    }

    static synchronized void setVerified(String email) {
        User u = findUser(email);
        if (u != null) { u.verified = true; saveUsers(); }
    }

    static synchronized void savePlan(User u) { saveUsers(); }

    static synchronized boolean deleteUser(String email) {
        for (int i = 0; i < userCount; i++) {
            if (users[i].email.equalsIgnoreCase(email)) {
                removeAt(users, userCount, i);
                userCount--;
                deleteAllTxsOf(email);
                saveUsers(); saveExpenses();
                return true;
            }
        }
        return false;
    }

    /* ---------- OTP ---------- */
    static synchronized void saveOtp(String email, String code) {
        long now = System.currentTimeMillis();
        for (int i = 0; i < otpCount; ) {
            if (otps[i][0].equalsIgnoreCase(email)
                    && (otps[i][3].equals("1") || Long.parseLong(otps[i][2]) < now)) {
                removeAt(otps, otpCount, i);
                otpCount--;
            } else i++;
        }
        if (otpCount == otps.length) otps = grow(otps);
        otps[otpCount++] = new String[]{email, code, String.valueOf(now + OTP_VALID_MS), "0"};
        saveUsers();
    }

    static synchronized boolean consumeOtp(String email, String code) {
        long now = System.currentTimeMillis();
        for (int i = 0; i < otpCount; i++) {
            if (otps[i][0].equalsIgnoreCase(email) && otps[i][1].equals(code)
                    && otps[i][3].equals("0") && Long.parseLong(otps[i][2]) > now) {
                otps[i][3] = "1";
                saveUsers();
                return true;
            }
        }
        return false;
    }

    /* ---------- sessions ---------- */
    static synchronized String createSession(String email) {
        /* hand-rolled 32-char random token (no UUID helper needed) */
        String chars = "0123456789abcdef";
        StringBuilder token = new StringBuilder();
        java.security.SecureRandom r = new java.security.SecureRandom();
        for (int i = 0; i < 32; i++) token.append(chars.charAt(r.nextInt(chars.length())));
        String tok = token.toString();
        if (sessionCount == sessions.length) sessions = grow(sessions);
        sessions[sessionCount++] = new String[]{tok, email, String.valueOf(System.currentTimeMillis() + SESSION_VALID_MS)};
        saveUsers();
        return tok;
    }

    static synchronized String emailForSession(String token) {
        if (token == null || token.isBlank()) return null;
        long now = System.currentTimeMillis();
        for (int i = 0; i < sessionCount; i++) {
            if (sessions[i][0].equals(token) && Long.parseLong(sessions[i][2]) > now) return sessions[i][1];
        }
        return null;
    }

    static synchronized void dropSession(String token) {
        for (int i = 0; i < sessionCount; i++) {
            if (sessions[i][0].equals(token)) {
                removeAt(sessions, sessionCount, i);
                sessionCount--;
                saveUsers();
                return;
            }
        }
    }

    /* ---------- expenses ---------- */
    static synchronized void appendTx(Transaction t) {
        if (txCount == txs.length) txs = grow(txs);
        txs[txCount++] = t;
    }

    static synchronized void addTx(Transaction t) {
        appendTx(t);
        saveExpenses();
    }

    /* All expenses of one user, as a right-sized plain array (loop search). */
    static synchronized Transaction[] txsOf(String email) {
        int n = 0;
        for (int i = 0; i < txCount; i++) if (txs[i].userEmail.equalsIgnoreCase(email)) n++;
        Transaction[] out = new Transaction[n];
        int j = 0;
        for (int i = 0; i < txCount; i++) if (txs[i].userEmail.equalsIgnoreCase(email)) out[j++] = txs[i];
        return out;
    }

    static synchronized void deleteAllTxsOf(String email) {
        for (int i = 0; i < txCount; ) {
            if (txs[i].userEmail.equalsIgnoreCase(email)) {
                removeAt(txs, txCount, i);
                txCount--;
            } else i++;
        }
    }

    static synchronized boolean deleteTx(int id, String email) {
        for (int i = 0; i < txCount; i++) {
            Transaction t = txs[i];
            if (t.id == id && t.userEmail.equalsIgnoreCase(email)) {
                removeAt(txs, txCount, i);
                txCount--;
                saveExpenses();
                return true;
            }
        }
        return false;
    }

    /* ---------- administrator views (serialize the plain arrays for the reply) ---------- */
    static synchronized JsonArr listUsers() {
        JsonArr out = new JsonArr();
        for (int i = 0; i < userCount; i++) {
            User u = users[i];
            JsonObj m = new JsonObj();
            m.put("email", u.email);
            m.put("role", u.getRole());
            m.put("verified", u.verified);
            m.put("income", u.income);
            m.put("currency", u.currency);
            m.put("goal", u.goal);
            m.put("month", u.month);
            m.put("createdAt", u.createdAt);
            out.add(m);
        }
        return out;
    }

    static synchronized JsonArr listAllExpenses() {
        JsonArr out = new JsonArr();
        for (int i = 0; i < txCount; i++) {
            Transaction t = txs[i];
            JsonObj m = new JsonObj();
            m.put("id", t.id);
            m.put("userEmail", t.userEmail);
            m.put("name", t.name);
            m.put("category", t.category);
            m.put("date", t.date);
            m.put("method", t.method);
            m.put("amount", t.amount);
            m.put("flagged", t.flagged);
            out.add(m);
        }
        return out;
    }

    static synchronized String[] readAiLog() {
        try {
            if (!Files.exists(AI_LOG_FILE)) return new String[0];
            return linesOf(AI_LOG_FILE);
        } catch (Exception e) {
            return new String[0];
        }
    }

    /* Reads a whole text file into a plain String[] (no java.util collections).
       Used for users.txt, expenses.txt and ai_log.txt. */
    static String[] linesOf(Path file) {
        try {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            if (text.isEmpty()) return new String[0];
            String[] lines = text.split("\\r?\\n", -1);
            int n = 0;
            for (int i = 0; i < lines.length; i++) if (!lines[i].isBlank()) n++;
            String[] out = new String[n];
            int j = 0;
            for (int i = 0; i < lines.length; i++) if (!lines[i].isBlank()) out[j++] = lines[i];
            return out;
        } catch (Exception e) {
            System.out.println("Could not read " + file.getFileName() + ": " + e.getMessage());
            return new String[0];
        }
    }

    /* ---------- reports saved to file (course requirement) ---------- */    static synchronized void saveReport(String fileName, String content) {
        try {
            Path reports = DATA_DIR.resolve("reports");
            Files.createDirectories(reports);
            Files.writeString(reports.resolve(fileName), content, StandardCharsets.UTF_8);
        } catch (Exception e) {
            System.out.println("Could not write report " + fileName + ": " + e.getMessage());
        }
    }

    /* ---------- AI log ---------- */
    static synchronized void logAi(String email, String prompt, String reply) {
        String line = java.time.Instant.now() + " | " + email + " | PROMPT: "
                + prompt.replace("\n", " ") + " | REPLY: " + reply.replace("\n", " ") + "\n";
        try {
            Files.createDirectories(DATA_DIR);
            Files.writeString(AI_LOG_FILE, line, StandardCharsets.UTF_8,
                java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (Exception e) {
            System.out.println("Could not write ai_log.txt: " + e.getMessage());
        }
    }

    static void write(Path file, String content) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, content, StandardCharsets.UTF_8);
        } catch (Exception e) {
            System.out.println("Could not write " + file.getFileName() + ": " + e.getMessage());
        }
    }
}
