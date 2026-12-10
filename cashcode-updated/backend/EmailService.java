/* Sends OTP emails via Gmail SMTP using backend smtp-config.txt:
     yourgmail@gmail.com|16-character-app-password
   Without that file it runs in DEV mode: prints the code to the server
   console and reports devCode to the caller (handy for the demo). */
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Base64;

public class EmailService {

    static final Path CONFIG = Paths.get("smtp-config.txt");

    static String[] readConfig() {
        try {
            if (!Files.exists(CONFIG)) return null;
            String line = Files.readString(CONFIG, StandardCharsets.UTF_8).trim();
            if (line.isBlank()) return null;
            String[] p = line.split("\\|", -1);
            if (p.length < 2 || p[0].isBlank() || p[1].isBlank()) return null;
            return p;
        } catch (Exception e) {
            return null;
        }
    }

    /* true = email sent; false = DEV mode printed the code instead. */
    static boolean sendOtp(String to, String code) {
        String[] cfg = readConfig();
        if (cfg == null) {
            System.out.println("=====================================================");
            System.out.println("DEV MODE - no smtp-config.txt found.");
            System.out.println("OTP for " + to + " is: " + code);
            System.out.println("=====================================================");
            return false;
        }
        try {
            String from = cfg[0].trim();
            String appPassword = cfg[1].trim();

            javax.net.ssl.SSLSocketFactory f = (javax.net.ssl.SSLSocketFactory) javax.net.ssl.SSLSocketFactory.getDefault();
            try (javax.net.ssl.SSLSocket socket = (javax.net.ssl.SSLSocket) f.createSocket()) {
                /* fail fast instead of hanging the request if Gmail stalls */
                socket.connect(new java.net.InetSocketAddress("smtp.gmail.com", 465), 15000);
                socket.setSoTimeout(20000);
                BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                PrintWriter out = new PrintWriter(new java.io.OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true);

                expect(in, "220");
                out.println("EHLO cashcode");
                expect(in, "250");
                out.println("AUTH LOGIN");
                expect(in, "334");
                out.println(Base64.getEncoder().encodeToString(from.getBytes(StandardCharsets.UTF_8)));
                expect(in, "334");
                out.println(Base64.getEncoder().encodeToString(appPassword.getBytes(StandardCharsets.UTF_8)));
                expect(in, "235");
                out.println("MAIL FROM:<" + from + ">");
                expect(in, "250");
                out.println("RCPT TO:<" + to + ">");
                expect(in, "250");
                out.println("DATA");
                expect(in, "354");
                String body = "Your CashCode verification code is: " + code
                    + "\r\nIt is valid for 5 minutes.\r\nIf you did not request it, ignore this email.";
                out.print("From: CashCode <" + from + ">\r\n"
                    + "To: <" + to + ">\r\n"
                    + "Subject: CashCode verification code: " + code + "\r\n"
                    + "MIME-Version: 1.0\r\n"
                    + "Content-Type: text/plain; charset=UTF-8\r\n"
                    + "\r\n"
                    + body + "\r\n.\r\n");
                out.flush();   /* print() does not auto-flush: without this the mail never reaches Gmail */
                expect(in, "250");
                out.println("QUIT");
            }
            return true;
        } catch (Exception e) {
            System.out.println("OTP email to " + to + " failed: " + e.getMessage());
            System.out.println("DEV fallback - OTP for " + to + " is: " + code);
            return false;
        }
    }

    static void expect(BufferedReader in, String prefix) throws Exception {
        String line = in.readLine();
        if (line == null || !line.startsWith(prefix)) {
            throw new Exception("SMTP expected " + prefix + " but got: " + line);
        }
        while (line != null && line.length() > 3 && line.charAt(3) == '-') {
            line = in.readLine();
        }
    }
}
