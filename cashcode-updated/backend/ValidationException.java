/* COURSE REQUIREMENT: custom exceptions for the invalid situations of the
   project, thrown and caught correctly. This one is a CHECKED exception:
   ExpenseManager.validate() throws it for any bad expense input, and
   CashCodeServer catches it and answers with a clean 400 message instead
   of crashing. (ApiError covers HTTP responses, AIServiceException covers
   the AI fallback - together the three show throw/catch of custom classes.) */
public class ValidationException extends Exception {

    public ValidationException(String message) {
        super(message);
    }
}
