package campus.service;

import campus.io.StorageException;
import campus.model.*;
import campus.model.MealItem.CatalogueItem;
import campus.service.MealFinder.MealPlan;
import campus.service.MealFinder.Taste;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;

/** Companion snapshot in the locked ledger directory. Confirmed spending belongs to LedgerService. */
public final class WeeklyMeals {
  public record Meal(String key, LocalDate day, String outlet, String items, long estimate, boolean freeEaten) {
    String description() {
      String label = outlet + " · " + items.lines().findFirst().orElse("").split("  ·  ", 2)[0];
      String suffix = " [" + key + "]";
      return label.substring(0, label.offsetByCodePoints(0,
          Math.min(120 - suffix.length(), label.codePointCount(0, label.length())))) + suffix;
    }
  }
  public record Week(Meal[] meals, long estimate, long awaiting, long foodSpent) {}
  private final LedgerService ledger;
  private final Path file;
  private final YearMonth month;
  private Meal[] meals = new Meal[8];
  private int count;
  private Taste[] likes = new Taste[0];

  public WeeklyMeals(LedgerService ledger, Path directory) throws StorageException {
    this.ledger = ledger;
    month = YearMonth.from(ledger.today());
    file = directory.resolve("meal-planner-" + month + ".txt");
    load();
  }

  public Taste[] likes() { return likes.clone(); }

  public synchronized void saveLikes(Taste[] selected) throws StorageException {
    Taste[] candidate = selected.clone();
    write(meals, count, candidate);
    likes = candidate;
  }

  public synchronized Meal schedule(LocalDate day, String outlet, MealPlan draft)
      throws StorageException, ValidationException {
    if (day == null || !month.equals(YearMonth.from(day)) || day.isBefore(ledger.today()))
      throw invalid("Choose today or a later date in the active budget month.");
    if (draft.count() == 0 || draft.totalSen() > Money.MAX || outlet == null || outlet.isBlank())
      throw invalid("Choose a meal with a listed total within the expense limit.");
    StringBuilder items = new StringBuilder();
    for (int i = 0; i < draft.count(); i++) {
      var line = draft.line(i);
      if (i > 0) items.append('\n');
      items.append(line.quantity()).append(" × ").append(line.item().name())
          .append("  ·  ").append(line.item().priceLabel()).append(" each  ·  ")
          .append(Money.rm(line.subtotalSen()));
    }
    Meal meal = new Meal(UUID.randomUUID().toString(), day, outlet, items.toString(), draft.totalSen(), false);
    Meal[] next = Arrays.copyOf(meals, count == meals.length ? count * 2 : meals.length);
    next[count] = meal;
    write(next, count + 1, likes);
    meals = next;
    count++;
    return meal;
  }

  /** The first revision retains the planner key even after a subsequent ledger correction. */
  public Expense receipt(Meal meal) {
    MonthData data = ledger.data();
    for (int i = 0; i < data.revisionCount(); i++) {
      Expense e = data.row(i);
      if (e.revision == 1 && e.description.equals(meal.description()))
        return data.latest(e.id);
    }
    return null;
  }

  private int pending(String key) throws ValidationException {
    for (int i = 0; i < count; i++) {
      if (!meals[i].key().equals(key)) continue;
      if (meals[i].freeEaten() || receipt(meals[i]) != null) throw invalid("This meal is already confirmed.");
      return i;
    }
    throw invalid("This planned meal is no longer in the weekly plan.");
  }

  public synchronized void cancel(String key) throws ValidationException, StorageException {
    int index = pending(key);
    Meal[] next = meals.clone();
    System.arraycopy(next, index + 1, next, index, count - index - 1);
    next[count - 1] = null;
    write(next, count - 1, likes);
    meals = next;
    count--;
  }

  public synchronized void eaten(String key, boolean useLunchSlot) throws ValidationException, StorageException {
    int index = pending(key);
    Meal meal = meals[index];
    if (meal.day().isAfter(ledger.today()) || !month.equals(YearMonth.from(ledger.today())))
      throw invalid("Confirm the meal on or after its date, within the active month.");
    if (meal.estimate() == 0) {
      Meal[] next = meals.clone();
      next[index] = new Meal(key, meal.day(), meal.outlet(), meal.items(), 0, true);
      write(next, count, likes);
      meals = next;
      return;
    }
    // A single ledger commit also supplies the durable eaten state. There is no second write to retry.
    ledger.confirm(ledger.review(null), Money.digits(meal.estimate()), meal.day().toString(),
        Category.FOOD, meal.description(), useLunchSlot);
  }

  public static LocalDate monday(LocalDate day) { return day.minusDays(day.getDayOfWeek().getValue() - 1L); }

  public Week week(LocalDate day) {
    LocalDate start = monday(day), end = start.plusWeeks(1);
    Meal[] rows = new Meal[count];
    int size = 0;
    long estimate = 0, awaiting = 0, spent = 0;
    for (int i = 0; i < count; i++) {
      Meal meal = meals[i];
      if (meal.day().isBefore(start) || !meal.day().isBefore(end)) continue;
      rows[size++] = meal;
      estimate += meal.estimate();
      if (!meal.freeEaten() && receipt(meal) == null) awaiting += meal.estimate();
    }
    Arrays.sort(rows, 0, size, java.util.Comparator.comparing(Meal::day));
    MonthData data = ledger.data();
    for (int i = 0; i < data.revisionCount(); i++) {
      Expense e = data.row(i);
      if (data.latest(e.id) == e && e.category == Category.FOOD
          && !e.date.isBefore(start) && e.date.isBefore(end)) spent += e.amount;
    }
    return new Week(Arrays.copyOf(rows, size), estimate, awaiting, spent);
  }

  private static ValidationException invalid(String message) {
    return new ValidationException("Weekly meal plan", message);
  }
  private static String encode(String s) {
    return Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8));
  }
  private static String decode(String s) {
    return new String(Base64.getDecoder().decode(s), StandardCharsets.UTF_8);
  }

  private void load() throws StorageException {
    try (BufferedReader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
      if (!("WEEKLY|1|" + month).equals(in.readLine())) throw new IOException("Unexpected file header");
      String pref = in.readLine();
      if (pref == null || !pref.startsWith("TASTES|")) throw new IOException("Missing taste preferences");
      if (pref.length() > 7) {
        String[] fields = pref.substring(7).split(",", -1);
        likes = new Taste[fields.length];
        for (int i = 0; i < fields.length; i++) likes[i] = Taste.valueOf(fields[i]);
      }
      String line;
      while ((line = in.readLine()) != null) {
        String[] f = line.split("\\|", -1);
        if (f.length != 7 || !f[0].equals("MEAL")) throw new IOException("Invalid meal row");
        Meal meal = new Meal(UUID.fromString(f[1]).toString(), LocalDate.parse(f[2]),
            decode(f[5]), decode(f[6]), Long.parseLong(f[3]), "1".equals(f[4]));
        if (!month.equals(YearMonth.from(meal.day())) || !f[4].matches("[01]") || meal.estimate() < 0
            || meal.estimate() > Money.MAX || (meal.freeEaten() && meal.estimate() != 0)
            || meal.items().isBlank() || meal.outlet().isBlank()) throw new IOException("Invalid meal fields");
        for (int i = 0; i < count; i++)
          if (meals[i].key().equals(meal.key())) throw new IOException("Duplicate planned meal");
        if (count == meals.length) meals = Arrays.copyOf(meals, count * 2);
        meals[count++] = meal;
      }
    } catch (NoSuchFileException absent) {
      // First use in this budget month.
    } catch (IOException | RuntimeException ex) {
      throw new StorageException("Cannot read " + file + ". " + ex.getMessage(), ex);
    }
  }

  private void write(Meal[] rows, int size, Taste[] tastes) throws StorageException {
    Path temp = null;
    try {
      temp = Files.createTempFile(file.getParent(), "meal-planner-", ".tmp");
      try (var out = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
        out.write("WEEKLY|1|" + month + "\nTASTES|");
        for (int i = 0; i < tastes.length; i++) {
          if (i > 0) out.write(',');
          out.write(tastes[i].name());
        }
        out.newLine();
        for (int i = 0; i < size; i++) {
          Meal m = rows[i];
          out.write(String.join("|", "MEAL", m.key(), m.day().toString(), Long.toString(m.estimate()),
              m.freeEaten() ? "1" : "0", encode(m.outlet()), encode(m.items())));
          out.newLine();
        }
      }
      Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } catch (IOException ex) {
      throw new StorageException("Could not save " + file + ". " + ex.getMessage(), ex);
    } finally {
      if (temp != null) try { Files.deleteIfExists(temp); } catch (IOException ignored) {}
    }
  }
}
