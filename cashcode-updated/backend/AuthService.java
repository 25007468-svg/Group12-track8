/* Registration, login and OTP rules. Passwords are stored as
   SHA-256(salt + password) - never in plain text.
   Replies are built with JsonObj (plain arrays; course rule:
   no java.util collections). */
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;

public class AuthService {

    static final SecureRandom RANDOM = new SecureRandom();

    static boolean validEmail(String email) {
        return email != null && email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$") && email.length() <= 120;
    }

    static boolean validPassword(String password) {
        return password != null && password.length() >= 6 && password.length() <= 100;
    }

    /* Sign up: create an empty account and send a verification OTP.
       When email is unavailable the code is in devCode. */
    static JsonObj register(String email, String password) {
        if (!validEmail(email)) throw new ApiError(400, "Please enter a valid email address");
        if (!validPassword(password)) throw new ApiError(400, "Password must be at least 6 characters");
        if (Storage.findUser(email) != null) throw new ApiError(400, "This email is already registered - please log in");
        String salt = randomSalt();
        Student u = new Student(email.toLowerCase(), hash(password, salt), salt, false,
                0, "MYR", 20, currentMonth(), Instant.now().toString());
        Storage.addUser(u);
        return sendOtp(u.email, "Account created. We sent a 6-digit code to " + u.email + " to verify it.");
    }

    /* Login step 1: check credentials, send a fresh OTP. */
    static JsonObj login(String email, String password) {
        if (!validEmail(email) || !validPassword(password)) throw new ApiError(400, "Invalid email or password format");
        User u = Storage.findUser(email);
        if (u == null) throw new ApiError(400, "No account with this email - please sign up first");
        if (!hash(password, u.salt).equals(u.hash)) throw new ApiError(400, "Wrong password");
        return sendOtp(u.email, "Code sent to " + u.email + ". Enter it to finish logging in.");
    }

    /* OTP check: verifies the account on first use, then opens a 24h session. */
    static JsonObj verifyOtp(String email, String code) {
        if (code == null || !code.matches("\\d{6}")) throw new ApiError(400, "Enter the 6-digit code");
        User u = Storage.findUser(email);
        if (u == null) throw new ApiError(400, "Unknown account");
        if (!Storage.consumeOtp(email, code)) throw new ApiError(400, "Wrong or expired code - request a new one");
        Storage.setVerified(email);
        String token = Storage.createSession(email);
        JsonObj out = new JsonObj();
        out.put("ok", true);
        out.put("token", token);
        out.put("email", u.email);
        out.put("role", u.getRole());
        return out;
    }

    /* TEMPORARY DEMO BYPASS: opens a session without OTP so the
       dashboard can be shown without logging in. Remove before
       final submission. */
    static JsonObj demoLogin() {
        String demoEmail = "demo@cashcode.app";
        User u = Storage.findUser(demoEmail);
        if (u == null) {
            u = new Student(demoEmail, hash("demo123", randomSalt()), "", true,
                    1200, "MYR", 20, currentMonth(), Instant.now().toString());
            Storage.addUser(u);
            ExpenseManager.seedDemo(u);
        }
        String token = Storage.createSession(demoEmail);
        JsonObj out = new JsonObj();
        out.put("ok", true);
        out.put("token", token);
        out.put("email", u.email);
        out.put("role", u.getRole());
        out.put("demo", true);
        return out;
    }

    static JsonObj resendOtp(String email) {
        User u = Storage.findUser(email);
        if (u == null) throw new ApiError(400, "Unknown account");
        return sendOtp(u.email, "A new code was sent to " + email + ".");
    }

    static JsonObj sendOtp(String email, String message) {
        String code = String.format("%06d", RANDOM.nextInt(1000000));
        Storage.saveOtp(email, code);
        boolean sent = EmailService.sendOtp(email, code);
        JsonObj out = new JsonObj();
        out.put("ok", true);
        out.put("message", message);
        out.put("email", email);
        if (!sent) {
            out.put("devCode", code); // DEV mode only: no smtp-config.txt found
        }
        return out;
    }

    static String randomSalt() {
        byte[] b = new byte[16];
        RANDOM.nextBytes(b);
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format("%02x", x));
        return s.toString();
    }

    static String hash(String password, String salt) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest((salt + password).getBytes(StandardCharsets.UTF_8));
            StringBuilder s = new StringBuilder();
            for (byte x : d) s.append(String.format("%02x", x));
            return s.toString();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    static String currentMonth() {
        return LocalDate.now().toString().substring(0, 7);
    }
}
