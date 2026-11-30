package campus.model;

public final class ValidationException extends Exception {
  public final String field;

  public ValidationException(String field, String message) {
    super(message);
    this.field = field;
  }
}
