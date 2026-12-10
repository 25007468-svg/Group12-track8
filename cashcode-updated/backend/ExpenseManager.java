/* Expense logic: validation, adding, deleting, the "unusually high" flag
   and demo data seeding. Everything a user sees passes through here.
   Works on the plain Transaction[] array kept in Storage (course rule). */
import java.time.LocalDate;

public class ExpenseManager {

    /* Adds a validated expense for a user and computes its flag.
       Throws the custom checked ValidationException for invalid input
       (course requirement: custom exceptions, thrown and caught). */
    static Transaction add(User u, String name, String category, String date, String method, double amount)
            throws ValidationException {
        validate(name, category, date, method, amount);
        Transaction t = new Transaction(Storage.nextId++, u.email, name.trim(), category, date, method,
                Math.round(amount * 100) / 100.0, false);
        t.flagged = computeFlag(u.email, t);
        Storage.addTx(t);
        return t;
    }

    /* Throws ValidationException (a custom checked exception) when any
     field breaks a business rule; CashCodeServer catches it and shows
     a clean error message instead of crashing. */
    static void validate(String name, String category, String date, String method, double amount)
            throws ValidationException {
        if (name == null || name.trim().length() < 2) throw new ValidationException("Description must be at least 2 characters");
        if (name.trim().length() > 80) throw new ValidationException("Description is too long (max 80 characters)");
        if (name.contains("|")) throw new ValidationException("The '|' character is not allowed");
        if (Category.indexOf(category) < 0) throw new ValidationException("Unknown category");
        if (amount <= 0 || amount > 9999999) throw new ValidationException("Amount must be greater than 0 and not too large");
        if (date == null || !date.matches("\\d{4}-\\d{2}-\\d{2}")) throw new ValidationException("Please pick a valid date");
        if (date.compareTo(LocalDate.now().toString()) > 0) throw new ValidationException("The date cannot be in the future");
        if (method == null || !Category.validMethod(method)) throw new ValidationException("Unknown payment method");
    }

    /* Flag rule: 2.2x the user's category average (min 120), or 150+ when
       fewer than 2 expenses exist in that category. Plain loops only. */
    static boolean computeFlag(String email, Transaction t) {
        Transaction[] all = Storage.txsOf(email);
        double sum = t.amount;
        int peers = 1;
        for (int i = 0; i < all.length; i++) {
            if (all[i].category.equals(t.category) && all[i].id != t.id) {
                sum += all[i].amount;
                peers++;
            }
        }
        if (peers < 2) return t.amount >= 150;
        double avg = sum / peers;
        return t.amount > Math.max(120, avg * 2.2);
    }

    /* Recomputes all flags of one user (used after edits). */
    static void recomputeFlags(String email) {
        boolean changed = false;
        Transaction[] all = Storage.txsOf(email);
        for (int i = 0; i < all.length; i++) {
            boolean f = computeFlag(email, all[i]);
            if (f != all[i].flagged) { all[i].flagged = f; changed = true; }
        }
        if (changed) Storage.saveExpenses();
    }

    /* Sample month so a new account sees a working dashboard right away. */
    static void seedDemo(User u) {
        String[][] demo = {
            {"Room rent share", "Housing", u.month + "-05", "Bank transfer", "200", "0"},
            {"Electricity & water bill", "Bills", u.month + "-06", "E-wallet", "62.50", "0"},
            {"Phone top-up", "Other", u.month + "-15", "E-wallet", "35", "0"},
            {"Hawker lunch", "Food", u.month + "-16", "Cash", "22", "0"},
            {"Textbooks", "Education", u.month + "-17", "Debit card", "86", "0"},
            {"Streaming subscription", "Entertainment", u.month + "-18", "Credit card", "45", "0"},
            {"Grab rides", "Transport", u.month + "-19", "E-wallet", "54.60", "0"},
            {"Weekly groceries", "Food", u.month + "-20", "Debit card", "86", "0"},
            {"Nasi Lemak Kak Wan", "Food", u.month + "-21", "Cash", "12", "0"},
            {"Study materials", "Education", u.month + "-21", "Debit card", "42", "0"},
            {"Online purchase", "Shopping", u.month + "-23", "Debit card", "180", "1"},
            {"Rapid KL pass top-up", "Transport", u.month + "-23", "E-wallet", "6.40", "0"},
            {"Campus Caf\u00E9", "Food", u.month + "-24", "Debit card", "18.50", "0"}
        };
        for (String[] d : demo) {
            Transaction t = new Transaction(Storage.nextId++, u.email, d[0], d[1], d[2], d[3],
                    Double.parseDouble(d[4]), d[5].equals("1"));
            Storage.appendTx(t);
        }
        Storage.saveExpenses();
    }

    static void clearAll(User u) {
        Storage.deleteAllTxsOf(u.email);
        Storage.saveExpenses();
    }
}
