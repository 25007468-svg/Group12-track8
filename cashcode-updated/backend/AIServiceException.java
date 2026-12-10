/* Custom exception: thrown by AIHelper when the key or connection is
   unavailable. The server catches it and serves fallback advice. */
public class AIServiceException extends Exception {
    public AIServiceException(String message) {
        super(message);
    }
}
