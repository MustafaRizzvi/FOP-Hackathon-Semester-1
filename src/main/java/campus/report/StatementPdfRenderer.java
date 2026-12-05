package campus.report;

import campus.model.Category;
import campus.model.Expense;
import campus.model.Money;
import campus.service.AccountSession;
import campus.service.LedgerService;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.Locale;
import java.util.Objects;

/** Offline, account-independent PDF output for downloads and email attachments. */
public final class StatementPdfRenderer {
  private static final double PAGE_WIDTH = 595.0;
  private static final double PAGE_HEIGHT = 842.0;
  private static final double LEFT = 42.0;
  private static final double RIGHT = 553.0;
  private static final Charset WIN_1252 = Charset.forName("windows-1252");

  private final Clock clock;

  public StatementPdfRenderer() {
    this(Clock.system(LedgerService.KL));
  }

  /** Clock injection keeps the Month to date label aligned with the app's Kuala Lumpur date. */
  public StatementPdfRenderer(Clock clock) {
    this.clock = Objects.requireNonNull(clock).withZone(LedgerService.KL);
  }

  /** Writes one complete statement to the destination, without any network access. */
  public void render(AccountSession.Statement statement, Path destination) throws IOException {
    validate(statement, destination);
    render(statement, evidenceSummary(statement), destination);
  }

  /** Writes a statement using Arsyad's supplied evidence-based closing summary. */
  public void render(AccountSession.Statement statement, String finalSummary, Path destination)
      throws IOException {
    validate(statement, destination);
    if (finalSummary == null || finalSummary.isBlank())
      throw new IllegalArgumentException("The statement summary must contain text.");

    Report report = new Report(statement);
    report.build(finalSummary);
    byte[] pdf = report.pdf();
    Path absolute = destination.toAbsolutePath();
    Path parent = absolute.getParent();
    if (parent != null) Files.createDirectories(parent);
    Path temporary = Files.createTempFile(parent, "statement-", ".pdf.tmp");
    try {
      Files.write(temporary, pdf);
      try {
        Files.move(temporary, absolute, StandardCopyOption.ATOMIC_MOVE,
            StandardCopyOption.REPLACE_EXISTING);
      } catch (IOException unsupportedAtomicMove) {
        Files.move(temporary, absolute, StandardCopyOption.REPLACE_EXISTING);
      }
    } finally {
      Files.deleteIfExists(temporary);
    }
  }

  private static void validate(AccountSession.Statement statement, Path destination) {
    if (statement == null || statement.plan() == null || statement.accountId() == null
        || statement.accountId().isBlank() || destination == null)
      throw new IllegalArgumentException("A complete statement and output destination are required.");
    Expense[] receipts = statement.receipts();
    if (receipts == null) throw new IllegalArgumentException("The statement has no receipt array.");
    for (int i = 0; i < receipts.length; i++) {
      Expense row = receipts[i];
      if (row == null || row.id == null || row.date == null || row.category == null
          || row.amount <= 0 || row.amount > Money.MAX
          || !YearMonth.from(row.date).equals(statement.plan().month))
        throw new IllegalArgumentException("The statement contains an invalid receipt.");
      for (int j = 0; j < i; j++)
        if (receipts[j].id.equals(row.id))
          throw new IllegalArgumentException(
              "The statement contains more than one revision of receipt " + row.id + ".");
    }
  }

  private static String evidenceSummary(AccountSession.Statement statement) {
    Totals totals = new Totals(statement);
    if (totals.receiptCount == 0)
      return "No receipts were recorded for this statement period.";
    int highest = 0;
    for (int i = 1; i < totals.categoryCount; i++)
      if (totals.categories[i] > totals.categories[highest]) highest = i;
    String result = "Recorded spending totals " + Money.rm(totals.total) + " across "
        + totals.receiptCount + " receipt" + (totals.receiptCount == 1 ? "" : "s") + ".";
    if (totals.categories[highest] > 0)
      result += " The highest category is " + categoryName(totals.categoryList[highest])
          + " at " + Money.rm(totals.categories[highest]) + ".";
    return result;
  }

  private static String categoryName(Category category) {
    return switch (category) {
      case FOOD -> "Food";
      case RENT -> "Rent";
      case TRANSPORT -> "Transport";
      case OTHER -> "Other";
    };
  }

  private final class Report {
    private final AccountSession.Statement statement;
    private final Expense[] receipts;
    private final Totals totals;
    private final String period;
    private StringBuilder[] pages = new StringBuilder[2];
    private int pageCount;
    private double y;

    Report(AccountSession.Statement statement) {
      this.statement = statement;
      receipts = statement.receipts();
      totals = new Totals(statement);
      YearMonth month = statement.plan().month;
      String name = month.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
      period = (month.equals(YearMonth.now(clock)) ? "Month to date - " : "")
          + name + " " + month.getYear();
    }

    void build(String summary) {
      newPage(false, null);
      drawHeader();
      drawOverview();
      drawCategoryChart();
      drawWeeklyChart();
      drawReceipts();
      drawSummary(summary);
    }

    private void drawHeader() {
      fill(LEFT, 37, RIGHT - LEFT, 5, 0.16, 0.35, 0.26);
      text(LEFT, 56, 23, true, "Campus Lunch Budget", 0.12, 0.21, 0.16);
      text(LEFT, 83, 12, true, "Monthly receipt statement", 0.23, 0.31, 0.27);
      text(LEFT, 104, 10, false, "Account: " + statement.accountId(), 0.31, 0.35, 0.32);
      text(RIGHT, 104, 10, true, period, 0.16, 0.29, 0.21, true);
      line(LEFT, 116, RIGHT, 116, 0.78, 0.82, 0.79, 0.7);
      y = 134;
    }

    private void drawOverview() {
      section("Statement overview");
      text(LEFT, y, 10, false, "Receipts", 0.37, 0.42, 0.39);
      text(LEFT + 100, y, 12, true, Integer.toString(totals.receiptCount), 0.12, 0.21, 0.16);
      text(LEFT + 190, y, 10, false, "Recorded spending", 0.37, 0.42, 0.39);
      text(RIGHT, y, 12, true, Money.rm(totals.total), 0.12, 0.21, 0.16, true);
      y += 20;
      text(LEFT, y, 9, false, "Plan allowance " + Money.rm(statement.plan().allowance)
          + "   |   Rent " + Money.rm(statement.plan().rent)
          + "   |   Transport " + Money.rm(statement.plan().commute),
          0.37, 0.42, 0.39);
      y += 25;
    }

    private void drawCategoryChart() {
      section("Spending by category");
      long maximum = 0;
      for (int i = 0; i < totals.categoryCount; i++)
        maximum = Math.max(maximum, totals.categories[i]);
      double barStart = LEFT + 118;
      double maxBar = RIGHT - barStart - 101;
      for (int i = 0; i < totals.categoryCount; i++) {
        double top = y;
        text(LEFT, top + 10, 9, false, categoryName(totals.categoryList[i]), 0.27, 0.33, 0.29);
        double width = maximum == 0 ? 0 : maxBar * totals.categories[i] / maximum;
        fill(barStart, top + 2, maxBar, 9, 0.92, 0.94, 0.92);
        if (width > 0) fill(barStart, top + 2, width, 9, 0.26, 0.48, 0.36);
        text(RIGHT, top + 10, 9, true, Money.rm(totals.categories[i]),
            0.12, 0.21, 0.16, true);
        y += 17;
      }
      y += 8;
    }

    private void drawWeeklyChart() {
      section("Weekly spending");
      long maximum = 0;
      for (int i = 0; i < totals.weekCount; i++) maximum = Math.max(maximum, totals.weeks[i]);
      double barStart = LEFT + 118;
      double maxBar = RIGHT - barStart - 101;
      for (int i = 0; i < totals.weekCount; i++) {
        double top = y;
        int weekStart = 1 - totals.firstWeekOffset + i * 7;
        int first = Math.max(1, weekStart);
        int last = Math.min(statement.plan().month.lengthOfMonth(), weekStart + 6);
        String label = "Week " + (i + 1) + "  (" + first + "-" + last + ")";
        text(LEFT, top + 10, 9, false, label, 0.27, 0.33, 0.29);
        double width = maximum == 0 ? 0 : maxBar * totals.weeks[i] / maximum;
        fill(barStart, top + 2, maxBar, 9, 0.92, 0.94, 0.92);
        if (width > 0) fill(barStart, top + 2, width, 9, 0.36, 0.48, 0.66);
        text(RIGHT, top + 10, 9, true, Money.rm(totals.weeks[i]),
            0.12, 0.21, 0.16, true);
        y += 17;
      }
      y += 10;
    }

    private void drawReceipts() {
      section("Itemised receipts");
      if (receipts.length == 0) {
        ensureSpace(28, null);
        text(LEFT, y + 10, 9, false, "No receipts recorded in this period.",
            0.37, 0.42, 0.39);
        y += 23;
        return;
      }
      for (int c = 0; c < totals.categoryCount; c++) {
        Category category = totals.categoryList[c];
        int count = 0;
        for (Expense receipt : receipts) if (receipt.category == category) count++;
        if (count == 0) continue;
        ensureSpace(66, null);
        drawCategoryTableHeader(category, false);
        long subtotal = 0;
        for (Expense receipt : receipts) {
          if (receipt.category != category) continue;
          Wrapped wrapped = wrap(clean(receipt.description), 47);
          double height = wrapped.count * 13 + 7;
          if (y + height + 27 > PAGE_HEIGHT - 48) {
            newPage(true, null);
            drawCategoryTableHeader(category, true);
          }
          text(LEFT, y + 10, 8.5, false, receipt.date.toString(), 0.27, 0.33, 0.29);
          text(LEFT + 77, y + 10, 8.5, false, clean(receipt.id), 0.27, 0.33, 0.29);
          for (int line = 0; line < wrapped.count; line++)
            text(LEFT + 126, y + 10 + line * 13, 8.5, false, wrapped.lines[line],
                0.18, 0.23, 0.19);
          text(RIGHT, y + 10, 8.5, true, Money.rm(receipt.amount),
              0.12, 0.21, 0.16, true);
          y += height;
          line(LEFT, y, RIGHT, y, 0.9, 0.91, 0.9, 0.4);
          subtotal = Math.addExact(subtotal, receipt.amount);
        }
        if (y + 21 > PAGE_HEIGHT - 48) {
          newPage(true, null);
          drawCategoryTableHeader(category, true);
        }
        fill(LEFT, y + 1, RIGHT - LEFT, 19, 0.94, 0.95, 0.94);
        text(LEFT + 126, y + 14, 8.5, true, categoryName(category) + " subtotal",
            0.15, 0.23, 0.17);
        text(RIGHT, y + 14, 8.5, true, Money.rm(subtotal), 0.12, 0.21, 0.16, true);
        y += 28;
      }
    }

    private void drawCategoryTableHeader(Category category, boolean continued) {
      String title = categoryName(category) + (continued ? " (continued)" : "");
      text(LEFT, y + 11, 10, true, title, 0.12, 0.21, 0.16);
      y += 23;
      fill(LEFT, y, RIGHT - LEFT, 18, 0.88, 0.91, 0.88);
      text(LEFT + 3, y + 12, 7.8, true, "DATE", 0.22, 0.28, 0.23);
      text(LEFT + 77, y + 12, 7.8, true, "RECEIPT", 0.22, 0.28, 0.23);
      text(LEFT + 126, y + 12, 7.8, true, "DESCRIPTION", 0.22, 0.28, 0.23);
      text(RIGHT - 3, y + 12, 7.8, true, "AMOUNT", 0.22, 0.28, 0.23, true);
      y += 21;
    }

    private void drawSummary(String summary) {
      if (y + 76 > PAGE_HEIGHT - 48) newPage(true, null);
      y += 2;
      section("Final spending summary");
      Wrapped wrapped = wrap(clean(summary), 94);
      for (int i = 0; i < wrapped.count; i++) {
        if (y + 16 > PAGE_HEIGHT - 48) newPage(true, null);
        text(LEFT, y + 10, 9, false, wrapped.lines[i], 0.24, 0.3, 0.26);
        y += 14;
      }
    }

    private boolean ensureSpace(double height, Category category) {
      if (y + height <= PAGE_HEIGHT - 48) return true;
      newPage(true, category);
      return false;
    }

    private void newPage(boolean continuation, Category category) {
      if (pageCount == pages.length) {
        StringBuilder[] larger = new StringBuilder[pages.length * 2];
        System.arraycopy(pages, 0, larger, 0, pageCount);
        pages = larger;
      }
      pages[pageCount++] = new StringBuilder(16_384);
      y = 43;
      if (continuation) {
        text(LEFT, y + 10, 10, true, "Campus Lunch Budget - Statement continued",
            0.12, 0.21, 0.16);
        text(LEFT, y + 26, 8, false,
            "Account: " + statement.accountId() + "   |   " + period,
            0.37, 0.42, 0.39);
        line(LEFT, y + 35, RIGHT, y + 35, 0.78, 0.82, 0.79, 0.7);
        y += 47;
        if (category != null) drawCategoryTableHeader(category, true);
      }
    }

    private void section(String title) {
      if (y + 23 > PAGE_HEIGHT - 48) newPage(true, null);
      text(LEFT, y + 12, 11, true, title, 0.12, 0.21, 0.16);
      line(LEFT, y + 25, RIGHT, y + 25, 0.85, 0.87, 0.85, 0.6);
      y += 31;
    }

    private void fill(double x, double top, double width, double height,
        double r, double g, double b) {
      pages[pageCount - 1].append(format(r)).append(' ').append(format(g)).append(' ')
          .append(format(b)).append(" rg ").append(format(x)).append(' ')
          .append(format(PAGE_HEIGHT - top - height)).append(' ').append(format(width))
          .append(' ').append(format(height)).append(" re f\n");
    }

    private void line(double x1, double top1, double x2, double top2,
        double r, double g, double b, double width) {
      pages[pageCount - 1].append(format(r)).append(' ').append(format(g)).append(' ')
          .append(format(b)).append(" RG ").append(format(width)).append(" w ")
          .append(format(x1)).append(' ').append(format(PAGE_HEIGHT - top1)).append(" m ")
          .append(format(x2)).append(' ').append(format(PAGE_HEIGHT - top2)).append(" l S\n");
    }

    private void text(double x, double top, double size, boolean bold, String value,
        double r, double g, double b) {
      text(x, top, size, bold, value, r, g, b, false);
    }

    private void text(double x, double top, double size, boolean bold, String value,
        double r, double g, double b, boolean rightAligned) {
      String cleaned = clean(value);
      double px = rightAligned ? x - estimateWidth(cleaned, size) : x;
      pages[pageCount - 1].append("BT /").append(bold ? "F2" : "F1").append(' ')
          .append(format(size)).append(" Tf ").append(format(r)).append(' ')
          .append(format(g)).append(' ').append(format(b)).append(" rg 1 0 0 1 ")
          .append(format(px)).append(' ').append(format(PAGE_HEIGHT - top - size))
          .append(" Tm (").append(literal(cleaned)).append(") Tj ET\n");
    }

    byte[] pdf() {
      ByteArrayOutputStream output = new ByteArrayOutputStream();
      writeAscii(output, "%PDF-1.4\n%\u00e2\u00e3\u00cf\u00d3\n");
      int objectCount = 4 + pageCount * 2;
      long[] offsets = new long[objectCount + 1];
      writeObject(output, offsets, 1, ascii("<< /Type /Catalog /Pages 2 0 R >>"));
      StringBuilder kids = new StringBuilder("[");
      for (int i = 0; i < pageCount; i++) kids.append(5 + i * 2).append(" 0 R ");
      kids.append(']');
      writeObject(output, offsets, 2,
          ascii("<< /Type /Pages /Kids " + kids + " /Count " + pageCount + " >>"));
      writeObject(output, offsets, 3,
          ascii("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>"));
      writeObject(output, offsets, 4,
          ascii("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>"));
      for (int i = 0; i < pageCount; i++) {
        StringBuilder content = pages[i];
        content.append("0.78 0.82 0.79 RG 0.6 w ").append(format(LEFT)).append(" 38 m ")
            .append(format(RIGHT)).append(" 38 l S\n");
        textOn(content, LEFT, 814, 7.5, "Campus Lunch Budget | Private account statement");
        textOn(content, RIGHT, 814, 7.5, "Page " + (i + 1) + " of " + pageCount, true);
        byte[] stream = win1252(content.toString());
        int pageObject = 5 + i * 2;
        int streamObject = pageObject + 1;
        writeObject(output, offsets, pageObject,
            ascii("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] "
                + "/Resources << /Font << /F1 3 0 R /F2 4 0 R >> >> /Contents "
                + streamObject + " 0 R >>"));
        ByteArrayOutputStream body = new ByteArrayOutputStream(stream.length + 64);
        writeAscii(body, "<< /Length " + stream.length + " >>\nstream\n");
        body.writeBytes(stream);
        writeAscii(body, "\nendstream");
        writeObject(output, offsets, streamObject, body.toByteArray());
      }
      long xref = output.size();
      writeAscii(output, "xref\n0 " + (objectCount + 1) + "\n0000000000 65535 f \n");
      for (int i = 1; i <= objectCount; i++)
        writeAscii(output, String.format(Locale.ROOT, "%010d 00000 n \n", offsets[i]));
      writeAscii(output, "trailer\n<< /Size " + (objectCount + 1) + " /Root 1 0 R >>\n"
          + "startxref\n" + xref + "\n%%EOF\n");
      return output.toByteArray();
    }

    private void textOn(StringBuilder canvas, double x, double top, double size,
        String value, boolean rightAligned) {
      double px = rightAligned ? x - estimateWidth(value, size) : x;
      canvas.append("BT /F1 ").append(format(size)).append(" Tf 0.34 0.39 0.35 rg 1 0 0 1 ")
          .append(format(px)).append(' ').append(format(PAGE_HEIGHT - top - size))
          .append(" Tm (").append(literal(value)).append(") Tj ET\n");
    }

    private void textOn(StringBuilder canvas, double x, double top, double size, String value) {
      textOn(canvas, x, top, size, value, false);
    }
  }

  private static final class Totals {
    final Category[] categoryList = Category.values();
    final int categoryCount = categoryList.length;
    final long[] categories = new long[categoryCount];
    final int firstWeekOffset;
    final int weekCount;
    final long[] weeks = new long[6];
    final int receiptCount;
    long total;

    Totals(AccountSession.Statement statement) {
      Expense[] receipts = statement.receipts();
      receiptCount = receipts.length;
      LocalDate first = statement.plan().month.atDay(1);
      firstWeekOffset = first.getDayOfWeek().getValue() - 1;
      weekCount = (firstWeekOffset + statement.plan().month.lengthOfMonth() + 6) / 7;
      for (int i = 0; i < receiptCount; i++) {
        Expense receipt = receipts[i];
        total = Math.addExact(total, receipt.amount);
        for (int c = 0; c < categoryCount; c++)
          if (receipt.category == categoryList[c]) categories[c] = Math.addExact(categories[c], receipt.amount);
        int week = (firstWeekOffset + receipt.date.getDayOfMonth() - 1) / 7;
        weeks[week] = Math.addExact(weeks[week], receipt.amount);
      }
    }
  }

  private record Wrapped(String[] lines, int count) {}

  private static Wrapped wrap(String value, int max) {
    String[] lines = new String[Math.max(1, value.length() / max + 2)];
    int count = 0, start = 0;
    while (start < value.length()) {
      int end = Math.min(start + max, value.length());
      if (end < value.length()) {
        int space = value.lastIndexOf(' ', end);
        if (space > start) end = space;
      }
      lines[count++] = value.substring(start, end).strip();
      start = end;
      while (start < value.length() && value.charAt(start) == ' ') start++;
    }
    if (count == 0) lines[count++] = "";
    return new Wrapped(lines, count);
  }

  private static String clean(String value) {
    if (value == null) return "";
    StringBuilder result = new StringBuilder(value.length());
    boolean space = false;
    for (int i = 0; i < value.length(); i++) {
      char ch = value.charAt(i);
      if (Character.isISOControl(ch) || Character.isWhitespace(ch)) {
        if (!space && result.length() > 0) result.append(' ');
        space = true;
      } else {
        result.append(ch);
        space = false;
      }
    }
    return result.toString().strip();
  }

  private static String literal(String value) {
    byte[] encoded = win1252(value);
    StringBuilder literal = new StringBuilder(encoded.length + 8);
    for (byte b : encoded) {
      int c = b & 0xff;
      if (c == '\\' || c == '(' || c == ')') literal.append('\\');
      if (c < 32 || c == 127) {
        literal.append(' ');
      } else {
        literal.append((char) c);
      }
    }
    return literal.toString();
  }

  private static byte[] win1252(String value) {
    ByteBuffer encoded = WIN_1252.encode(value);
    byte[] result = new byte[encoded.remaining()];
    encoded.get(result);
    return result;
  }

  private static byte[] ascii(String value) {
    return value.getBytes(StandardCharsets.ISO_8859_1);
  }

  private static void writeAscii(ByteArrayOutputStream output, String value) {
    output.writeBytes(ascii(value));
  }

  private static void writeObject(ByteArrayOutputStream output, long[] offsets, int number,
      byte[] body) {
    offsets[number] = output.size();
    writeAscii(output, number + " 0 obj\n");
    output.writeBytes(body);
    writeAscii(output, "\nendobj\n");
  }

  private static double estimateWidth(String value, double size) {
    return value.length() * size * 0.51;
  }

  private static String format(double value) {
    return String.format(Locale.ROOT, "%.2f", value);
  }
}
