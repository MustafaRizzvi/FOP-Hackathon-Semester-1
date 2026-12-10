package campus.report;

import campus.model.Category;
import campus.model.Money;
import campus.model.Plan;
import campus.service.LedgerService;
import campus.service.MonthlyStatement;
import campus.service.SpendingSummary;
import campus.ui.Theme;
import java.awt.Color;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Offline PDF output for the ledger's Download PDF action: a month-to-date report or a
 * completed-month report. No network access.
 */
public final class StatementPdfRenderer {
  private static final double PAGE_WIDTH = 595.0;
  private static final double PAGE_HEIGHT = 842.0;
  private static final double LEFT = 42.0;
  private static final double RIGHT = PAGE_WIDTH - LEFT;
  private static final double PAGE_BOTTOM = 785;
  private static final double CONTINUATION_TOP = 86;
  private static final double CONTENT_WIDTH = RIGHT - LEFT;
  private static final double GAP = 13;
  private static final double CARD_WIDTH = (CONTENT_WIDTH - GAP) / 2;
  private static final double ID_X = LEFT + 83;
  private static final double DESCRIPTION_X = LEFT + 151;
  private static final double AMOUNT_X = RIGHT - 10;
  private static final double TABLE_HEADER = 36;
  private static final double ROW_PADDING = 8;
  private static final double ROW_LEADING = 13;
  private static final double SUBTOTAL_HEIGHT = 20;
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
  public void render(MonthlyStatement statement, Path destination) throws IOException {
    validate(statement, destination);
    render(statement, statement.summary, destination);
  }

  /** Writes a statement using a supplied closing summary. */
  public void render(MonthlyStatement statement, String finalSummary, Path destination)
      throws IOException {
    render(statement, finalSummary, List.of(), destination);
  }

  /** Writes the closing summary and locally calculated review flags. */
  public void render(MonthlyStatement statement, String finalSummary,
      List<SpendingSummary.Flag> flags, Path destination) throws IOException {
    validate(statement, destination);
    if (finalSummary == null || finalSummary.isBlank())
      throw new IllegalArgumentException("The statement summary must contain text.");

    Report report = new Report(statement);
    report.build(finalSummary, flags);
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

  private static void validate(MonthlyStatement statement, Path destination) {
    if (statement == null || destination == null)
      throw new IllegalArgumentException("A complete statement and output destination are required.");
    Plan plan = statement.plan;
    if (plan == null)
      throw new IllegalArgumentException("The statement has no plan to report on.");
    for (Category c : Category.values()) {
      MonthlyStatement.Group group = statement.group(c);
      long subtotal = 0;
      for (int i = 0; i < group.count(); i++) {
        MonthlyStatement.Line line = group.line(i);
        if (line.id() == null || line.date() == null || line.category() == null
            || line.amountSen() <= 0 || line.amountSen() > Money.MAX
            || !YearMonth.from(line.date()).equals(statement.month))
          throw new IllegalArgumentException("The statement contains an invalid receipt.");
        subtotal = Math.addExact(subtotal, line.amountSen());
      }
      if (subtotal != group.totalSen)
        throw new IllegalArgumentException(
            "The " + c + " group total does not match its receipts.");
    }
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
    private final MonthlyStatement statement;
    private final int receiptCount;
    private final String period;
    private final List<StringBuilder> pages = new ArrayList<>();
    private double y;

    Report(MonthlyStatement statement) {
      this.statement = statement;
      int count = 0;
      for (Category c : Category.values()) count += statement.group(c).count();
      receiptCount = count;
      YearMonth month = statement.month;
      String name = month.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
      // A completed-month report states the full month; anything earlier is month to date.
      period = (statement.completedMonth ? "" : "Month to date - ")
          + name + " " + month.getYear()
          + (statement.completedMonth ? "" : " (through "
              + statement.cutoff.getDayOfMonth() + " " + statement.cutoff.getMonth()
                  .getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + ")");
    }

    void build(String summary, List<SpendingSummary.Flag> flags) {
      newPage(false);
      drawHeader();
      drawOverview();
      drawCharts();
      drawSummary(summary);
      drawReceipts();
      if (!flags.isEmpty()) drawFlags(flags);
    }

    private void drawHeader() {
      fill(LEFT, 37, 18, 4, Theme.MINT);
      text(LEFT + 26, 34, 10, true, "Lunch Ledger", Theme.TEXT);
      text(LEFT, 51, 27, true, "Monthly receipt statement", Theme.TEXT);
      text(LEFT, 87, 10, true, period, Theme.TEXT);
      rightText(RIGHT, 87, 9, false, "Universiti Malaya student ledger", Theme.MUTED);
      y = 109;
    }

    private void drawOverview() {
      long remaining = statement.plan.allowance - statement.totalSen;
      metric(LEFT, "Total spending", statement.totalSen, Theme.SURFACE);
      metric(LEFT + CARD_WIDTH + GAP, remaining < 0 ? "Over allowance" : "Remaining allowance",
          Math.abs(remaining), remaining < 0 ? Theme.BAD_BG : Theme.ICE);
      y += 69;
      text(LEFT, y, 9, false, "Plan allowance " + Money.rm(statement.plan.allowance)
          + "   |   Rent " + Money.rm(statement.plan.rent)
          + "   |   Transport " + Money.rm(statement.plan.commute), Theme.MUTED);
      rightText(RIGHT, y, 9, false, receiptCount + (receiptCount == 1 ? " receipt" : " receipts"),
          Theme.MUTED);
      y += 21;
    }

    private void metric(double x, String label, long amount, Color background) {
      card(x, y, CARD_WIDTH, 59, background);
      text(x + 14, y + 9, 10, true, label, Theme.TAB_TEXT);
      text(x + 14, y + 24, 23, true, Money.rm(amount), Theme.TEXT);
    }

    private void drawCharts() {
      Category[] categories = Category.values();
      int weekCount = statement.weekCount();
      double height = 38 + Math.max(categories.length, weekCount) * 18;
      chartCard(LEFT, height, "Spending by category");
      double weeklyX = LEFT + CARD_WIDTH + GAP;
      chartCard(weeklyX, height, "Weekly spending");

      long maxCategory = 0;
      for (Category category : categories)
        maxCategory = Math.max(maxCategory, statement.group(category).totalSen);
      for (Category category : categories) {
        chartRow(LEFT, category.ordinal(), categoryName(category), statement.group(category).totalSen,
            maxCategory, categoryColor(category));
      }

      long maxWeek = 0;
      for (int i = 0; i < weekCount; i++) maxWeek = Math.max(maxWeek, statement.week(i).totalSen());
      for (int i = 0; i < weekCount; i++) {
        MonthlyStatement.Week week = statement.week(i);
        String label = "Week " + (i + 1) + "  |  " + week.start().getDayOfMonth()
            + "-" + week.end().getDayOfMonth();
        chartRow(weeklyX, i, label, week.totalSen(), maxWeek, Theme.MINT);
      }
      y += height + 13;
    }

    private void chartCard(double x, double height, String title) {
      card(x, y, CARD_WIDTH, height, Theme.SURFACE);
      text(x + 14, y + 10, 12, true, title, Theme.TEXT);
      rightText(x + CARD_WIDTH - 14, y + 12, 8, true, "RM", Theme.MUTED);
      line(x + 14, y + 29, x + CARD_WIDTH - 14, y + 29, Theme.BORDER);
    }

    private void chartRow(double x, int index, String label, long amount, long maximum,
        Color color) {
      double top = y + 36 + index * 18;
      double barStart = x + 94;
      double valueRight = x + CARD_WIDTH - 14;
      double barWidth = valueRight - barStart - width(Money.rm(maximum), 9, true) - 10;
      text(x + 14, top, 9, false, label, Theme.TAB_TEXT);
      fill(barStart, top + 3, barWidth, 6, Theme.TRACK);
      if (amount > 0) fill(barStart, top + 3, barWidth * amount / maximum, 6, color);
      rightText(valueRight, top, 9, true, Money.rm(amount), Theme.TEXT);
    }

    private void drawReceipts() {
      // Keep the section heading with the first table or the empty-state message.
      ensureSpace(receiptCount == 0 ? 48 : 28 + TABLE_HEADER + ROW_PADDING + ROW_LEADING + SUBTOTAL_HEIGHT);
      section("Itemised receipts");
      if (receiptCount == 0) {
        text(LEFT, y, 10, false, "No receipts recorded in this period.", Theme.MUTED);
        y += 22;
        return;
      }
      for (Category category : Category.values()) {
        MonthlyStatement.Group group = statement.group(category);
        if (group.count() == 0) continue;
        ensureSpace(TABLE_HEADER + ROW_PADDING + ROW_LEADING
            + (group.count() == 1 ? SUBTOTAL_HEIGHT : 0));
        drawCategoryTableHeader(category, false);
        for (int i = 0; i < group.count(); i++) {
          drawReceipt(group.line(i), i % 2 != 0, i == 0, i == group.count() - 1);
        }
        fill(LEFT, y, CONTENT_WIDTH, SUBTOTAL_HEIGHT, Theme.CANVAS);
        text(DESCRIPTION_X, y + 6, 9, true, categoryName(category) + " subtotal", Theme.TEXT);
        rightText(AMOUNT_X, y + 6, 9, true, Money.rm(group.totalSen), Theme.TEXT);
        y += SUBTOTAL_HEIGHT + 7;
      }
    }

    private void drawReceipt(MonthlyStatement.Line receipt, boolean shaded, boolean first, boolean last) {
      List<String> description = wrap(receipt.description(), AMOUNT_X - DESCRIPTION_X - 94, 9);
      List<String> id = wrap(receipt.id(), DESCRIPTION_X - ID_X - 8, 9);
      int rows = Math.max(description.size(), id.size());
      double subtotalSpace = last ? SUBTOTAL_HEIGHT : 0;
      double height = ROW_PADDING + rows * ROW_LEADING + subtotalSpace;
      double freshSpace = PAGE_BOTTOM - CONTINUATION_TOP - TABLE_HEADER;
      if (!first && y + height > PAGE_BOTTOM && height <= freshSpace) {
        newPage(true);
        drawCategoryTableHeader(receipt.category(), true);
      }
      for (int start = 0; start < rows; ) {
        int capacity = (int) Math.floor((PAGE_BOTTOM - y - ROW_PADDING - subtotalSpace) / ROW_LEADING);
        if (capacity < 1) {
          newPage(true);
          drawCategoryTableHeader(receipt.category(), true);
          continue;
        }
        int end = Math.min(rows, start + capacity);
        double chunkHeight = ROW_PADDING + (end - start) * ROW_LEADING;
        if (shaded) fill(LEFT, y, CONTENT_WIDTH, chunkHeight, Theme.CANVAS);
        if (start == 0) {
          text(LEFT + 10, y + 5, 9, false, receipt.date().toString(), Theme.TAB_TEXT);
          rightText(AMOUNT_X, y + 5, 9, true, Money.rm(receipt.amountSen()), Theme.TEXT);
        }
        for (int i = start; i < end; i++) {
          double top = y + 5 + (i - start) * ROW_LEADING;
          if (i < id.size()) text(ID_X, top, 9, false, id.get(i), Theme.TAB_TEXT);
          if (i < description.size())
            text(DESCRIPTION_X, top, 9, false, description.get(i), Theme.TEXT);
        }
        y += chunkHeight;
        line(LEFT, y, RIGHT, y, Theme.BORDER);
        start = end;
      }
    }

    private void drawCategoryTableHeader(Category category, boolean continued) {
      fill(LEFT, y + 3, 4, 10, categoryColor(category));
      text(LEFT + 10, y + 1, 10, true,
          categoryName(category) + (continued ? " (continued)" : ""), Theme.TEXT);
      fill(LEFT, y + 18, CONTENT_WIDTH, 17, Theme.CANVAS);
      text(LEFT + 10, y + 22, 8, true, "DATE", Theme.TAB_TEXT);
      text(ID_X, y + 22, 8, true, "RECEIPT", Theme.TAB_TEXT);
      text(DESCRIPTION_X, y + 22, 8, true, "DESCRIPTION", Theme.TAB_TEXT);
      rightText(AMOUNT_X, y + 22, 8, true, "AMOUNT", Theme.TAB_TEXT);
      y += TABLE_HEADER;
    }

    private void drawFlags(List<SpendingSummary.Flag> flags) {
      ensureSpace(62);
      section("Purchases for review");
      drawParagraph(SpendingSummary.rule(), "Purchases for review");
      for (var flag : flags) {
        var receipt = flag.receipt();
        drawParagraph(receipt.date() + " | " + receipt.id() + " | " + categoryName(receipt.category())
            + " | " + Money.rm(receipt.amountSen()) + " vs. " + flag.medianRm()
            + " median (" + flag.historyCount() + " prior receipts)", "Purchases for review");
      }
    }

    private void drawSummary(String summary) {
      List<String> wrapped = wrap(summary, CONTENT_WIDTH - 28, 10);
      for (int start = 0; start < wrapped.size(); ) {
        ensureSpace(49);
        int count = Math.min(wrapped.size() - start, (int) ((PAGE_BOTTOM - y - 34) / 15));
        double height = 34 + count * 15;
        card(LEFT, y, CONTENT_WIDTH, height, Theme.ICE);
        text(LEFT + 14, y + 9, 12, true,
            start == 0 ? "Spending summary" : "Spending summary (continued)", Theme.TEXT);
        for (int i = 0; i < count; i++)
          text(LEFT + 14, y + 28 + i * 15, 10, false, wrapped.get(start + i), Theme.TAB_TEXT);
        y += height + 13;
        start += count;
      }
    }

    private void drawParagraph(String paragraph, String heading) {
      for (String row : wrap(paragraph, CONTENT_WIDTH, 10)) {
        if (y + 15 > PAGE_BOTTOM) {
          newPage(true);
          section(heading + " (continued)");
        }
        text(LEFT, y, 10, false, row, Theme.TAB_TEXT);
        y += 15;
      }
      y += 5;
    }

    private void ensureSpace(double height) {
      if (y + height > PAGE_BOTTOM) newPage(true);
    }

    private void newPage(boolean continuation) {
      pages.add(new StringBuilder(16_384));
      if (continuation) {
        text(LEFT, 37, 13, true, "Lunch Ledger", Theme.TEXT);
        text(LEFT, 56, 9, false, "Monthly receipt statement (continued)", Theme.MUTED);
        rightText(RIGHT, 56, 9, false, period, Theme.TAB_TEXT);
        line(LEFT, 74, RIGHT, 74, Theme.OUTLINE);
        y = CONTINUATION_TOP;
      }
    }

    private void section(String title) {
      text(LEFT, y, 14, true, title, Theme.TEXT);
      y += 26;
    }

    private StringBuilder canvas() {
      return pages.getLast();
    }

    private void fill(double x, double top, double width, double height, Color color) {
      canvas().append(color(color)).append(" rg ").append(format(x)).append(' ')
          .append(format(PAGE_HEIGHT - top - height)).append(' ').append(format(width))
          .append(' ').append(format(height)).append(" re f\n");
    }

    private void card(double x, double top, double width, double height, Color background) {
      double bottom = PAGE_HEIGHT - top - height;
      double upper = bottom + height;
      double right = x + width;
      double radius = 8;
      double control = radius * 0.55228475;
      canvas().append(color(background)).append(" rg ").append(color(Theme.BORDER))
          .append(" RG 0.65 w\n");
      point(x + radius, bottom); canvas().append("m\n");
      point(right - radius, bottom); canvas().append("l\n");
      point(right - radius + control, bottom); point(right, bottom + radius - control);
      point(right, bottom + radius); canvas().append("c\n");
      point(right, upper - radius); canvas().append("l\n");
      point(right, upper - radius + control); point(right - radius + control, upper);
      point(right - radius, upper); canvas().append("c\n");
      point(x + radius, upper); canvas().append("l\n");
      point(x + radius - control, upper); point(x, upper - radius + control);
      point(x, upper - radius); canvas().append("c\n");
      point(x, bottom + radius); canvas().append("l\n");
      point(x, bottom + radius - control); point(x + radius - control, bottom);
      point(x + radius, bottom); canvas().append("c h B\n");
    }

    private void point(double x, double y) {
      canvas().append(format(x)).append(' ').append(format(y)).append(' ');
    }

    private void line(double x1, double top1, double x2, double top2, Color color) {
      canvas().append(color(color)).append(" RG 0.65 w ")
          .append(format(x1)).append(' ').append(format(PAGE_HEIGHT - top1)).append(" m ")
          .append(format(x2)).append(' ').append(format(PAGE_HEIGHT - top2)).append(" l S\n");
    }

    private void text(double x, double top, double size, boolean bold, String value, Color color) {
      canvas().append("BT /").append(bold ? "F2" : "F1").append(' ')
          .append(format(size)).append(" Tf ").append(color(color)).append(" rg 1 0 0 1 ")
          .append(format(x)).append(' ').append(format(PAGE_HEIGHT - top - size))
          .append(" Tm (").append(literal(value)).append(") Tj ET\n");
    }

    private void rightText(double x, double top, double size, boolean bold, String value,
        Color color) {
      text(x - width(value, size, bold), top, size, bold, value, color);
    }

    byte[] pdf() {
      int pageCount = pages.size();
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
        StringBuilder content = pages.get(i);
        content.append(color(Theme.OUTLINE)).append(" RG 0.65 w ").append(format(LEFT)).append(" 38 m ")
            .append(format(RIGHT)).append(" 38 l S\n");
        textOn(content, LEFT, 814, 7.5, "Lunch Ledger | Private account statement");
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
      double px = rightAligned ? x - width(value, size, false) : x;
      canvas.append("BT /F1 ").append(format(size)).append(" Tf ").append(color(Theme.MUTED)).append(" rg 1 0 0 1 ")
          .append(format(px)).append(' ').append(format(PAGE_HEIGHT - top - size))
          .append(" Tm (").append(literal(value)).append(") Tj ET\n");
    }

    private void textOn(StringBuilder canvas, double x, double top, double size, String value) {
      textOn(canvas, x, top, size, value, false);
    }
  }

  private static List<String> wrap(String value, double maxWidth, double size) {
    String text = clean(value);
    List<String> lines = new ArrayList<>();
    int start = 0;
    while (start < text.length()) {
      int end = start;
      int lastSpace = -1;
      double lineWidth = 0;
      while (end < text.length()) {
        int codePoint = text.codePointAt(end);
        double nextWidth = glyphWidth(codePoint, false) * size / 1000;
        if (end > start && lineWidth + nextWidth > maxWidth) break;
        lineWidth += nextWidth;
        if (codePoint == ' ') lastSpace = end;
        end += Character.charCount(codePoint);
      }
      if (end < text.length() && text.charAt(end) != ' ' && lastSpace > start) end = lastSpace;
      lines.add(text.substring(start, end).strip());
      start = end;
      while (start < text.length() && text.charAt(start) == ' ') start++;
    }
    if (lines.isEmpty()) lines.add("");
    return lines;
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
      } else if (c >= 128) {
        // Octal escapes keep WinAnsi bytes intact when the content stream is serialized.
        literal.append('\\').append(Integer.toOctalString(c));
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

  // Advance widths in thousandths of an em for the PDF's standard Helvetica fonts, ASCII 32-126.
  private static final int[] HELVETICA = {
      278, 278, 355, 556, 556, 889, 667, 191, 333, 333, 389, 584, 278, 333, 278, 278,
      556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 278, 278, 584, 584, 584, 556,
      1015, 667, 667, 722, 722, 667, 611, 778, 722, 278, 500, 667, 556, 833, 722, 778,
      667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 278, 278, 278, 469, 556,
      333, 556, 556, 500, 556, 556, 278, 556, 556, 222, 222, 500, 222, 833, 556, 556,
      556, 556, 333, 500, 278, 556, 500, 722, 500, 500, 500, 334, 260, 334, 584
  };
  private static final int[] HELVETICA_BOLD = {
      278, 333, 474, 556, 556, 889, 722, 238, 333, 333, 389, 584, 278, 333, 278, 278,
      556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 333, 333, 584, 584, 584, 611,
      975, 722, 722, 722, 722, 667, 611, 778, 722, 278, 556, 722, 611, 833, 722, 778,
      667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 333, 278, 333, 584, 556,
      333, 556, 611, 556, 611, 556, 333, 611, 611, 278, 278, 556, 278, 889, 611, 611,
      611, 611, 389, 556, 333, 611, 556, 778, 556, 556, 500, 389, 280, 389, 584
  };

  private static int glyphWidth(int codePoint, boolean bold) {
    // Reserve up to a full em for WinAnsi glyphs outside ASCII.
    if (codePoint < 32 || codePoint > 126) return 1000;
    return (bold ? HELVETICA_BOLD : HELVETICA)[codePoint - 32];
  }

  private static double width(String value, double size, boolean bold) {
    return value.codePoints().map(codePoint -> glyphWidth(codePoint, bold)).sum() * size / 1000;
  }

  private static Color categoryColor(Category category) {
    return switch (category) {
      case FOOD -> Theme.SERIES_FOOD;
      case RENT -> Theme.SERIES_RENT;
      case TRANSPORT -> Theme.SERIES_TRANSPORT;
      case OTHER -> Theme.SERIES_OTHER;
    };
  }

  private static String color(Color color) {
    return format(color.getRed() / 255.0) + " " + format(color.getGreen() / 255.0)
        + " " + format(color.getBlue() / 255.0);
  }

  private static String format(double value) {
    return String.format(Locale.ROOT, "%.2f", value);
  }
}
