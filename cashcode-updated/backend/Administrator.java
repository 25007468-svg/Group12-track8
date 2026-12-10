/* Administrator role: manages accounts and reviews every user's expenses. */
public class Administrator extends User {

    Administrator(String email, String hash, String salt, boolean verified, double income,
                  String currency, int goal, String month, String createdAt) {
        super(email, hash, salt, verified, income, currency, goal, month, createdAt);
    }

    @Override
    String getRole() { return "ADMIN"; }

    @Override
    String describe() { return "Administrator account " + email + " - manages users and reviews all expenses."; }
}
