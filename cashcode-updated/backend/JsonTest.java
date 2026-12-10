public class JsonTest {
    public static void main(String[] a) throws Exception {
        String body = "{\"name\":\"array test\",\"category\":\"Food\",\"date\":\"2026-12-09\",\"method\":\"Cash\",\"amount\":10.5}";
        System.out.println("parsing: " + body);
        Object o = Json.parse(body);
        System.out.println("parsed class: " + o.getClass().getName());
        JsonObj m = (JsonObj) o;
        System.out.println("amount = " + m.get("amount") + " (" + m.get("amount").getClass().getName() + ")");
        System.out.println("DONE");
    }
}