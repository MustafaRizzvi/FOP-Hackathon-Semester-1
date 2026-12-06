package campus.ui;

import static campus.ui.Style.*;
import static campus.model.Money.rm;
import campus.model.Category;
import campus.service.MonthlyStatement;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Arrays;
import java.util.Base64;
import java.util.OptionalLong;
import java.util.zip.DeflaterOutputStream;

/** Draw pages with the same system fonts as Swing, then embed lossless RGB pages in a PDF. */
final class ReceiptBook {
  private final MonthlyStatement report;
  private final String student;
  private byte[][] pages = new byte[4][];
  private int count;
  private BufferedImage page;
  private Graphics2D g;
  private int y;

  private ReceiptBook(MonthlyStatement report, String student) {
    this.report = report;
    this.student = student;
  }

  static String description(MonthlyStatement.Line line) {
    return line.description().replaceFirst(" \\[[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}\\]$", "");
  }

  static void save(Path target, MonthlyStatement report, String student, boolean draft) throws IOException {
    ReceiptBook book = new ReceiptBook(report, student);
    book.draw();
    byte[] pdf = book.pdf();
    Path temp = Files.createTempFile(target.toAbsolutePath().getParent(), "receipt-book-", ".tmp");
    try {
      Files.write(temp, draft ? book.email(pdf) : pdf);
      Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } finally {
      Files.deleteIfExists(temp);
    }
  }

  private byte[] email(byte[] pdf) {
    String boundary = "LunchLedger_" + java.util.UUID.randomUUID();
    var encoder = Base64.getMimeEncoder();
    String body = month(report.month) + " through " + report.cutoff + "\n" + report.summary
        + "\nFood spent " + rm(report.foodActualSen) + " · Target " + amount(report.foodTargetSen)
        + "\nSee the attached receipt book for all categories and weekly spending.";
    String message = String.join("\r\n",
        "X-Unsent: 1", "Subject: Lunch Ledger - " + report.month, "MIME-Version: 1.0",
        "Content-Type: multipart/mixed; boundary=\"" + boundary + "\"", "", "--" + boundary,
        "Content-Type: text/plain; charset=UTF-8", "Content-Transfer-Encoding: base64", "",
        encoder.encodeToString(body.getBytes(StandardCharsets.UTF_8)), "--" + boundary,
        "Content-Type: application/pdf", "Content-Transfer-Encoding: base64",
        "Content-Disposition: attachment; filename=\"Receipts-" + report.month + ".pdf\"", "",
        encoder.encodeToString(pdf), "--" + boundary + "--", "");
    return message.getBytes(StandardCharsets.US_ASCII);
  }

  private static String amount(OptionalLong value) {
    return value.isPresent() ? rm(value.getAsLong()) : "No plan";
  }

  private void start() {
    page = new BufferedImage(1190, 1684, BufferedImage.TYPE_INT_RGB);
    g = page.createGraphics();
    g.scale(2, 2);
    g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    g.setColor(WHITE);
    g.fillRect(0, 0, 595, 842);
    g.setColor(PINE);
    g.fillRect(0, 0, 595, 92);
    g.setColor(WHITE);
    g.setFont(sans(10, Font.BOLD));
    g.drawString("LUNCH LEDGER    /    RECEIPT BOOK", 36, 30);
    g.setFont(serif(24));
    g.drawString(month(report.month), 36, 65);
    g.setFont(sans(11, Font.PLAIN));
    right("Through " + report.cutoff, 63);
    g.setColor(MUTED);
    g.drawString("Account  " + report.accountId, 36, 817);
    right("Page " + (count + 1), 817);
    y = 118;
  }

  private void right(String text, int baseline) {
    g.drawString(text, 559 - g.getFontMetrics().stringWidth(text), baseline);
  }

  private void finish() throws IOException {
    g.dispose();
    var bytes = new ByteArrayOutputStream();
    try (var compressed = new DeflaterOutputStream(bytes)) {
      byte[] rgb = new byte[page.getWidth() * 3];
      for (int row = 0; row < page.getHeight(); row++) {
        int pos = 0;
        for (int x = 0; x < page.getWidth(); x++) {
          int pixel = page.getRGB(x, row);
          rgb[pos++] = (byte) (pixel >> 16);
          rgb[pos++] = (byte) (pixel >> 8);
          rgb[pos++] = (byte) pixel;
        }
        compressed.write(rgb);
      }
    }
    if (count == pages.length) pages = Arrays.copyOf(pages, count * 2);
    pages[count++] = bytes.toByteArray();
  }

  private void room(int height) throws IOException {
    if (y + height <= 795) return;
    finish();
    start();
  }

  private void row(String name, String amount, boolean heading) throws IOException {
    room(26);
    if (heading) {
      g.setColor(PALE);
      g.fillRect(30, y - 15, 535, 23);
    }
    g.setColor(heading ? PINE : INK);
    g.setFont(sans(11, heading ? Font.BOLD : Font.PLAIN));
    g.drawString(name, 36, y);
    right(amount, y);
    y += heading ? 27 : 20;
  }

  private void paragraph(String text) throws IOException {
    String left = text.replaceAll("\\s+", " ").strip();
    while (!left.isEmpty()) {
      room(17);
      g.setFont(sans(10, Font.PLAIN));
      g.setColor(MUTED);
      int end = left.length();
      while (g.getFontMetrics().stringWidth(left.substring(0, end)) > 517)
        end = left.offsetByCodePoints(end, -1);
      if (end < left.length() && left.lastIndexOf(' ', end) > 0) end = left.lastIndexOf(' ', end);
      g.drawString(left.substring(0, end), 36, y);
      left = left.substring(end).stripLeading();
      y += 16;
    }
    y += 8;
  }

  private void draw() throws IOException {
    start();
    paragraph(student);
    row("Total payments", rm(report.totalSen), true);
    row("Food spent", rm(report.foodActualSen), false);
    row("Original monthly food target", amount(report.foodTargetSen), false);
    row("Unpaid rent", amount(report.unpaidRentSen), false);
    row("Unpaid transport", amount(report.unpaidTransportSen), false);
    paragraph(report.summary);
    row("Weekly spending", "All categories", true);
    for (int i = 0; i < report.weekCount(); i++) {
      var week = report.week(i);
      row(date(week.start()) + " – " + date(week.end()), rm(week.totalSen()), false);
    }
    for (Category category : Category.values()) {
      var group = report.group(category);
      y += 8;
      room(group.count() > 0 ? 96 : 30);
      row(pretty(category.name()) + "  ·  " + group.count() + " receipts", rm(group.totalSen), true);
      for (int i = 0; i < group.count(); i++) {
        var line = group.line(i);
        room(70);
        row(date(line.date()) + "   ·   " + pretty(category.name()) + "   ·   " + line.id()
            + "   ·   Revision " + line.revision(), rm(line.amountSen()), false);
        paragraph(description(line));
      }
    }
    finish();
  }

  private final ByteArrayOutputStream out = new ByteArrayOutputStream();
  private int[] offsets;
  private void ascii(String s) { out.writeBytes(s.getBytes(StandardCharsets.US_ASCII)); }
  private void object(int id, String value) {
    offsets[id] = out.size();
    ascii(id + " 0 obj\n" + value + "\nendobj\n");
  }

  private byte[] pdf() {
    offsets = new int[3 + count * 3];
    ascii("%PDF-1.4\n");
    object(1, "<< /Type /Catalog /Pages 2 0 R >>");
    StringBuilder kids = new StringBuilder();
    for (int i = 0; i < count; i++) kids.append(3 + i * 3).append(" 0 R ");
    object(2, "<< /Type /Pages /Kids [" + kids + "] /Count " + count + " >>");
    for (int i = 0; i < count; i++) {
      int id = 3 + i * 3;
      object(id, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /XObject << /Img "
          + (id + 2) + " 0 R >> >> /Contents " + (id + 1) + " 0 R >>");
      String draw = "q 595 0 0 842 0 0 cm /Img Do Q\n";
      object(id + 1, "<< /Length " + draw.length() + " >>\nstream\n" + draw + "endstream");
      offsets[id + 2] = out.size();
      ascii((id + 2) + " 0 obj\n<< /Type /XObject /Subtype /Image /Width 1190 /Height 1684 "
          + "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /FlateDecode /Length "
          + pages[i].length + " >>\nstream\n");
      out.writeBytes(pages[i]);
      ascii("\nendstream\nendobj\n");
    }
    int xref = out.size();
    ascii("xref\n0 " + offsets.length + "\n0000000000 65535 f \n");
    for (int i = 1; i < offsets.length; i++)
      ascii(String.format(java.util.Locale.ROOT, "%010d 00000 n \n", offsets[i]));
    ascii("trailer\n<< /Size " + offsets.length + " /Root 1 0 R >>\nstartxref\n" + xref + "\n%%EOF\n");
    return out.toByteArray();
  }
}
