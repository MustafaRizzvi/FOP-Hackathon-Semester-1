package campus.model;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Arrays;

public final class Plan {
  public enum Mode {
    WALK,
    CYCLE,
    BUS,
    RAIL,
    CAR
  }

  public final YearMonth month;
  public final long allowance, rent, commute;
  public final Mode mode;
  public final int minutes, slotCount;
  public final String categories, tags;
  public final boolean acknowledged;
  private final LocalDate[] slots;

  public Plan(
      YearMonth month,
      long allowance,
      long rent,
      Mode mode,
      long commute,
      int minutes,
      String categories,
      String tags,
      LocalDate[] dates,
      int count,
      boolean acknowledged)
      throws ValidationException {
    checkAmount(allowance, "Allowance");
    checkAmount(rent, "Rent");
    checkAmount(commute, "Commute cost");
    if (month == null || mode == null)
      throw new ValidationException("Mode", "Choose a month and commute mode.");
    if (minutes < 0 || minutes > 1440)
      throw new ValidationException("Minutes", "Enter 0 to 1,440 whole minutes.");
    validateList(categories, "Food categories");
    validateList(tags, "Dietary tags");
    if (count < 0 || count > dates.length || count > month.lengthOfMonth())
      throw new ValidationException("Dates", "Invalid number of campus dates.");
    slots = Arrays.copyOf(dates, count);
    for (LocalDate date : slots)
      if (date == null || !month.equals(YearMonth.from(date)))
        throw new ValidationException("Dates", "All dates must fall within the plan month.");
    Arrays.sort(slots);
    for (int i = 1; i < count; i++)
      if (slots[i].equals(slots[i - 1]))
        throw new ValidationException("Dates", "Select each date only once.");
    this.month = month;
    this.allowance = allowance;
    this.rent = rent;
    this.mode = mode;
    this.commute = commute;
    this.minutes = minutes;
    this.categories = categories;
    this.tags = tags;
    this.slotCount = count;
    this.acknowledged = acknowledged;
  }

  private static void checkAmount(long amount, String field) throws ValidationException {
    if (amount < 0 || amount > Money.MAX)
      throw new ValidationException(field, "Amount outside the accepted range.");
  }

  private static void validateList(String csv, String field) throws ValidationException {
    if (csv == null || !csv.matches("[A-Z][A-Z0-9_]*(,[A-Z][A-Z0-9_]*)*"))
      throw new ValidationException(field, "Choose Any or one or more preferences.");
    String[] values = csv.split(",");
    for (int i = 0; i < values.length; i++) {
      if (values.length > 1 && values[i].equals("ANY"))
        throw new ValidationException(field, "Choose Any by itself.");
      for (int j = 0; j < i; j++)
        if (values[i].equals(values[j]))
          throw new ValidationException(field, "Duplicate preference.");
    }
  }

  public LocalDate slot(int i) {
    return slots[i];
  }

  public boolean hasSlot(LocalDate date) {
    return Arrays.binarySearch(slots, date) >= 0;
  }

  public Plan acknowledge() throws ValidationException {
    return new Plan(
        month, allowance, rent, mode, commute, minutes, categories, tags, slots, slotCount, true);
  }
}
