/* CashCode entry point: HTTP server on port 8080.
   Serves the frontend folder and the REST API.
   ALL calculations, validation and storage live in the backend classes.
   Reply payloads are built with JsonObj (plain arrays; course rule:
   no java.util collections). Custom exceptions: ApiError (HTTP errors),
   ValidationException (checked, invalid input) and AIServiceException
   (AI fallback) are thrown by the services and caught here.
   Run from the CashCode folder:  javac backend/*.java
                                  java -cp backend CashCodeServer   */
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;

public class CashCodeServer {

    static final int PORT = 8080;
    static final Path FRONTEND = Paths.get("frontend", "index.html");

    public static void main(String[] args) throws Exception {
        Storage.loadAll();
        if (Storage.findUser("admin@cashcode.app") == null) {
            String salt = AuthService.randomSalt();
            Administrator admin = new Administrator("admin@cashcode.app",
                    AuthService.hash("admin123", salt), salt, true,
                    1200, "MYR", 20, AuthService.currentMonth(), java.time.Instant.now().toString());
            Storage.addUser(admin);
            System.out.println("(First run: admin account created - admin@cashcode.app / admin123)");
        }
        HttpServer server = HttpServer.create(new java.net.InetSocketAddress(PORT), 0);
        server.createContext("/", CashCodeServer::route);
        server.setExecutor(null);
        System.out.println("CashCode server running on http://localhost:" + PORT);
        server.start();
    }

    /* ---------- routing ---------- */
    static void route(HttpExchange ex) throws java.io.IOException {
        String path = ex.getRequestURI().getPath();
        String method = ex.getRequestMethod();
        JsonObj body = new JsonObj();
        if (method.equals("POST") || method.equals("PUT")) {
            String raw = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (!raw.trim().isEmpty()) {
                Object parsed = Json.parse(raw);
                if (parsed instanceof JsonObj) body = (JsonObj) parsed;
            }
        }
        String token = header(ex, "X-Auth-Token");
        String email = Storage.emailForSession(token);
        try {
            /* public endpoints */
            if (path.equals("/") || path.equals("/index.html")) {
                /* Main (dashboard) page. Page navigations cannot send the
                   X-Auth-Token header, so app.js checks the session in the
                   browser and redirects to the login page when needed. */
                serveFrontend(ex, "index.html"); return;
            } else if (path.equals("/login.html")) {
                serveFrontend(ex, "login.html"); return;
            } else if (path.equals("/styles.css") || path.equals("/app.js") || path.equals("/auth.js")) {
                serveFrontend(ex, path.substring(1)); return;
            } else if (path.equals("/api/register") && method.equals("POST")) {
                reply(ex, 200, AuthService.register(str(body, "email"), str(body, "password"))); return;
            } else if (path.equals("/api/login") && method.equals("POST")) {
                reply(ex, 200, AuthService.login(str(body, "email"), str(body, "password"))); return;
            } else if (path.equals("/api/verify-otp") && method.equals("POST")) {
                reply(ex, 200, AuthService.verifyOtp(str(body, "email"), str(body, "code"))); return;
            } else if (path.equals("/api/resend-otp") && method.equals("POST")) {
                reply(ex, 200, AuthService.resendOtp(str(body, "email"))); return;
            } else if (path.equals("/api/demo-login") && method.equals("POST")) {
                /* TEMPORARY bypass: no OTP, straight into the dashboard. */
                reply(ex, 200, AuthService.demoLogin()); return;
            }

            /* everything below needs a session */
            if (email == null) throw new ApiError(401, "Not logged in");
            User u = Storage.findUser(email);
            if (u == null) throw new ApiError(401, "Unknown account");

            if (path.equals("/api/me") && method.equals("GET")) {
                /* display name: the part of the email before @, used by the sidebar profile */
                String name = u.email.contains("@") ? u.email.substring(0, u.email.indexOf('@')) : u.email;
                reply(ex, 200, JsonObj.of("ok", true, "email", u.email, "role", u.getRole(),
                        "verified", u.isVerified(), "name", name));
            } else if (path.equals("/api/logout") && method.equals("POST")) {
                Storage.dropSession(token);
                reply(ex, 200, JsonObj.of("ok", true));
            } else if (path.equals("/api/summary") && method.equals("GET")) {
                String month = query(ex, "month");
                reply(ex, 200, SummaryService.summary(u, validMonth(u, month)));
            } else if (path.equals("/api/transactions") && method.equals("POST")) {
                Transaction t = ExpenseManager.add(u, str(body, "name"), str(body, "category"),
                        str(body, "date"), str(body, "method"), numOr400(body, "amount"));
                if (!t.date.substring(0, 7).equals(u.month)) {
                    u.month = t.date.substring(0, 7); // jump to the month of the new expense
                    Storage.saveUsers();
                }
                reply(ex, 200, SummaryService.summary(u, u.month));
            } else if (path.startsWith("/api/transactions/") && method.equals("PUT")) {
                int id = id(path);
                Transaction existing = findTx(u, id);
                if (existing == null) throw new ApiError(404, "Transaction not found");
                ExpenseManager.validate(str(body, "name"), str(body, "category"), str(body, "date"),
                        str(body, "method"), numOr400(body, "amount"));
                existing.name = str(body, "name").trim();
                existing.category = str(body, "category");
                existing.date = str(body, "date");
                existing.method = str(body, "method");
                existing.amount = Math.round(numOr400(body, "amount") * 100) / 100.0;
                ExpenseManager.recomputeFlags(u.email);
                Storage.saveExpenses();
                reply(ex, 200, SummaryService.summary(u, u.month));
            } else if (path.startsWith("/api/transactions/") && method.equals("DELETE")) {
                if (!Storage.deleteTx(id(path), u.email)) throw new ApiError(404, "Transaction not found");
                ExpenseManager.recomputeFlags(u.email);
                reply(ex, 200, SummaryService.summary(u, u.month));
            } else if (path.equals("/api/plan") && method.equals("POST")) {
                applyPlan(u, body);
                reply(ex, 200, SummaryService.summary(u, u.month));
            } else if (path.equals("/api/reset-demo") && method.equals("POST")) {
                ExpenseManager.clearAll(u);
                ExpenseManager.seedDemo(u);
                u.month = AuthService.currentMonth();
                Storage.saveUsers();
                reply(ex, 200, SummaryService.summary(u, u.month));
            } else if (path.equals("/api/clear-all") && method.equals("POST")) {
                ExpenseManager.clearAll(u);
                reply(ex, 200, SummaryService.summary(u, u.month));
            } else if (path.equals("/api/export") && method.equals("POST")) {
                String month = str(body, "month");
                String m = validMonth(u, month);
                JsonObj out = new JsonObj();
                out.put("csv", SummaryService.csv(u, m));
                out.put("fileName", "cashcode-expenses-" + m + ".csv");
                reply(ex, 200, out);
            } else if (path.equals("/api/ai-advice") && method.equals("POST")) {
                reply(ex, 200, aiAdvice(u, str(body, "month")));
            } else if (path.equals("/api/admin/users") && method.equals("GET")) {
                /* administrator role: business rules for every user role */
                requireAdmin(u);
                reply(ex, 200, JsonObj.of("users", Storage.listUsers()));
            } else if (path.equals("/api/admin/expenses") && method.equals("GET")) {
                requireAdmin(u);
                reply(ex, 200, JsonObj.of("expenses", Storage.listAllExpenses()));
            } else if (path.equals("/api/admin/ai-log") && method.equals("GET")) {
                requireAdmin(u);
                String[] log = Storage.readAiLog();
                JsonArr logArr = new JsonArr();
                for (int i = 0; i < log.length; i++) logArr.add(log[i]);
                reply(ex, 200, JsonObj.of("log", logArr));
            } else if (path.equals("/api/admin/delete-user") && method.equals("POST")) {
                requireAdmin(u);
                boolean removed = Storage.deleteUser(str(body, "email"));
                if (!removed) throw new ApiError(404, "No such user");
                reply(ex, 200, JsonObj.of("ok", true, "deleted", str(body, "email")));
            } else {
                reply(ex, 404, JsonObj.of("error", "Not found"));
            }
        } catch (ApiError e) {
            reply(ex, e.status, JsonObj.of("error", e.getMessage()));
        } catch (ValidationException e) {
            /* custom checked exception: invalid input never crashes the server */
            reply(ex, 400, JsonObj.of("error", e.getMessage()));
        } catch (Throwable e) {
            /* last-resort guard: log it and answer 500 instead of a dead connection */
            java.io.StringWriter sw = new java.io.StringWriter();
            e.printStackTrace(new java.io.PrintWriter(sw));
            System.out.println("Request failed: " + sw);
            reply(ex, 500, JsonObj.of("error", "Server error: " + e.getMessage()));
        }
    }

    /* ---------- helpers ---------- */
    /* administrator-only endpoints (every user role gets its business rules) */
    static void requireAdmin(User u) {
        if (!u.getRole().equals("ADMIN")) throw new ApiError(403, "Administrator access only");
    }

    static String validMonth(User u, String month) {
        if (month == null || !month.matches("\\d{4}-\\d{2}")) return u.month;
        try {
            java.time.YearMonth.parse(month);
            return month;
        } catch (Exception e) {
            return u.month;
        }
    }

    static Transaction findTx(User u, int id) {
        Transaction[] all = Storage.txsOf(u.email);
        for (int i = 0; i < all.length; i++) if (all[i].id == id) return all[i];
        return null;
    }

    static int id(String path) throws ApiError {
        try {
            return Integer.parseInt(path.substring("/api/transactions/".length()));
        } catch (Exception e) {
            throw new ApiError(400, "Invalid transaction id");
        }
    }

    static void applyPlan(User u, JsonObj body) {
        Double inc = num(body, "income");
        if (inc != null) {
            if (inc < 0) throw new ApiError(400, "Income cannot be negative");
            if (inc > 10000000) throw new ApiError(400, "Income is too large");
            u.income = inc;
        }
        Double g = num(body, "goal");
        if (g != null) {
            if (g < 0 || g > 90) throw new ApiError(400, "Savings goal must be between 0 and 90");
            u.goal = (int) Math.round(g);
        }
        String mon = str(body, "month");
        if (mon != null && mon.matches("\\d{4}-\\d{2}")) u.month = mon;
        String cur = str(body, "currency");
        if (cur != null) {
            boolean supported = false;
            for (String c : new String[]{"BDT", "MYR", "SGD", "USD", "INR", "EUR", "GBP"})
                if (c.equals(cur)) supported = true;
            if (!supported) throw new ApiError(400, "Unsupported currency");
            u.currency = cur;
        }
        Storage.saveUsers();
    }

    static Double num(JsonObj m, String key) {
        Object v = m.get(key);
        if (v instanceof Double) return (Double) v;
        if (v instanceof String) {
            try { return Double.parseDouble((String) v); } catch (Exception e) { return null; }
        }
        return null;
    }

    static double numOr400(JsonObj m, String key) {
        Double v = num(m, key);
        if (v == null) throw new ApiError(400, "Amount must be a number");
        return v;
    }

    static String str(JsonObj m, String key) {
        Object v = m.get(key);
        return v instanceof String ? (String) v : null;
    }

    static String header(HttpExchange ex, String name) {
        String v = ex.getRequestHeaders().getFirst(name);
        return v == null ? "" : v;
    }

    static String query(HttpExchange ex, String key) {
        String q = ex.getRequestURI().getQuery();
        if (q == null) return null;
        for (String pair : q.split("&")) {
            String[] kv = pair.split("=", 2);
            if (kv[0].equals(key)) return kv.length > 1 ? kv[1] : "";
        }
        return null;
    }

    /* AI advice endpoint: goes through AIHelper.ask, logs the reply,
       falls back to rule-based tips when AI is unavailable. */
    static JsonObj aiAdvice(User u, String month) {
        month = validMonth(u, month);
        JsonObj s = SummaryService.summary(u, month);
        StringBuilder sb = new StringBuilder();
        JsonObj plan = (JsonObj) s.get("plan");
        sb.append("Month: ").append(month).append("\n");
        sb.append("Income: ").append(plan.get("income")).append("\n");
        sb.append("Total spent: ").append(s.get("spent")).append("\n");
        sb.append("Remaining: ").append(s.get("remaining")).append("\n");
        sb.append("Needs: ").append(s.get("needs")).append("  Wants: ").append(s.get("wants")).append("\n");
        sb.append("Categories:\n");
        JsonArr cats = (JsonArr) s.get("categories");
        for (int i = 0; i < cats.size(); i++) {
            JsonObj c = (JsonObj) cats.get(i);
            sb.append("  ").append(c.get("name")).append(": ").append(c.get("amount"))
              .append(" (").append(c.get("pct")).append("%)\n");
        }
        JsonObj biggest = (JsonObj) s.get("biggest");
        if (biggest != null) sb.append("Biggest expense: ").append(biggest.get("name")).append(" ").append(biggest.get("amount")).append("\n");

        String prompt = "You are a student budget helper. Here is my monthly expense summary.\n"
                + "Give me 3 short, specific saving tips based on the numbers.\n\n" + sb;
        JsonObj out = new JsonObj();
        try {
            AIHelper ai = new AIHelper();
            String reply = ai.ask(prompt);
            Storage.logAi(u.email, "saving advice for " + month, reply);
            out.put("source", "ai");
            out.put("reply", reply);
        } catch (AIServiceException e) {
            String fallback = "AI is unavailable right now (" + e.getMessage() + "). Rule-based tips instead:\n"
                + "1. Trim your largest category by 10% this month.\n"
                + "2. Cook at home twice a week instead of eating out.\n"
                + "3. Review every FLAGGED expense - they add up fast.";
            Storage.logAi(u.email, "saving advice for " + month, "AI unavailable, fallback shown: " + e.getMessage());
            out.put("source", "fallback");
            out.put("reply", fallback);
            out.put("reason", e.getMessage());
        }
        out.put("month", month);
        return out;
    }

    static void serveFrontend(HttpExchange ex, String fileName) throws java.io.IOException {
        Path file = FRONTEND.getParent().resolve(fileName);
        if (!Files.exists(file)) {
            byte[] msg = ("Frontend file not found: " + fileName).getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "text/plain; charset=utf-8");
            ex.sendResponseHeaders(404, msg.length);
            ex.getResponseBody().write(msg);
            ex.close();
            return;
        }
        byte[] html = Files.readAllBytes(file);
        String type = fileName.endsWith(".css") ? "text/css; charset=utf-8"
                    : fileName.endsWith(".js") ? "application/javascript; charset=utf-8"
                    : "text/html; charset=utf-8";
        ex.getResponseHeaders().add("Content-Type", type);
        ex.getResponseHeaders().add("Cache-Control", "no-store");
        ex.sendResponseHeaders(200, html.length);
        ex.getResponseBody().write(html);
        ex.close();
    }

    static void reply(HttpExchange ex, int status, JsonObj payload) throws java.io.IOException {
        byte[] out = Json.write(payload).getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
        ex.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
        ex.getResponseHeaders().add("Cache-Control", "no-store");
        ex.sendResponseHeaders(status, out.length);
        OutputStream os = ex.getResponseBody();
        os.write(out);
        os.close();
    }
}
