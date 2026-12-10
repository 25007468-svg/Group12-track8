/* Abstract parent for the two user roles; Student and Administrator
   override getRole() and describe() (inheritance + polymorphism). */
public abstract class User {
    String email, hash, salt, createdAt;
    boolean verified;
    double income;
    String currency;
    int goal;
    String month;          // month the user is currently viewing (YYYY-MM)

    User(String email, String hash, String salt, boolean verified, double income,
         String currency, int goal, String month, String createdAt) {
        this.email = email;
        this.hash = hash;
        this.salt = salt;
        this.verified = verified;
        this.income = income;
        this.currency = currency;
        this.goal = goal;
        this.month = month;
        this.createdAt = createdAt;
    }

    String getEmail() { return email; }
    String getHash() { return hash; }
    String getSalt() { return salt; }
    boolean isVerified() { return verified; }
    void setVerified(boolean v) { verified = v; }

    abstract String getRole();
    abstract String describe();
}
