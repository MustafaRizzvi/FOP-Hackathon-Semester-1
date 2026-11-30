package campus.model;

import java.math.BigDecimal;

public final class Money {
  public static final long MAX = 99_999_999L;

  private Money() {}

  public static long parse(String text, String field) throws ValidationException {
    String value = text == null ? "" : text.strip();
    if (!value.matches("[0-9]{1,20}(\\.[0-9]{1,2})?"))
      throw new ValidationException(
          field, "Enter an RM amount from 0 to 999,999.99 with up to two decimal places.");
    BigDecimal decimal = new BigDecimal(value);
    if (decimal.compareTo(BigDecimal.valueOf(MAX, 2)) > 0)
      throw new ValidationException(field, "The maximum is RM 999,999.99.");
    return decimal.movePointRight(2).longValueExact();
  }

  public static String digits(long sen) {
    return BigDecimal.valueOf(sen, 2).toPlainString();
  }

  public static String rm(long sen) {
    return "RM " + digits(sen);
  }
}
