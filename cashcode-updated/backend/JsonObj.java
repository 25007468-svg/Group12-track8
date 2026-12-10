/* A minimal JSON object built on PLAIN ARRAYS with an int counter.
   COURSE RULE: no java.util collections anywhere - this replaces the
   HashMap/LinkedHashMap that used to carry reply data. */
public class JsonObj {

    String[] keys = new String[16];
    Object[] vals = new Object[16];
    int count = 0;                    // how many entries are stored

    /* Grow both arrays by doubling (still plain arrays, just larger). */
    void ensure() {
        if (count == keys.length) {
            String[] k2 = new String[keys.length * 2];
            Object[] v2 = new Object[vals.length * 2];
            for (int i = 0; i < count; i++) { k2[i] = keys[i]; v2[i] = vals[i]; }
            keys = k2;
            vals = v2;
        }
    }

    /* Add or update one key. Returns this so calls can be chained. */
    public JsonObj put(String key, Object value) {
        for (int i = 0; i < count; i++) {
            if (keys[i].equals(key)) { vals[i] = value; return this; }
        }
        ensure();
        keys[count] = key;
        vals[count] = value;
        count++;
        return this;
    }

    /* Value for a key, or null when the key is absent. */
    public Object get(String key) {
        for (int i = 0; i < count; i++) if (keys[i].equals(key)) return vals[i];
        return null;
    }

    public boolean has(String key) { return get(key) != null; }

    /* Compact builder for small replies: JsonObj.of("ok", true, "email", e). */
    public static JsonObj of(Object... kv) {
        JsonObj o = new JsonObj();
        for (int i = 0; i + 1 < kv.length; i += 2) o.put((String) kv[i], kv[i + 1]);
        return o;
    }
}
