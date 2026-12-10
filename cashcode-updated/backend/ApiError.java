/* Thrown by services; the server turns it into a JSON error response. */
public class ApiError extends RuntimeException {
    int status;
    ApiError(int status, String message) {
        super(message);
        this.status = status;
    }
}
