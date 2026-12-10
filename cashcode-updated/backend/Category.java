/* Category definitions: names, Need/Want type and valid payment methods. */
public class Category {

    public static final String[] NAMES = {
        "Housing", "Food", "Bills", "Transport", "Education",
        "Shopping", "Entertainment", "Other"
    };
    public static final String[] TYPES = {
        "Need", "Need", "Need", "Need", "Need", "Want", "Want", "Want"
    };
    public static final String[] METHODS = {
        "Debit card", "E-wallet", "Cash", "Credit card", "Bank transfer"
    };

    static int indexOf(String name) {
        for (int i = 0; i < NAMES.length; i++) {
            if (NAMES[i].equals(name)) return i;
        }
        return -1;
    }

    static String typeOf(String name) {
        int i = indexOf(name);
        return i < 0 ? "Want" : TYPES[i];
    }

    static boolean validMethod(String method) {
        for (int i = 0; i < METHODS.length; i++) {
            if (METHODS[i].equals(method)) return true;
        }
        return false;
    }
}
