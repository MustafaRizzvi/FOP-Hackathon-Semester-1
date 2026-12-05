package campus.ai;

import campus.model.Category;
import campus.model.Money;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;

/** Focused HTTP and conversation checks for ChatInterpreter. */
public final class ChatInterpreterChecks {
  private static final LocalDate TODAY = LocalDate.of(2026, 12, 1);
  private static int checks;

  private ChatInterpreterChecks() {}

  @FunctionalInterface
  private interface Task {
    void run() throws Exception;
  }

  private static final class Fixture implements AutoCloseable {
    final HttpServer server;
    volatile String content;
    volatile String rawEnvelope;
    volatile String requestBody = "";
    volatile String authorization = "";
    volatile int status = 200;
    volatile int requestCount;
    volatile long delayMillis;

    Fixture(String content) throws IOException {
      this.content = content;
      server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
      server.createContext(
          "/chat",
          exchange -> {
            requestCount++;
            requestBody =
                new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            authorization = exchange.getRequestHeaders().getFirst("Authorization");
            try {
              if (delayMillis > 0) Thread.sleep(delayMillis);
              String activeContent = this.content;
              String response =
                  rawEnvelope != null
                      ? rawEnvelope
                      : "{\"choices\":[{\"message\":{\"content\":"
                          + Json.quote(activeContent)
                          + "}}]}";
              byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
              exchange.sendResponseHeaders(status, bytes.length);
              exchange.getResponseBody().write(bytes);
            } catch (InterruptedException ex) {
              Thread.currentThread().interrupt();
            } catch (IOException ignored) {
              // A timed-out client may close the exchange before this fixture writes its reply.
            } finally {
              exchange.close();
            }
          });
      server.start();
    }

    String endpoint() {
      return "http://127.0.0.1:" + server.getAddress().getPort() + "/chat";
    }

    @Override
    public void close() {
      server.stop(0);
    }
  }

  private static void check(boolean condition, String label) {
    if (!condition) throw new AssertionError(label);
    checks++;
  }

  private static <T extends Exception> T rejects(
      Class<T> expected, Task task, String label) throws Exception {
    try {
      task.run();
    } catch (Exception ex) {
      if (!expected.isInstance(ex))
        throw new AssertionError(label + ": expected " + expected.getSimpleName()
            + " but received " + ex.getClass().getSimpleName(), ex);
      checks++;
      return expected.cast(ex);
    }
    throw new AssertionError(label + ": expected " + expected.getSimpleName());
  }

  private static String draft(String amount, String category) {
    return "{\"amount\":\""
        + amount
        + "\",\"date\":\"2026-12-01\",\"description\":\"Expense\",\"category\":\""
        + category
        + "\",\"needsClarification\":false}";
  }

  private static ChatInterpreter live(Fixture fixture) {
    return new ChatInterpreter(fixture.endpoint(), "fixture-model", "fixture-secret", false);
  }

  private static void singleDraftContract() throws Exception {
    try (Fixture fixture =
        new Fixture(
            "{\"amount\":\"8.50\",\"date\":\"2026-12-01\",\"description\":\"Lunch at the canteen\","
                + "\"category\":\"FOOD\",\"needsClarification\":false}")) {
      ChatInterpreter interpreter = live(fixture);
      ChatInterpreter.Reply reply =
          interpreter.interpret("I spent RM 8.50 on lunch at the canteen.", TODAY, null);
      Draft draft = reply.drafts()[0];
      check(reply.outcome() == ChatInterpreter.Outcome.SINGLE_DRAFT, "single outcome");
      check(draft.amount().equals("8.50"), "exact decimal text preserved");
      check(draft.date().equals("2026-12-01"), "Kuala Lumpur date accepted");
      check(draft.category() == Category.FOOD, "single category decoded");
      check(fixture.requestBody.contains("2026-12-01"), "Kuala Lumpur date sent");
      for (Category category : Category.values())
        check(
            fixture.requestBody.contains(category.name()),
            "permitted category sent: " + category.name());
      check(fixture.requestBody.contains("\"model\":\"fixture-model\""), "configured model sent");
      check(
          "Bearer fixture-secret".equals(fixture.authorization),
          "configured credential sent as bearer authorization");
      check(!fixture.requestBody.contains("fixture-secret"), "credential omitted from prompt body");

      fixture.content = fixture.content.replace("\"category\":\"FOOD\"", "\"category\":\" food \"");
      ChatInterpreter.Reply normalized =
          interpreter.interpret("I spent RM 8.50 on lunch at the canteen.", TODAY, null);
      check(
          normalized.drafts()[0].category() == Category.FOOD,
          "category case and surrounding spaces normalized");
    }
  }

  private static void splitConversation() throws Exception {
    String question =
        "{\"needsClarification\":true,\"total\":\"12.00\",\"categories\":[\"FOOD\","
            + "\"TRANSPORT\"],\"question\":\"How much was lunch and how much was the bus fare?\"}";
    try (Fixture fixture = new Fixture(question)) {
      ChatInterpreter interpreter = live(fixture);
      ChatInterpreter.Reply clarified =
          interpreter.interpret("Lunch and bus fare came to RM 12.", TODAY, null);
      ChatInterpreter.Split split = clarified.split();
      check(clarified.outcome() == ChatInterpreter.Outcome.CLARIFICATION, "clarification outcome");
      check(clarified.drafts().length == 0, "clarification creates no draft");
      check(
          split.question().equals("How much was lunch and how much was the bus fare?")
              && split.total() == 1200
              && split.first() == Category.FOOD
              && split.second() == Category.TRANSPORT,
          "split question keeps total and agreed category order");

      fixture.content = "[" + draft("8", "FOOD") + "," + draft("4", "TRANSPORT") + "]";
      check(Json.read(fixture.content).kind == '[' && Json.read(fixture.content).size() == 2,
          "fixture split JSON parses");
      ChatInterpreter.Reply resolved =
          interpreter.interpret("RM 8 and RM 4.", TODAY, split);
      check(resolved.outcome() == ChatInterpreter.Outcome.RESOLVED_SPLIT, "resolved split outcome");
      check(resolved.drafts().length == 2, "resolved split has two drafts");
      check(
          resolved.drafts()[0].category() == Category.FOOD
              && resolved.drafts()[1].category() == Category.TRANSPORT,
          "resolved category order preserved");
      check(
          Money.parse(resolved.drafts()[0].amount(), "First")
                  + Money.parse(resolved.drafts()[1].amount(), "Second")
              == split.total(),
          "resolved amounts equal the original total");
      check(
          fixture.requestBody.contains("Lunch and bus fare came to RM 12.")
              && fixture.requestBody.contains("How much was lunch")
              && fixture.requestBody.contains("RM 8 and RM 4.")
              && fixture.requestBody.contains("Agreed category order"),
          "follow-up request retains conversation context");

      fixture.content = "[" + draft("8", "FOOD") + "," + draft("5", "TRANSPORT") + "]";
      ChatInterpreter.ManualReviewException mismatch =
          rejects(
              ChatInterpreter.ManualReviewException.class,
              () -> interpreter.interpret("RM 8 and RM 5.", TODAY, split),
              "split total mismatch");
      check(mismatch.outcome() == ChatInterpreter.Outcome.MANUAL_REVIEW_REQUIRED,
          "mismatch requests manual review");
      check(
          mismatch.getMessage().contains("RM 12.00")
              && mismatch.getMessage().contains("Lunch and bus fare came to RM 12.")
              && mismatch.getMessage().contains("RM 8 and RM 5."),
          "mismatch preserves both conversation turns");

      fixture.content = "[" + draft("8", "TRANSPORT") + "," + draft("4", "FOOD") + "]";
      rejects(
          ChatInterpreter.ManualReviewException.class,
          () -> interpreter.interpret("RM 8 and RM 4.", TODAY, split),
          "reversed split categories");
    }
  }

  private static void responseValidation() throws Exception {
    try (Fixture fixture = new Fixture("{\"amount\":")) {
      ChatInterpreter.ManualReviewException malformed =
          rejects(
              ChatInterpreter.ManualReviewException.class,
              () -> live(fixture).interpret("Lunch RM 8.50", TODAY, null),
              "malformed model JSON");
      check(malformed.getMessage().contains("malformed JSON"), "malformed JSON has useful error");
      check(malformed.originalMessage().contains("Lunch RM 8.50"), "malformed response keeps input");
    }

    try (Fixture fixture =
        new Fixture(
            "{\"id\":\"T999\",\"amount\":\"8.50\",\"date\":\"2026-12-01\","
                + "\"description\":\"Lunch\",\"category\":\"FOOD\",\"needsClarification\":false}")) {
      rejects(
          ChatInterpreter.ManualReviewException.class,
          () -> live(fixture).interpret("Lunch RM 8.50", TODAY, null),
          "unexpected model field");
    }

    try (Fixture fixture = new Fixture("{\"error\":\"The amount is unclear.\"}")) {
      ChatInterpreter.ManualReviewException missing =
          rejects(
              ChatInterpreter.ManualReviewException.class,
              () -> live(fixture).interpret("Lunch and transit", TODAY, null),
              "explicit ambiguous-information response");
      check(missing.getMessage().contains("The amount is unclear."), "model reason shown");
      check(missing.originalMessage().equals("Lunch and transit"), "ambiguous input retained");
    }

    try (Fixture fixture =
        new Fixture(
            "{\"amount\":8.50,\"date\":\"2026-12-01\",\"description\":\"Lunch\","
                + "\"category\":\"FOOD\",\"needsClarification\":false}")) {
      ChatInterpreter.ManualReviewArgumentException numericAmount =
          rejects(
              ChatInterpreter.ManualReviewArgumentException.class,
              () -> live(fixture).interpret("Lunch RM 8.50", TODAY, null),
              "amount must be a JSON string");
      check(numericAmount.outcome() == ChatInterpreter.Outcome.MANUAL_REVIEW_REQUIRED,
          "numeric amount routes to manual review");
      check(numericAmount.getMessage().contains("Lunch RM 8.50"), "amount error keeps input");
    }

    try (Fixture fixture = new Fixture("{}")) {
      fixture.rawEnvelope = "{malformed";
      rejects(
          ChatInterpreter.ManualReviewException.class,
          () -> live(fixture).interpret("Lunch RM 8.50", TODAY, null),
          "malformed HTTP JSON envelope");
    }
  }

  private static void endpointFailures() throws Exception {
    ChatInterpreter unconfigured = new ChatInterpreter(null, null, null, false);
    check(unconfigured.mode().contains("Manual entry"), "unconfigured mode is visible");
    ChatInterpreter.ManualReviewException missingConfig =
        rejects(
            ChatInterpreter.ManualReviewException.class,
            () -> unconfigured.interpret("Lunch RM 8.50", TODAY, null),
            "missing AI configuration");
    check(
        missingConfig.getMessage().contains("LUNCH_AI_URL")
            && missingConfig.getMessage().contains("LUNCH_AI_MODEL")
            && missingConfig.getMessage().contains("Lunch RM 8.50"),
        "configuration error gives setup and recovery context");

    try (Fixture fixture = new Fixture(draft("8.50", "FOOD"))) {
      fixture.status = 503;
      ChatInterpreter.ManualReviewException status =
          rejects(
              ChatInterpreter.ManualReviewException.class,
              () -> live(fixture).interpret("Lunch RM 8.50", TODAY, null),
              "non-success HTTP status");
      check(status.getMessage().contains("HTTP 503"), "HTTP status is shown");
      check(status.originalMessage().contains("Lunch RM 8.50"), "HTTP error keeps input");
    }

    try (Fixture fixture = new Fixture(draft("8.50", "FOOD"))) {
      fixture.delayMillis = 500;
      ChatInterpreter interpreter =
          new ChatInterpreter(
              fixture.endpoint(), "fixture-model", null, false, Duration.ofMillis(100));
      ChatInterpreter.ManualReviewException timeout =
          rejects(
              ChatInterpreter.ManualReviewException.class,
              () -> interpreter.interpret("Lunch RM 8.50", TODAY, null),
              "HTTP timeout");
      check(timeout.getMessage().contains("timed out"), "timeout has useful error");
      check(timeout.originalMessage().contains("Lunch RM 8.50"), "timeout keeps input");
    }

    ChatInterpreter unconfiguredCredential = new ChatInterpreter("", "model", null, false);
    rejects(
        ChatInterpreter.ManualReviewException.class,
        () -> unconfiguredCredential.interpret("Lunch RM 8.50", TODAY, null),
        "blank endpoint is missing configuration");
  }

  private static void currencyAndOfflineRehearsal() throws Exception {
    ChatInterpreter noEndpoint = new ChatInterpreter(null, null, null, false);
    ChatInterpreter.ManualReviewException currency =
        rejects(
            ChatInterpreter.ManualReviewException.class,
            () -> noEndpoint.interpret("Lunch cost USD 12", TODAY, null),
            "unsupported currency");
    check(currency.getMessage().contains("RM"), "currency error names supported currency");

    ChatInterpreter rehearsal = new ChatInterpreter(null, null, null, true);
    check(
        rehearsal.mode().equals("Offline scripted rehearsal"),
        "offline rehearsal is visibly labelled");
    ChatInterpreter.Reply clarified =
        rehearsal.interpret("Lunch and bus fare came to RM 12.", TODAY, null);
    check(clarified.outcome() == ChatInterpreter.Outcome.CLARIFICATION, "offline question outcome");
    ChatInterpreter.Reply split =
        rehearsal.interpret("RM 8 and RM 4.", TODAY, clarified.split());
    check(split.outcome() == ChatInterpreter.Outcome.RESOLVED_SPLIT, "offline split outcome");
    check(
        split.drafts()[0].amount().equals("8")
            && split.drafts()[0].category() == Category.FOOD
            && split.drafts()[1].amount().equals("4")
            && split.drafts()[1].category() == Category.TRANSPORT,
        "offline split keeps exact strings and category order");
    ChatInterpreter.ManualReviewException mismatch =
        rejects(
            ChatInterpreter.ManualReviewException.class,
            () -> rehearsal.interpret("RM 8 and RM 5.", TODAY, clarified.split()),
            "offline wrong split total");
    check(mismatch.getMessage().contains("RM 12.00"), "offline total mismatch asks correction");
  }

  public static void main(String[] args) throws Exception {
    singleDraftContract();
    splitConversation();
    responseValidation();
    endpointFailures();
    currencyAndOfflineRehearsal();
    System.out.println("Passed " + checks + " ChatInterpreter checks.");
  }
}
