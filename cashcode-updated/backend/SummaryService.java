/* The calculation core: builds the full monthly summary for one user.
   Totals, category shares, daily/weekly series, the 50/30/20 rule,
   the biggest expense and the flagged list all come from here.
   COURSE RULE: every computation runs on plain arrays with int counters;
   the JSON reply is assembled with JsonObj/JsonArr (also plain arrays) -
   no java.util collections are used anywhere in this class. */
import java.time.LocalDate;
import java.time.YearMonth;

public class SummaryService {

    static String symbolOf(String code) {
        String[][] cur = {{"BDT", "\u09F3"}, {"MYR", "RM"}, {"SGD", "S$"}, {"USD", "$"},
                          {"INR", "\u20B9"}, {"EUR", "\u20AC"}, {"GBP", "\u00A3"}};
        for (String[] c : cur) if (c[0].equals(code)) return c[1];
        return "RM";
    }

    static double round2(double v) { return Math.round(v * 100) / 100.0; }

    /* Approximate fixed exchange rates per 1 MYR, used for display conversion.
       Parallel plain arrays instead of a Map (course rule). */
    static final String[] RATE_CODES = {"MYR", "BDT", "SGD", "USD", "INR", "EUR", "GBP"};
    static final double[] RATE_VALUES = {1.0, 27.8, 0.32, 0.24, 20.1, 0.22, 0.19};

    /* Keys in the summary payload that hold money and must be converted
       (plain String array searched with a loop instead of a HashSet). */
    private static final String[] MONEY_KEYS = {
            "amount", "income", "spent", "remaining", "avgPerDay", "safePerDay",
            "saved", "needs", "wants", "avgPeers"};

    static boolean moneyKey(String k) {
        for (int i = 0; i < MONEY_KEYS.length; i++) if (MONEY_KEYS[i].equals(k)) return true;
        return false;
    }

    static double rateOf(String code) {
        for (int i = 0; i < RATE_CODES.length; i++) if (RATE_CODES[i].equals(code)) return RATE_VALUES[i];
        return 1.0;
    }

    /* Recursively converts every monetary value in the payload to the display currency. */
    static void convertAll(Object node, double rate) {
        if (rate == 1.0) return;
        if (node instanceof JsonObj) {
            JsonObj o = (JsonObj) node;
            for (int i = 0; i < o.count; i++) {
                Object v = o.vals[i];
                if (v instanceof Double && moneyKey(o.keys[i])) o.vals[i] = round2((Double) v * rate);
                else convertAll(v, rate);
            }
        } else if (node instanceof JsonArr) {
            JsonArr a = (JsonArr) node;
            for (int i = 0; i < a.count; i++) convertAll(a.items[i], rate);
        }
    }

    /* Builds the summary the frontend renders. All numbers come from Java.
       Amounts are stored in MYR (base currency); the summary converts every
       monetary value to the user's chosen display currency before returning. */
    static JsonObj summary(User u, String month) {
        String today = LocalDate.now().toString();

        /* the user's transactions for this month, as a plain right-sized array */
        Transaction[] all = Storage.txsOf(u.email);
        Transaction[] monthTx = new Transaction[all.length];
        int n = 0;
        for (int i = 0; i < all.length; i++) {
            if (all[i].date.substring(0, 7).equals(month)) monthTx[n++] = all[i];
        }
        sortTxByDateDesc(monthTx, n);

        double spent = 0;
        for (int i = 0; i < n; i++) spent += monthTx[i].amount;
        spent = round2(spent);
        double remaining = round2(u.income - spent);

        YearMonth ym = YearMonth.parse(month);
        int daysInMonth = ym.lengthOfMonth();
        int daysElapsed;
        if (month.equals(today.substring(0, 7))) daysElapsed = Math.min(daysInMonth, LocalDate.now().getDayOfMonth());
        else daysElapsed = (month + "-02").compareTo(today) < 0 ? daysInMonth : 1;
        int daysLeft = Math.max(0, daysInMonth - daysElapsed);

        double needs = 0;
        for (int i = 0; i < n; i++) if (Category.typeOf(monthTx[i].category).equals("Need")) needs += monthTx[i].amount;
        needs = round2(needs);
        double wants = round2(spent - needs);
        double saved = round2(Math.max(0, u.income - spent));

        /* category sums in a plain double[] indexed like Category.NAMES;
           the non-empty ones go into parallel arrays, sorted by hand */
        String[] catNames = Category.NAMES;
        double[] catSums = new double[catNames.length];
        for (int i = 0; i < n; i++) catSums[Category.indexOf(monthTx[i].category)] += monthTx[i].amount;
        String[] usedNames = new String[catNames.length];
        double[] usedSums = new double[catNames.length];
        int usedCount = 0;
        for (int i = 0; i < catNames.length; i++) {
            if (catSums[i] > 0) {
                usedNames[usedCount] = catNames[i];
                usedSums[usedCount] = round2(catSums[i]);
                usedCount++;
            }
        }
        /* hand-written insertion sort: biggest amount first */
        for (int i = 1; i < usedCount; i++) {
            String kn = usedNames[i];
            double ka = usedSums[i];
            int j = i - 1;
            while (j >= 0 && usedSums[j] < ka) {
                usedNames[j + 1] = usedNames[j];
                usedSums[j + 1] = usedSums[j];
                j--;
            }
            usedNames[j + 1] = kn;
            usedSums[j + 1] = ka;
        }
        JsonArr categories = new JsonArr();
        for (int i = 0; i < usedCount; i++) {
            JsonObj cm = new JsonObj();
            cm.put("name", usedNames[i]);
            cm.put("type", Category.typeOf(usedNames[i]));
            cm.put("amount", usedSums[i]);
            cm.put("pct", spent > 0 ? (int) Math.round(usedSums[i] / spent * 100) : 0);
            categories.add(cm);
        }

        // daily series for the month
        double[] monthTotals = new double[daysInMonth + 1];
        for (int i = 0; i < all.length; i++) {
            if (all[i].date.substring(0, 7).equals(month))
                monthTotals[Integer.parseInt(all[i].date.substring(8))] += all[i].amount;
        }
        JsonArr daily = new JsonArr();
        for (int day = 1; day <= daysInMonth; day++) {
            JsonObj d = new JsonObj();
            d.put("date", month + "-" + String.format("%02d", day));
            d.put("amount", round2(monthTotals[day]));
            daily.add(d);
        }

        // last 7 days ending at the newest expense of the month
        String weekEnd = n == 0 ? month + "-01" : monthTx[0].date;
        LocalDate end = LocalDate.parse(weekEnd);
        JsonArr week = new JsonArr();
        for (int i = 6; i >= 0; i--) {
            LocalDate d = end.minusDays(i);
            double amount = 0;
            for (int j = 0; j < all.length; j++) {
                if (all[j].date.equals(d.toString())) amount += all[j].amount;
            }
            JsonObj w = new JsonObj();
            w.put("date", d.toString());
            w.put("amount", round2(amount));
            week.add(w);
        }

        // biggest expense + flagged list
        Transaction biggest = null;
        for (int i = 0; i < n; i++) {
            if (biggest == null || monthTx[i].amount > biggest.amount) biggest = monthTx[i];
        }
        JsonArr flagged = new JsonArr();
        for (int i = 0; i < n; i++) {
            if (!monthTx[i].flagged) continue;
            double avg = 0;
            int m = 0;
            for (int j = 0; j < n; j++) {
                if (monthTx[j].category.equals(monthTx[i].category) && monthTx[j].id != monthTx[i].id) {
                    avg += monthTx[j].amount;
                    m++;
                }
            }
            JsonObj f = new JsonObj();
            f.put("id", monthTx[i].id);
            f.put("name", monthTx[i].name);
            f.put("category", monthTx[i].category);
            f.put("amount", round2(monthTx[i].amount));
            f.put("date", monthTx[i].date);
            f.put("avgPeers", m > 0 ? (Object) round2(avg / m) : null);
            flagged.add(f);
        }

        /* JSON reply payload (view layer; every number above came from arrays) */
        JsonArr txMaps = new JsonArr();
        for (int i = 0; i < n; i++) txMaps.add(txMap(monthTx[i]));

        JsonObj out = new JsonObj();
        JsonObj plan = new JsonObj();
        plan.put("income", round2(u.income));
        plan.put("currency", u.currency);
        plan.put("symbol", symbolOf(u.currency));
        plan.put("goal", u.goal);
        plan.put("month", month);
        out.put("plan", plan);
        out.put("today", today);
        out.put("daysInMonth", daysInMonth);
        out.put("daysElapsed", daysElapsed);
        out.put("daysLeft", daysLeft);
        out.put("transactions", txMaps);
        out.put("spent", spent);
        out.put("spentPct", u.income > 0 ? (Object) (int) Math.round(spent / u.income * 100) : null);
        out.put("remaining", remaining);
        out.put("savingsRate", u.income > 0 ? (int) Math.round(Math.max(0, remaining) / u.income * 100) : 0);
        out.put("avgPerDay", daysElapsed > 0 ? round2(spent / daysElapsed) : 0);
        out.put("safePerDay", daysLeft > 0 ? (Object) round2(Math.max(0, remaining) / daysLeft) : null);
        out.put("categories", categories);
        out.put("daily", daily);
        out.put("week", week);
        out.put("needs", needs);
        out.put("wants", wants);
        out.put("saved", saved);
        out.put("needsPct", u.income > 0 ? (int) Math.round(needs / u.income * 100) : 0);
        out.put("wantsPct", u.income > 0 ? (int) Math.round(wants / u.income * 100) : 0);
        out.put("savedPct", u.income > 0 ? (int) Math.round(saved / u.income * 100) : 0);
        /* txMap() builds a fresh object, so biggest shares no object with the
           transaction list and the display conversion can never double it. */
        out.put("biggest", biggest != null ? txMap(biggest) : null);
        out.put("flagged", flagged);
        convertAll(out, rateOf(u.currency));
        return out;
    }

    /* Insertion sort on a plain array: newest date first, ties broken by
       bigger amount. Written by hand (course requirement: arrays + loops). */
    static void sortTxByDateDesc(Transaction[] a, int n) {
        for (int i = 1; i < n; i++) {
            Transaction key = a[i];
            int j = i - 1;
            while (j >= 0 && (a[j].date.compareTo(key.date) < 0
                    || (a[j].date.equals(key.date) && a[j].amount < key.amount))) {
                a[j + 1] = a[j];
                j--;
            }
            a[j + 1] = key;
        }
    }

    static JsonObj txMap(Transaction t) {
        JsonObj m = new JsonObj();
        m.put("id", t.id);
        m.put("name", t.name);
        m.put("category", t.category);
        m.put("type", Category.typeOf(t.category));
        m.put("date", t.date);
        m.put("method", t.method);
        m.put("amount", round2(t.amount));
        m.put("flagged", t.flagged);
        return m;
    }

    /* CSV export: built in Java from the plain transaction array, saved to
       data/reports/ (course requirement: generated reports go to file) and
       returned so the frontend can download it. Amounts are converted to the
       user's display currency, same as the dashboard. */
    static String csv(User u, String month) {
        double rate = rateOf(u.currency);
        Transaction[] tx = Storage.txsOf(u.email);
        double total = 0;
        StringBuilder b = new StringBuilder();
        b.append("Description,Category,Type,Date,Payment method,Amount (").append(u.currency).append(")\n");
        for (int i = 0; i < tx.length; i++) {
            if (!tx[i].date.substring(0, 7).equals(month)) continue;
            double amount = round2(tx[i].amount * rate);
            total += amount;
            b.append(csvCell(tx[i].name)).append(",")
             .append(csvCell(tx[i].category)).append(",")
             .append(csvCell(Category.typeOf(tx[i].category))).append(",")
             .append(csvCell(tx[i].date)).append(",")
             .append(csvCell(tx[i].method)).append(",")
             .append(String.format("%.2f", amount)).append("\n");
        }
        b.append("TOTAL,,,,,").append(String.format("%.2f", total)).append("\n");
        Storage.saveReport("expenses-" + u.email + "-" + month + ".csv", b.toString());
        return b.toString();
    }

    private static String csvCell(String v) {
        return '"' + String.valueOf(v).replace("\"", "\"\"") + '"';
    }
}
