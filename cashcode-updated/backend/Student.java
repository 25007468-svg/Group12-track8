/* Student role: tracks personal expenses. */
public class Student extends User {

    Student(String email, String hash, String salt, boolean verified, double income,
            String currency, int goal, String month, String createdAt) {
        super(email, hash, salt, verified, income, currency, goal, month, createdAt);
    }

    @Override
    String getRole() { return "STUDENT"; }

    @Override
    String describe() { return "Student account " + email + " - tracks personal expenses and savings."; }
}
