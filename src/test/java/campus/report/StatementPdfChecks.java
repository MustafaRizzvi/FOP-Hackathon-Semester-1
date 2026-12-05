package campus.report;

import campus.model.Category;
import campus.model.Plan;
import campus.service.AccountSession;
import campus.service.Accounts;
import campus.service.LedgerService;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;

/** Offline report, pagination, and corrected-receipt checks. */
public final class StatementPdfChecks {
  private static final LocalDate TODAY = LocalDate.of(2026, 12, 5);
  private static final YearMonth MONTH = YearMonth.from(TODAY);
  private static final char[] PASSWORD = "test-password".toCharArray();
  private static int checks;

  private StatementPdfChecks() {}

  public static void main(String[] args) throws Exception {
    Path root = Files.createTempDirectory("campus-pdf-checks-");
    Path output = Path.of("build", "pdf-checks").toAbsolutePath();
    Files.createDirectories(output);
    try {
      renderStatements(root, output);
      System.out.println("Passed " + checks + " statement PDF checks.");
      System.out.println("PDF samples: " + output);
    } finally {
      try (var paths = Files.walk(root)) {
        for (Path path : paths.sorted(Comparator.reverseOrder()).toArray(Path[]::new))
          Files.delete(path);
      }
    }
  }

  private static void renderStatements(Path data, Path output) throws Exception {
    Clock clock = Clock.fixed(TODAY.atStartOfDay(LedgerService.KL).toInstant(), LedgerService.KL);
    StatementPdfRenderer renderer = new StatementPdfRenderer(clock);
    AccountSession.Statement empty;
    AccountSession.Statement corrected;
    try (Accounts accounts = new Accounts(data, clock)) {
      AccountSession account = accounts.register("pdf-student", PASSWORD);
      complete(account);
      empty = account.statement(MONTH);
      Path emptyPdf = output.resolve("empty-statement.pdf");
      renderer.render(empty, emptyPdf);
      check(pageCount(emptyPdf) == 1, "An empty statement renders as one page");
      check(read(emptyPdf).contains("Month to date - December 2026"),
          "An unfinished month is labeled Month to date");
      check(read(emptyPdf).contains("No receipts recorded"), "Empty statement explains no receipts");

      var ledger = account.ledger();
      var first = ledger.confirm(ledger.review(null), "8.50", TODAY.toString(),
          Category.FOOD, "Lunch at the canteen", false);
      ledger.confirm(ledger.review(first), "8.20", TODAY.toString(),
          Category.FOOD, "Corrected lunch at the canteen", false);
      corrected = account.statement(MONTH);
      check(corrected.receipts().length == 1 && corrected.receipts()[0].revision == 2
          && corrected.receipts()[0].amount == 820,
          "The completed statement contains only the latest receipt correction");
      Path singlePdf = output.resolve("single-statement.pdf");
      renderer.render(corrected, "Arsyad summary: recorded food spending is RM 8.20.", singlePdf);
      String singleText = read(singlePdf);
      check(pageCount(singlePdf) == 1, "A short statement fits on one page");
      check(count(singleText, "T001") == 1, "A corrected receipt appears only once in the PDF");
      check(singleText.contains("RM 8.20"), "The exact corrected RM value is shown");
      check(singleText.contains("Arsyad summary"), "The supplied final summary is included");
      accounts.logout();
    }

    // Rendering a captured statement requires no signed-in account or AI service.
    Path offlineExport = output.resolve("offline-export.pdf");
    renderer.render(corrected, offlineExport);
    check(Files.size(offlineExport) > 500, "A captured statement exports while signed out and offline");

    try (Accounts accounts = new Accounts(data, clock)) {
      AccountSession account = accounts.register("many-receipts", PASSWORD);
      complete(account);
      var ledger = account.ledger();
      for (int i = 0; i < 72; i++)
        ledger.confirm(ledger.review(null), "1.00", TODAY.toString(), Category.OTHER,
            "Campus purchase number " + (i + 1) + " with a description long enough to wrap clearly",
            false);
      Path multiPdf = output.resolve("multi-statement.pdf");
      renderer.render(account.statement(MONTH),
          "Recorded spending totals RM 72.00 across 72 receipts.", multiPdf);
      String multiText = read(multiPdf);
      check(pageCount(multiPdf) > 1, "A long statement paginates across multiple pages");
      check(count(multiText, "DESCRIPTION") > 1,
          "The receipt table headings repeat on continued pages");
      check(count(multiText, "T072") == 1, "The last receipt appears exactly once");
    }
  }

  private static void complete(AccountSession account) throws Exception {
    account.saveName("PDF Student");
    account.saveAge(20);
    account.saveAllowance(40_000);
    account.saveCommitments(20_000);
    account.saveTravel(Plan.Mode.BUS, 2_000, 30);
    account.savePreferences(new AccountSession.Preferences("ANY", "VEGETARIAN"));
    account.saveDates(TODAY);
    account.confirmFirstPlan(false);
  }

  private static String read(Path path) throws Exception {
    return Files.readString(path, StandardCharsets.ISO_8859_1);
  }

  private static int pageCount(Path path) throws Exception {
    return count(read(path), "/Type /Page ");
  }

  private static int count(String text, String pattern) {
    int count = 0, at = 0;
    while ((at = text.indexOf(pattern, at)) >= 0) {
      count++;
      at += pattern.length();
    }
    return count;
  }

  private static void check(boolean condition, String label) {
    if (!condition) throw new AssertionError(label);
    checks++;
  }
}
