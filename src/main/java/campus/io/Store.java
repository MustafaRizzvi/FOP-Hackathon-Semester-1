package campus.io;

import static java.nio.file.StandardCopyOption.*;

import campus.model.*;
import campus.service.LedgerService;
import java.io.*;
import java.nio.channels.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.ArrayList;
import java.util.List;

public final class Store implements AutoCloseable {
  private final Path directory;
  private final FileChannel writer;
  private static final String RESET_PENDING = ".reset-pending";
  private static final String RESET_COMPLETE = ".reset-complete";

  public Store(Path directory) throws StorageException {
    this.directory = directory;
    FileChannel channel = null;
    try {
      Files.createDirectories(directory);
      channel =
          FileChannel.open(
              directory.resolve(".writer.lock"),
              StandardOpenOption.CREATE,
              StandardOpenOption.WRITE);
      if (channel.tryLock() == null) throw new IOException("This data folder is already open.");
      restoreReset();
      cleanReset();
      writer = channel;
    } catch (IOException | RuntimeException ex) {
      if (channel != null)
        try {
          channel.close();
        } catch (IOException ignored) {
        }
      throw new StorageException(
          "Cannot open " + directory + ". Close any other copy and retry. " + ex.getMessage(), ex);
    }
  }

  @Override
  public void close() throws IOException {
    writer.close();
  }

  public Path directory() {
    return directory;
  }

  public boolean wasReset() {
    return Files.isDirectory(directory.resolve(RESET_COMPLETE));
  }

  /** Stages only app snapshots. The directory rename commits the reset under the writer lock. */
  public void reset() throws StorageException {
    Path pending = directory.resolve(RESET_PENDING);
    Path complete = directory.resolve(RESET_COMPLETE);
    try {
      restoreReset();
      cleanReset();
      Files.deleteIfExists(complete);
      Files.createDirectory(pending);
      try (var files = Files.newDirectoryStream(directory)) {
        for (Path file : files) {
          String name = file.getFileName().toString();
          if (name.matches("[0-9]{4}-[0-9]{2}(\\.txt|-[0-9]+\\.tmp)")
              && Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
            Files.move(file, pending.resolve(name), ATOMIC_MOVE);
        }
      }
      Files.move(pending, complete, ATOMIC_MOVE);
    } catch (IOException | RuntimeException ex) {
      try {
        restoreReset();
      } catch (IOException rollback) {
        ex.addSuppressed(rollback);
        throw new StorageException(
            "Could not restore the staged data. Close the app and reopen it to retry recovery.", ex);
      }
      throw new StorageException("Could not reset the data folder. " + ex.getMessage(), ex);
    }
    cleanReset();
  }

  private void restoreReset() throws IOException {
    Path pending = directory.resolve(RESET_PENDING);
    if (!Files.isDirectory(pending)) return;
    try (var files = Files.newDirectoryStream(pending)) {
      for (Path file : files) Files.move(file, directory.resolve(file.getFileName()), ATOMIC_MOVE);
    }
    Files.delete(pending);
  }

  private void cleanReset() {
    Path complete = directory.resolve(RESET_COMPLETE);
    if (!Files.isDirectory(complete)) return;
    try (var files = Files.newDirectoryStream(complete)) {
      for (Path file : files) Files.deleteIfExists(file);
    } catch (IOException ex) {
      System.err.println("Could not purge reset files. Cleanup will be retried on launch: " + ex.getMessage());
    }
  }

  private static String encode(String value) {
    return value.replace("%", "%25").replace("|", "%7C").replace("\r", "%0D").replace("\n", "%0A");
  }

  private static String decode(String value) {
    if (value.matches(".*%(?!25|7C|0D|0A).*"))
      throw new IllegalArgumentException("Invalid text escape");
    return value.replace("%0A", "\n").replace("%0D", "\r").replace("%7C", "|").replace("%25", "%");
  }

  private static void row(BufferedWriter out, String... fields) throws IOException {
    for (int i = 0; i < fields.length; i++) {
      if (i != 0) out.write('|');
      out.write(encode(fields[i]));
    }
    out.newLine();
  }

  public void save(MonthData d) throws StorageException {
    Path temp = null;
    try {
      Path target = directory.resolve(d.plan.month + ".txt");
      temp = Files.createTempFile(directory, d.plan.month + "-", ".tmp");
      try (BufferedWriter out = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
        Plan p = d.plan;
        row(out, "VERSION", "1");
        row(
            out,
            "PLAN",
            p.month.toString(),
            "" + p.allowance,
            "" + p.rent,
            p.mode.name(),
            "" + p.commute,
            "" + p.minutes,
            p.categories,
            p.tags,
            p.acknowledged ? "1" : "0");
        StringBuilder dates = new StringBuilder();
        for (int i = 0; i < p.slotCount; i++) {
          if (i > 0) dates.append(',');
          dates.append(p.slot(i));
        }
        row(out, "SLOTS", dates.toString());
        if (d.profile != null)
          row(out, "PROFILE", d.profile.name(), d.profile.age(), d.profile.campus());
        if (d.originalFoodTarget != Math.max(0, p.allowance - p.rent - p.commute))
          row(out, "TARGET", Long.toString(d.originalFoodTarget));
        for (int i = 0; i < d.itemCount(); i++) {
          MealItem m = d.item(i);
          row(
              out,
              "ITEM",
              m.id(),
              m.outlet(),
              m.name(),
              m.category(),
              m.tags(),
              m.price() < 0 ? "?" : "" + m.price(),
              m.verified() ? "V" : "U",
              m.hours(),
              m.source());
        }
        for (int i = 0; i < d.revisionCount(); i++) {
          Expense e = d.row(i);
          row(
              out,
              "TX",
              e.id,
              "" + e.revision,
              e.date.toString(),
              e.category.name(),
              "" + e.amount,
              e.description,
              e.plannedLunchDate().map(LocalDate::toString).orElse("?"));
        }
        for (var order : d.orders().entrySet())
          row(out, "ORDER", order.getKey(), String.join(",", order.getValue()));
        for (String id : d.undoneIds()) row(out, "UNDO", id);
      }
      Files.move(temp, target, ATOMIC_MOVE, REPLACE_EXISTING);
    } catch (IOException | RuntimeException ex) {
      throw new StorageException(
          "Could not save the month. Check the data folder and retry. " + ex.getMessage(), ex);
    } finally {
      if (temp != null)
        try {
          Files.deleteIfExists(temp);
        } catch (IOException ignored) {
        }
    }
  }

  private static void require(boolean condition, String message) {
    if (!condition) throw new IllegalArgumentException(message);
  }

  private static String[] fields(String line, String kind, int count) {
    require(line != null, "Missing " + kind);
    String[] f = line.split("\\|", -1);
    require(f.length == count && f[0].equals(kind), "Invalid " + kind + " row");
    for (int i = 1; i < f.length; i++) f[i] = decode(f[i]);
    return f;
  }

  public List<MonthData> previousMonths(YearMonth month) throws StorageException {
    var history = new ArrayList<MonthData>();
    try (var files = Files.newDirectoryStream(directory, "*.txt")) {
      for (Path file : files) {
        String name = file.getFileName().toString();
        if (!name.matches("[0-9]{4}-(0[1-9]|1[0-2])\\.txt")) continue;
        YearMonth saved = YearMonth.parse(name.substring(0, 7));
        if (saved.isBefore(month)) {
          MonthData data = load(saved);
          if (data != null) history.add(data);
        }
      }
    } catch (IOException | DirectoryIteratorException ex) {
      throw new StorageException("Could not read past meal purchases.", ex);
    }
    return history;
  }

  public MonthData load(YearMonth month) throws StorageException {
    Path file = directory.resolve(month + ".txt");
    try (BufferedReader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
      require("VERSION|1".equals(in.readLine()), "Unsupported snapshot version");
      String[] p = fields(in.readLine(), "PLAN", 10);
      require(
          p[1].equals(month.toString()) && p[9].matches("[01]"),
          "Invalid plan month or acknowledgement");
      String slots = fields(in.readLine(), "SLOTS", 2)[1];
      String[] raw = slots.isEmpty() ? new String[0] : slots.split(",", -1);
      LocalDate[] dates = new LocalDate[raw.length];
      for (int i = 0; i < raw.length; i++) dates[i] = LocalDate.parse(raw[i]);
 
      MonthData d =
          new MonthData(
              new Plan(
                  month,
                  Long.parseLong(p[2]),
                  Long.parseLong(p[3]),
                  Plan.Mode.valueOf(p[4]),
                  Long.parseLong(p[5]),
                  Integer.parseInt(p[6]),
                  p[7],
                  p[8],
                  dates,
                  dates.length,
                  p[9].equals("1")));
  
      String line = in.readLine();
      if (line != null && line.startsWith("PROFILE|")) {
        String[] who = fields(line, "PROFILE", 4);
        d.profile = new Profile(who[1], who[2], who[3]);
        require(d.profile.invalidName() == null && d.profile.invalidAge() == null
            && d.profile.invalidCampus() == null, "Invalid profile");
        line = in.readLine();
      }
      if (line != null && line.startsWith("TARGET|")) {
        d.originalFoodTarget = Long.parseLong(fields(line, "TARGET", 2)[1]);
        require(d.originalFoodTarget >= 0 && d.originalFoodTarget <= Money.MAX, "Invalid original target");
        line = in.readLine();
      }
      boolean readingTransactions = false;
      for (; line != null; line = in.readLine()) {
        if (line.startsWith("ITEM|")) {
          require(!readingTransactions, "ITEM row appears after TX rows");
          readItem(d, fields(line, "ITEM", 10));
        } else if (line.startsWith("TX|")) {
          readingTransactions = true;
          readExpense(d, fields(line, "TX", 8));
        } else if (line.startsWith("ORDER|")) {
          readingTransactions = true;
          String[] order = fields(line, "ORDER", 3);
          require(d.latest(order[1]) != null && d.orderItems(order[1]).isEmpty()
              && order[2].matches("OW-[0-9]+-[0-9]+(,OW-[0-9]+-[0-9]+)*"),
              "Invalid cart order");
          d.recordOrder(order[1], List.of(order[2].split(",")));
        } else if (line.startsWith("UNDO|")) {
          readingTransactions = true;
          String id = fields(line, "UNDO", 2)[1];
          Expense receipt = d.latest(id);
          require(receipt != null && receipt.revision == 1, "Invalid undone receipt");
          d.undo(id);
        } else {
          throw new IllegalArgumentException("Unknown snapshot row: " + line);
        }
      }
      for (MealItem fixture : MealItem.fixtures()) {
        boolean found = false;
        for (int i = 0; i < d.itemCount(); i++) if (d.item(i).equals(fixture)) found = true;
        require(found, "Missing or changed demo fixture " + fixture.id());
      }
      for (String choice : p[7].split(",")) checkPreference(d, choice, false);
      for (String choice : p[8].split(",")) checkPreference(d, choice, true);
      return d;
    } catch (NoSuchFileException ex) {
      return null;
    } catch (IOException | RuntimeException | ValidationException ex) {
      throw new StorageException(
          "Cannot load " + file + ". The snapshot was preserved. " + ex.getMessage(), ex);
    }
  }

  private static void checkPreference(MonthData data, String value, boolean tag) {
    if ("ANY".equals(value)) return;
    for (int i = 0; i < data.itemCount(); i++)
      for (String v : (tag ? data.item(i).tags() : data.item(i).category()).split(","))
        if (value.equals(v)) return;
    throw new IllegalArgumentException("Unknown preference " + value);
  }

  private static void readItem(MonthData d, String[] f) {
    require(!f[1].isBlank() && f[7].matches("[VU]"), "Invalid item ID or hours flag");
    for (int i = 0; i < d.itemCount(); i++)
      require(!d.item(i).id().equals(f[1]), "Duplicate item ID");
    boolean unknown = f[6].isBlank() || f[6].equals("?");
    long price = unknown ? -1 : Long.parseLong(f[6]);
    require(unknown || price >= 0, "Negative menu price");
    if (f[7].equals("V"))
      for (String part : f[8].split(",", -1)) {
        require(
            part.matches("[1-7](-[1-7])?@[0-9]{2}:[0-9]{2}-[0-9]{2}:[0-9]{2}"), "Invalid hours");
        String[] days = part.split("@")[0].split("-");
        String[] times = part.split("@")[1].split("-");
        require(
            Integer.parseInt(days[0]) <= Integer.parseInt(days[days.length - 1])
                && LocalTime.parse(times[0]).isBefore(LocalTime.parse(times[1])),
            "Invalid opening interval");
      }
    d.add(new MealItem(f[1], f[2], f[3], f[4], f[5], price, f[7].equals("V"), f[8], f[9]));
  }

  private static void readExpense(MonthData d, String[] f) throws ValidationException {
    require(f[1].matches("T[0-9]{3,15}"), "Invalid receipt ID");
    long number = Long.parseLong(f[1].substring(1));
    require(
        number > 0 && f[1].equals(String.format(java.util.Locale.ROOT, "T%03d", number)),
        "Invalid receipt ID");
    require(!d.isUndone(f[1]), "Revision after undo for " + f[1]);
    Expense old = d.latest(f[1]);
    int revision = Integer.parseInt(f[2]);
    require(
        revision == (old == null ? 1 : old.revision + 1), "Nonconsecutive revision for " + f[1]);
    d.add(
        LedgerService.validated(
            d,
            f[1],
            revision,
            LocalDate.parse(f[3]),
            Category.valueOf(f[4]),
            Long.parseLong(f[5]),
            f[6],
            f[7].equals("?") ? null : LocalDate.parse(f[7])));
  }
}
