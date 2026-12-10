/* One expense record, with text-file conversion (see README). */
public class Transaction {
    int id;
    String userEmail, name, category, date, method;
    double amount;
    boolean flagged;

    Transaction(int id, String userEmail, String name, String category,
                String date, String method, double amount, boolean flagged) {
        this.id = id;
        this.userEmail = userEmail;
        this.name = name;
        this.category = category;
        this.date = date;
        this.method = method;
        this.amount = amount;
        this.flagged = flagged;
    }

    String toFileLine() {
        return id + "|" + userEmail + "|" + name + "|" + category + "|" + date
             + "|" + method + "|" + amount + "|" + (flagged ? "1" : "0");
    }

    static Transaction fromFileLine(String line) {
        String[] p = line.split("\\|", -1);
        if (p.length < 8) return null;
        try {
            return new Transaction(Integer.parseInt(p[0]), p[1], p[2], p[3],
                    p[4], p[5], Double.parseDouble(p[6]), p[7].equals("1"));
        } catch (Exception e) {
            return null;
        }
    }

    String getMonth() { return date.substring(0, 7); }
}
