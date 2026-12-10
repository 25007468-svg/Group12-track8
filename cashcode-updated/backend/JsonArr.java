/* A minimal JSON array built on a PLAIN OBJECT ARRAY with an int counter.
   COURSE RULE: no java.util collections anywhere - this replaces the
   ArrayList that used to carry reply lists. */
public class JsonArr {

    Object[] items = new Object[16];
    int count = 0;                    // how many elements are stored

    void ensure() {
        if (count == items.length) {
            Object[] bigger = new Object[items.length * 2];
            for (int i = 0; i < count; i++) bigger[i] = items[i];
            items = bigger;
        }
    }

    public void add(Object v) {
        ensure();
        items[count++] = v;
    }

    public int size() { return count; }

    public Object get(int i) { return items[i]; }
}
