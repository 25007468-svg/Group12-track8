/* All AI requests go through AIHelper and its String ask(String) method.
   java.net.HttpURLConnection for the call, JSON built and read with
   String methods only. The API key comes from config.txt (never from
   source code). Missing key or connection throws AIServiceException. */
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

public class AIHelper {

    static final Path CONFIG_FILE = Paths.get("config.txt");

    private String apiUrl;
    private String apiKey;
    private String model;

    public AIHelper() throws AIServiceException {
        loadConfig();
    }

    /* config.txt format (one per line):
         API_URL=https://...
         API_KEY=...
         MODEL=...           */
    private void loadConfig() throws AIServiceException {
        try {
            if (!Files.exists(CONFIG_FILE)) {
                throw new AIServiceException("config.txt is missing - AI features are unavailable");
            }
            for (String line : Files.readAllLines(CONFIG_FILE, StandardCharsets.UTF_8)) {
                if (line.startsWith("API_URL=")) apiUrl = line.substring(8).trim();
                if (line.startsWith("API_KEY=")) apiKey = line.substring(8).trim();
                if (line.startsWith("MODEL=")) model = line.substring(6).trim();
            }
            if (apiKey == null || apiKey.isBlank() || apiKey.equals("your-key-here")) {
                throw new AIServiceException("no API key in config.txt");
            }
        } catch (IOException e) {
            throw new AIServiceException("could not read config.txt: " + e.getMessage());
        }
    }

    public String ask(String prompt) throws AIServiceException {
        try {
            String body = "{\"model\":\"" + model + "\",\"messages\":[{\"role\":\"user\",\"content\":\""
                        + escape(prompt) + "\"}]}";

            HttpURLConnection conn = (HttpURLConnection) URI.create(apiUrl).toURL().openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(30000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("Authorization", "Bearer " + apiKey);
            java.io.OutputStream os = conn.getOutputStream();
            os.write(body.getBytes(StandardCharsets.UTF_8));
            os.close();

            int status = conn.getResponseCode();
            BufferedReader reader = new BufferedReader(new InputStreamReader(
                    status >= 400 ? conn.getErrorStream() : conn.getInputStream(), StandardCharsets.UTF_8));
            StringBuilder response = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) response.append(line);
            reader.close();

            if (status >= 400) throw new AIServiceException("AI service returned HTTP " + status);
            String content = extractContent(response.toString());
            if (content == null) throw new AIServiceException("could not read the AI reply");
            return content;
        } catch (AIServiceException e) {
            throw e;
        } catch (IOException e) {
            throw new AIServiceException("no connection to the AI service: " + e.getMessage());
        }
    }

    /* Pulls the first "content" value from the JSON reply with String methods. */
    static String extractContent(String json) {
        int key = json.indexOf("\"content\"");
        if (key < 0) return null;
        int start = json.indexOf('"', key + 9);
        if (start < 0) return null;
        StringBuilder b = new StringBuilder();
        for (int i = start + 1; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '\\' && i + 1 < json.length()) {
                char e = json.charAt(++i);
                if (e == 'n') b.append('\n');
                else if (e == 't') b.append('\t');
                else if (e == '"') b.append('"');
                else if (e == '\\') b.append('\\');
                else b.append(e);
            } else if (c == '"') {
                return b.toString();
            } else {
                b.append(c);
            }
        }
        return b.toString();
    }

    static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    }
}
