package campus;

import campus.ai.ChatInterpreter;
import campus.model.Plan;
import campus.service.AccountSession;
import campus.service.Accounts;
import campus.service.LedgerService;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Regression check for account ownership of an in-flight expense conversation. */
public final class AccountChatSessionChecks {
  private static final LocalDate TODAY = LocalDate.of(2026, 12, 5);
  private static int checks;

  private AccountChatSessionChecks() {}

  public static void main(String[] args) throws Exception {
    Path root = Files.createTempDirectory("campus-chat-session-");
    try {
      lateReplyIsDiscarded(root);
      System.out.println("Passed " + checks + " account chat session checks.");
    } finally {
      try (var paths = Files.walk(root)) {
        for (Path path : paths.sorted(Comparator.reverseOrder()).toArray(Path[]::new))
          Files.delete(path);
      }
    }
  }

  private static void lateReplyIsDiscarded(Path directory) throws Exception {
    CountDownLatch arrived = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    String[] receivedRequest = {""};
    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/chat", exchange -> {
      try {
        receivedRequest[0] = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        arrived.countDown();
        if (!release.await(8, TimeUnit.SECONDS)) return;
        byte[] response = ("{\"choices\":[{\"message\":{\"content\":"
            + "\"[{\\\"amount\\\":\\\"8\\\",\\\"date\\\":\\\"2026-12-05\\\","
            + "\\\"description\\\":\\\"Lunch\\\",\\\"category\\\":\\\"FOOD\\\","
            + "\\\"needsClarification\\\":false},{\\\"amount\\\":\\\"4\\\","
            + "\\\"date\\\":\\\"2026-12-05\\\",\\\"description\\\":\\\"Bus fare\\\","
            + "\\\"category\\\":\\\"TRANSPORT\\\",\\\"needsClarification\\\":false}]\"}}]}")
            .getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, response.length);
        exchange.getResponseBody().write(response);
      } catch (InterruptedException ex) {
        Thread.currentThread().interrupt();
      } catch (java.io.IOException ignored) {
      } finally {
        exchange.close();
      }
    });
    server.start();

    try (Accounts accounts = new Accounts(directory,
        Clock.fixed(TODAY.atStartOfDay(LedgerService.KL).toInstant(), LedgerService.KL));
        var executor = Executors.newVirtualThreadPerTaskExecutor()) {
      AccountSession first = accounts.register("student-a", "password-a".toCharArray());
      finishOnboarding(first, "Student A");
      ChatInterpreter rehearsal = new ChatInterpreter(null, null, null, true);
      AccountSession.ExpenseDraft pending =
          first.interpret(rehearsal, "Lunch and bus fare came to RM 12.", null);
      check(pending.reply().split() != null, "A's split clarification is stored in A's session");
      ChatInterpreter ai = new ChatInterpreter(
          "http://127.0.0.1:" + server.getAddress().getPort() + "/chat", "fixture", null, false);
      var late = executor.submit(() -> first.interpret(ai, "RM 8 and RM 4.", pending));
      check(arrived.await(3, TimeUnit.SECONDS), "A's AI request reached the local fixture");
      check(receivedRequest[0].contains("Lunch and bus fare came to RM 12."),
          "The pending clarification history belongs to A's delayed request");

      accounts.logout();
      try {
        pending.reply();
        throw new AssertionError("A split clarification must be invalidated on logout.");
      } catch (IllegalStateException expected) {
        check(true, "A's pending split cannot be read after logout");
      }
      AccountSession second = accounts.register("student-b", "password-b".toCharArray());
      finishOnboarding(second, "Student B");
      release.countDown();

      try {
        late.get(8, TimeUnit.SECONDS);
        throw new AssertionError("A's late reply must not become a draft.");
      } catch (java.util.concurrent.ExecutionException ex) {
        check(ex.getCause() instanceof campus.model.ValidationException,
            "A's late response is rejected after logout and B signs in");
      }
      check(second.ledger().data().revisionCount() == 0,
          "A's in-flight response cannot be confirmed into B's ledger");
      check(accounts.current() == second, "B remains the active account");
    } finally {
      release.countDown();
      server.stop(0);
    }
  }

  private static void finishOnboarding(AccountSession session, String name) throws Exception {
    session.saveName(name);
    session.saveAge(20);
    session.saveAllowance(40_000);
    session.saveCommitments(20_000);
    session.saveTravel(Plan.Mode.BUS, 2_000, 30);
    session.savePreferences(new AccountSession.Preferences("ANY", "VEGETARIAN"));
    session.saveDates(TODAY);
    session.confirmFirstPlan(false);
  }

  private static void check(boolean condition, String label) {
    if (!condition) throw new AssertionError(label);
    checks++;
  }
}
