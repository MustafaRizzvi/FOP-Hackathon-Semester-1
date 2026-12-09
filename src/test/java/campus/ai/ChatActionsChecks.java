package campus.ai;

import campus.io.Store;
import campus.model.*;
import campus.report.StatementPdfRenderer;
import campus.service.LedgerService;
import campus.service.MonthlyStatement;
import campus.service.SpendingSummary;
import java.io.IOException;
import java.nio.file.Files;
import java.time.*;

public final class ChatActionsChecks {
  private static final LocalDate TODAY = LocalDate.of(2026, 12, 1);
  private static final String EXPENSE = """
      {"intent":"log_expense","amount":"12.00","category":"FOOD","description":"Lunch","date":"2026-12-01"}
      """;
  private static final String MEAL = """
      {"intent":"meal","area":"KK12","budget":"10.00","taste":"NOODLES","keyword":"","mood":"comfort food"}
      """;
  private static final ChatInterpreter MOCK_CONFIG =
      new ChatInterpreter("https://example.invalid/chat", "test", "test", false);

  public static void main(String[] args) throws Exception {
    var dir = Files.createTempDirectory("chat-actions-check-");
    Clock clock = Clock.fixed(TODAY.atStartOfDay(LedgerService.KL).toInstant(), LedgerService.KL);
    Expense auto;
    try (Store store = new Store(dir)) {
      LedgerService ledger = new LedgerService(clock, store);
      ledger.savePlan(new Plan(YearMonth.from(TODAY), 1600, 0, Plan.Mode.WALK, 0, 0,
          "ANY", "ANY", new LocalDate[] {TODAY, TODAY.plusDays(1)}, 2, true));

      ChatActions ambiguous = fixed("""
          {"intent":"clarify","question":"What amount did you pay in RM?"}
          """);
      var question = (ChatActions.Question) ambiguous.answer(
          "Log my lunch", TODAY, ledger.data().plan, ledger.budget(), null, null);
      check(question.text().contains("amount") && ledger.budget().actual() == 0,
          "ambiguous message asks for an amount without writing");
      var followUp = new ChatActions.FollowUp("Log my lunch", question.text());
      ChatActions clarification = new ChatActions(MOCK_CONFIG, (rules, history, message) -> {
        check(history.contains("Log my lunch") && message.equals("RM12"), "clarification history");
        return Json.read(EXPENSE);
      });
      check(clarification.answer("RM12", TODAY, ledger.data().plan, ledger.budget(), followUp, null)
          instanceof ChatActions.Purchase purchase && purchase.autoSave(), "follow-up resolves intent");

      var clear = (ChatActions.Purchase) answer(fixed(EXPENSE), "Log RM12 for lunch.", ledger);
      check(clear.autoSave() && clear.draft().category() == Category.FOOD
          && "Lunch".equals(clear.draft().description()), "clear expense qualifies for auto-save");
      check(answer(fixed(EXPENSE), "Log RM15 for lunch.", ledger) instanceof ChatActions.Question,
          "model amount has to match user input");
      check(answer(fixed(EXPENSE), "Log SGD12 for lunch.", ledger) instanceof ChatActions.Question,
          "foreign currency is rejected");

      ChatActions fiveRinggit = fixed(EXPENSE.replace("log_expense", "review_expense")
          .replace("12.00", "5.00"));
      for (String amount : new String[] {"5rm", "RM5", "5 RM", "5 ringgit", "MYR5", "5MYR"}) {
        check(answer(fiveRinggit, "I paid " + amount + " for lunch.", ledger)
            instanceof ChatActions.Purchase purchase && !purchase.autoSave()
            && purchase.draft().amount().equals("5.00"), "accepted ringgit notation: " + amount);
      }
      check(answer(fixed(EXPENSE.replace("12.00", "5.50")), "Log 5.50RM, for lunch.", ledger)
          instanceof ChatActions.Purchase, "suffix after a decimal preserves sen");
      for (String amount : new String[] {"-5rm", "5%", "5rmx", "5.001rm", "15rm"}) {
        check(answer(fiveRinggit, "I paid " + amount + " for lunch.", ledger)
            instanceof ChatActions.Question, "rejected mismatched amount: " + amount);
      }

      var request = ledger.review(null);
      var draft = clear.draft();
      auto = ledger.confirmChat(request, draft.amount(), draft.date(), draft.category(), draft.description());
      Expense retried = ledger.confirmChat(request, draft.amount(), draft.date(),
          draft.category(), draft.description());
      check(retried == auto && ledger.budget().food() == 1200 && ledger.data().revisionCount() == 1,
          "same request token cannot create a duplicate receipt");
      ChatActions summaries = new ChatActions(MOCK_CONFIG, (rules, history, message) -> {
        check(rules.contains("expense_summary") && !rules.contains("T001"),
            "summary intent is classified without ledger data");
        return Json.read("{\"intent\":\"expense_summary\",\"total\":\"999.00\"}");
      });
      var summary = (ChatActions.ExpenseSummary) answer(
          summaries, "Can you give me a summary of my expenses so far", ledger);
      check(summary.budget().actual() == 1200 && summary.budget().food() == 1200
          && summary.month().equals(YearMonth.from(TODAY)) && ledger.data().revisionCount() == 1,
          "summary uses current ledger totals and makes no writes");
      ledger.undoChat(request);
      summary = (ChatActions.ExpenseSummary) answer(summaries, "Summarize my expenses", ledger);
      check(summary.budget().actual() == 0, "summary excludes undone expenses");
      check(answer(fixed("{\"intent\":\"budget_summary\"}"), "What can I spend?", ledger)
          instanceof ChatActions.BudgetSummary balance
          && balance.budget().available() == 1600 && balance.budget().cap() == 800,
          "current balance and lunch cap come from the saved plan and ledger");
      check(ledger.data().latest(auto.id) == null && ledger.budget().food() == 0,
          "undo removes receipt from active totals");
      try {
        ledger.confirmChat(request, draft.amount(), draft.date(), draft.category(), draft.description());
        throw new AssertionError("undo still consumes the request token");
      } catch (ValidationException expected) {
        check(ledger.budget().actual() == 0, "retry after undo does not resurrect receipt");
      }

      int[] attempts = {0};
      ChatActions outage = new ChatActions(MOCK_CONFIG, (rules, history, text) -> {
        if (attempts[0]++ == 0) throw new IOException("mock provider failure");
        return Json.read(EXPENSE);
      });
      try {
        answer(outage, "Log RM12 for lunch.", ledger);
        throw new AssertionError("provider failure should reach the caller");
      } catch (IOException expected) {
        check(ledger.budget().actual() == 0, "API failure has no ledger effect");
      }
      check(answer(outage, "Log RM12 for lunch.", ledger) instanceof ChatActions.Purchase,
          "request can be reattempted after provider failure");

      var missing = new ChatActions(new ChatInterpreter(null, null, null, false));
      check(answer(missing, "Log RM12 for lunch.", ledger) instanceof ChatActions.Message message
          && message.text().contains("ILMUCODE_API_URL") && message.text().contains("ILMUCODE_MODEL"),
          "missing configuration names the settings");

      ChatActions meals = new ChatActions(MOCK_CONFIG, (rules, history, text) -> {
        if (!history.isEmpty()) throw new AssertionError("unexpected history in meal query");
        if (rules.contains("numbered menu")) {
          check(text.contains("comfort food") && !text.contains("Suggest noodles"),
              "ranking receives extracted preference and matching rows only");
          return Json.read("{\"picks\":[1,2]}");
        }
        return Json.read(text.contains("RM10") ? MEAL : MEAL.replace("10.00", ""));
      });
      var dishes = (ChatActions.Meals) answer(meals, "Suggest noodles under RM10 in KK12", ledger);
      check(dishes.ceiling() == 1000 && !dishes.savedCap() && dishes.dishes().size() == 2
          && dishes.dishes().stream().allMatch(d -> d.item().priceSen() <= 1000
              && d.outlet().location().startsWith("KK12") && !d.item().name().isBlank()
              && !d.outlet().name().isBlank()), "budget, area and real catalogue details");
      var capped = (ChatActions.Meals) answer(meals, "Suggest noodles in KK12", ledger);
      check(capped.savedCap() && capped.ceiling() == 800
          && capped.dishes().stream().allMatch(d -> d.item().priceSen() <= 800), "saved cap is applied");
      check(answer(fixed(MEAL.replace("10.00", "0.01")), "Noodles under RM0.01 in KK12", ledger)
          instanceof ChatActions.Message none && none.text().startsWith("No Ondewei dishes match"),
          "empty filter returns a no-match message without a ranking request");

      ChatActions general = new ChatActions(MOCK_CONFIG, (rules, history, text) -> {
        check(history.contains("What can you do?") && history.contains("Lunch Finder"),
            "general chat keeps the previous exchange");
        return Json.read("{\"intent\":\"chat\",\"reply\":\"You can browse cafes in Lunch Finder.\"}");
      });
      var previous = new ChatActions.Exchange("What can you do?", "I can help you use Lunch Finder.");
      check(general.answer("How do I use it?", TODAY, ledger.data().plan, ledger.budget(),
          null, null, previous) instanceof ChatActions.Conversation chat
          && chat.text().contains("Lunch Finder"), "general questions receive a model reply");

      ChatActions cafes = new ChatActions(MOCK_CONFIG, (rules, history, text) ->
          rules.contains("numbered menu") ? Json.read("{\"picks\":[1]}")
              : Json.read("""
                  {"intent":"meal","area":"KK12","budget":"6.00","taste":"","keyword":"","mood":"","type":"drink"}
                  """));
      var drinks = (ChatActions.Meals) answer(cafes, "Which cafe has drinks under RM6 in KK12?", ledger);
      check(drinks.dishes().getFirst().item().type().equals("Minuman")
          && drinks.dishes().getFirst().outlet().location().startsWith("KK12")
          && drinks.dishes().getFirst().item().priceSen() <= 600,
          "cafe drink recommendations use real catalogue prices and outlets");

      ChatActions localCafes = new ChatActions(MOCK_CONFIG, (rules, history, text) -> {
        throw new AssertionError("Simple cafe searches should use the bundled catalogue directly");
      });
      var recommended = (ChatActions.Meals) answer(
          localCafes, "Suggest cafes in KK12 under RM10", ledger);
      check(recommended.ceiling() == 1000 && recommended.dishes().size() == 3
          && recommended.dishes().stream().allMatch(d -> d.item().priceSen() <= 1000
              && d.outlet().location().startsWith("KK12"))
          && recommended.dishes().stream().map(d -> d.outlet().id()).distinct().count() == 3,
          "simple cafe search returns distinct real outlets within the selected area and budget");
      var suffixBudget = (ChatActions.Meals) answer(
          localCafes, "Recommend cafés under 6rm near KK12", ledger);
      check(suffixBudget.ceiling() == 600 && !suffixBudget.dishes().isEmpty()
          && suffixBudget.dishes().stream().allMatch(d -> d.item().priceSen() <= 600),
          "cafe search accepts the budget before the area and ringgit suffixes");
      check(answer(fixed("{\"intent\":\"chat\",\"reply\":\"Try Cafe Name.\"}"),
          "Suggest cafes that sell matcha", ledger) instanceof ChatActions.Question,
          "free-form AI text cannot provide cafe listings");

      var campusShawarma = (ChatActions.Meals) answer(
          localCafes, "I feel like eating a shawarma today", ledger);
      var expectedOutlets = campus.service.MealFinder.chatDishes(
          campus.service.MealFinder.loadOndewei(), "shawarma", java.util.List.of(),
          null, null, null, null, true).stream().map(d -> d.outlet().id())
          .collect(java.util.stream.Collectors.toSet());
      check(expectedOutlets.size() > 1 && campusShawarma.ceiling() == null
          && campusShawarma.dishes().size() == expectedOutlets.size()
          && campusShawarma.dishes().stream().allMatch(d -> expectedOutlets.contains(d.outlet().id())),
          "named campus craving lists every matching outlet without applying the default lunch cap");

      var kps = new ChatActions.Meals(java.util.List.of(), "KPS", 700L, false);
      var kpsSearch = new ChatActions.Exchange("Lunch near KPS under RM7",
          "Showed matching Ondewei listings.", kps);
      var rotiPlan = new Plan(YearMonth.from(TODAY), 1600, 0, Plan.Mode.WALK, 0, 0,
          "ROTI", "ANY", new LocalDate[] {TODAY}, 1, true);
      var shawarma = (ChatActions.Meals) localCafes.answer("any shawarma?", TODAY, rotiPlan,
          ledger.budget(), null, null, kpsSearch);
      check(shawarma.dishes().size() == 3 && shawarma.ceiling() == 700
          && shawarma.dishes().stream().allMatch(d -> d.outlet().name().equals("NOVI CAFE KPS")
              && d.item().name().startsWith("Shawarma") && d.item().priceSen() <= 700)
          && shawarma.dishes().getFirst().item().name().equals("Shawarma Chicken")
          && shawarma.dishes().getFirst().item().priceSen() == 500,
          "dish follow-up reuses the KPS search and budget and finds the actual listings");
      check(localCafes.answer("any nonexistent dish?", TODAY, rotiPlan, ledger.budget(),
          null, null, kpsSearch) instanceof ChatActions.Message noDish
          && noDish.text().contains("in KPS"), "missing dish uses a scoped catalogue no-match");

      Expense manual = ledger.confirm(ledger.review(null), "3.00", TODAY.toString(),
          Category.FOOD, "Manual lunch", false);
      check(!manual.id.equals(auto.id) && ledger.budget().food() == 300,
          "manual entry works through the existing confirmation flow");
    }
    try (Store store = new Store(dir)) {
      LedgerService reopened = new LedgerService(clock, store);
      check(reopened.data().latest(auto.id) == null && reopened.budget().food() == 300,
          "undo remains in effect after reopening");
    }
    statementSummaries(dir.resolve("summary-cases"), clock);
    System.out.println("ChatActionsChecks passed: mock expense, clarification, retry, undo, outage, manual entry, summaries, conversation and catalogue queries.");
  }

  private static void statementSummaries(java.nio.file.Path dir, Clock clock) throws Exception {
    var month = YearMonth.from(TODAY);
    var prior = month.minusMonths(1);
    try (Store store = new Store(dir)) {
      LedgerService ledger = new LedgerService(clock, store);
      ledger.savePlan(summaryPlan(month));
      var empty = MonthlyStatement.forLedger(ledger, TODAY);
      var spending = SpendingSummary.forStatement(empty, ledger, ledger.data());
      check(exportSummary(dir, "empty", empty, spending, StatementSummary.generate(
          MOCK_CONFIG, empty, spending)).contains("No payments were recorded"), "empty PDF summary");

      ledger.confirm(ledger.review(null), "300", TODAY.toString(), Category.RENT,
          "Private rent description", false);
      var sparse = MonthlyStatement.forLedger(ledger, TODAY);
      spending = SpendingSummary.forStatement(sparse, ledger, ledger.data());
      var unavailable = new ChatInterpreter(null, null, null, false);
      String sparsePdf = exportSummary(dir, "sparse", sparse, spending,
          StatementSummary.generate(unavailable, sparse, spending));
      check(sparsePdf.contains("Recorded spending was RM 300.00")
          && sparsePdf.contains("insufficient prior history")
          && !sparsePdf.contains("Purchases for review"), "sparse rent PDF");

      var priorStart = Clock.fixed(prior.atDay(1).atStartOfDay(LedgerService.KL).toInstant(),
          LedgerService.KL);
      new LedgerService(priorStart, store).savePlan(summaryPlan(prior));
      var priorClock = Clock.fixed(prior.atDay(3).atStartOfDay(LedgerService.KL).toInstant(),
          LedgerService.KL);
      var history = new LedgerService(priorClock, store);
      for (int day = 1; day <= 3; day++) {
        String date = prior.atDay(day).toString();
        history.confirm(history.review(null), "15", date, Category.FOOD, "Prior lunch", false);
        history.confirm(history.review(null), "300", date, Category.RENT, "Prior rent", false);
      }

      Expense lunch = ledger.confirm(ledger.review(null), "15", TODAY.toString(),
          Category.FOOD, "Private lunch description", false);
      var normal = MonthlyStatement.forLedger(ledger, TODAY);
      spending = SpendingSummary.forStatement(normal, ledger, ledger.data());
      String normalPdf = exportSummary(dir, "normal", normal, spending,
          StatementSummary.generate(unavailable, normal, spending));
      check(spending.comparableCount() == 2 && spending.flags().isEmpty()
          && normalPdf.contains("Recorded spending was RM 315.00")
          && normalPdf.contains("No comparable purchases") && !normalPdf.contains("Purchases for review"),
          "normal lunch and rent are comparable without flags");

      ledger.confirm(ledger.review(lunch), "30", TODAY.toString(), Category.FOOD,
          "Private lunch description", false);
      var unusual = MonthlyStatement.forLedger(ledger, TODAY);
      spending = SpendingSummary.forStatement(unusual, ledger, ledger.data());
      check(spending.receiptCount() == 2 && spending.flags().size() == 1
          && spending.flags().getFirst().receipt().category() == Category.FOOD
          && spending.flags().getFirst().historyCount() == 3, "only the revised lunch is flagged");

      String generated = StatementSummary.generate((rules, historyText, data) -> {
        if (!historyText.isEmpty() || data.contains("Private") || data.contains("T001")
            || data.contains(TODAY.toString()) || !data.contains("{FLAG_MEDIAN} = RM 15.00"))
          throw new AssertionError("summary request must send only aggregates and comparison figures");
        return Json.read("""
            {"summary":"Total spending was {TOTAL}. {FLAGS} purchase is for review: food spending of {FLAG_AMOUNT} against a median of {FLAG_MEDIAN}."}
            """);
      }, unusual, spending);
      String aiPdf = exportSummary(dir, "ai-summary", unusual, spending, generated);
      check(aiPdf.contains("Total spending was RM 330.00")
          && aiPdf.contains("RM 30.00 vs. RM 15.00 median")
          && aiPdf.contains("Purchases for review"), "AI summary and exact review flag in PDF");

      String failed = StatementSummary.generate((rules, historyText, data) -> {
        throw new IOException("Mock API outage");
      }, unusual, spending);
      String fallbackPdf = exportSummary(dir, "api-failure", unusual, spending, failed);
      check(fallbackPdf.contains("Recorded spending was RM 330.00")
          && fallbackPdf.contains("1 purchase met the review threshold")
          && fallbackPdf.contains("RM 30.00 vs. RM 15.00 median")
          && fallbackPdf.contains("Private lunch description")
          && fallbackPdf.contains("Private rent description"), "API failure keeps the full PDF");
      check(StatementSummary.generate((rules, historyText, data) -> Json.read("""
          {"summary":"{TOTAL} was spent, including 999 on one item."}
          """), unusual, spending).equals(failed), "unverified model numbers trigger fallback");
    }
    System.out.println("Statement PDFs passed: empty, sparse, normal, unusual lunch, AI summary and API failure.");
  }

  private static Plan summaryPlan(YearMonth month) throws Exception {
    return new Plan(month, 60000, 30000, Plan.Mode.WALK, 0, 0,
        "ANY", "ANY", new LocalDate[] {month.atDay(1)}, 1, true);
  }

  private static String exportSummary(java.nio.file.Path dir, String name, MonthlyStatement statement,
      SpendingSummary spending, String summary) throws Exception {
    var pdf = dir.resolve(name + ".pdf");
    new StatementPdfRenderer().render(statement, summary, spending.flags(), pdf);
    return Files.readString(pdf, java.nio.charset.StandardCharsets.ISO_8859_1);
  }

  private static ChatActions fixed(String response) {
    return new ChatActions(MOCK_CONFIG, (rules, history, text) -> Json.read(response));
  }

  private static ChatActions.Result answer(ChatActions chat, String text, LedgerService ledger)
      throws Exception {
    return chat.answer(text, TODAY, ledger.data().plan, ledger.budget(), null, null);
  }

  private static void check(boolean condition, String label) {
    if (!condition) throw new AssertionError(label);
  }
}
