package campus.ai;

import campus.model.Category;
import campus.model.Money;
import campus.service.MonthlyStatement;
import campus.service.SpendingSummary;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;

public final class StatementSummary {
  private static final Pattern TOKEN = Pattern.compile("\\{[A-Z_]+}");
  private static final Pattern NUMBER = Pattern.compile("\\p{N}");

  private StatementSummary() {}

  public static String generate(
      ChatInterpreter client, MonthlyStatement statement, SpendingSummary spending) {
    if (client.rehearsal() || !client.configured()) return spending.fallback(statement);
    return generate(client::completeStructured, statement, spending);
  }

  static String generate(
      ChatActions.Completion completion, MonthlyStatement statement, SpendingSummary spending) {
    String fallback = spending.fallback(statement);
    if (spending.receiptCount() == 0) return fallback;

    Map<String, String> figures = new LinkedHashMap<>();
    figures.put("{TOTAL}", Money.rm(statement.totalSen));
    figures.put("{RECEIPTS}", Integer.toString(spending.receiptCount()));
    figures.put("{COMPARABLE}", Integer.toString(spending.comparableCount()));
    figures.put("{FLAGS}", Integer.toString(spending.flags().size()));
    StringBuilder data = new StringBuilder();
    for (Category category : Category.values()) {
      var group = statement.group(category);
      if (group.count() == 0) continue;
      String token = "{" + category.name() + "_TOTAL}";
      figures.put(token, Money.rm(group.totalSen));
      data.append(category).append(" subtotal ").append(token).append('\n');
    }
    if (!spending.flags().isEmpty()) {
      var example = spending.flags().getFirst();
      figures.put("{FLAG_AMOUNT}", Money.rm(example.receipt().amountSen()));
      figures.put("{FLAG_MEDIAN}", example.medianRm());
      data.append("Example flagged category: ").append(example.receipt().category())
          .append(". Purchase {FLAG_AMOUNT}, prior category median {FLAG_MEDIAN}.\n");
    }
    figures.forEach((token, value) -> data.append(token).append(" = ").append(value).append('\n'));

    String rules = """
        Write a neutral final spending summary of at most three short sentences, in English.
        Return only a JSON object with a single string field named summary.
        Use {TOTAL} for recorded spending and {FLAGS} for the review count if it is positive.
        When an example is supplied, explain it using {FLAG_AMOUNT} and {FLAG_MEDIAN}.
        With zero comparable receipts, state that prior history was insufficient. With zero flags
        and some comparable receipts, state that none met the threshold.
        Use only supplied facts and copy the supplied placeholders verbatim for every figure.
        Do not output raw numbers, calculate new figures, infer causes, or judge the user.
        """;
    // Bound the full response wait, including a stalled body, without delaying the offline PDF.
    FutureTask<Json> request =
        new FutureTask<>(() -> completion.complete(rules, "", data.toString()));
    Thread.startVirtualThread(request);
    try {
      Json reply = request.get(12, TimeUnit.SECONDS);
      if (!reply.hasExactlyFields(new String[] {"summary"})) return fallback;
      String summary = reply.get("summary").string().strip();
      if (summary.length() > 420 || NUMBER.matcher(summary).find() || !summary.contains("{TOTAL}"))
        return fallback;
      if (!spending.flags().isEmpty() && (!summary.contains("{FLAGS}")
          || !summary.contains("{FLAG_AMOUNT}") || !summary.contains("{FLAG_MEDIAN}")))
        return fallback;
      var tokens = TOKEN.matcher(summary);
      while (tokens.find()) if (!figures.containsKey(tokens.group())) return fallback;
      for (var figure : figures.entrySet()) summary = summary.replace(figure.getKey(), figure.getValue());
      return summary.contains("{") || summary.contains("}") ? fallback : summary;
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      return fallback;
    } catch (ExecutionException | TimeoutException | IllegalArgumentException ex) {
      return fallback;
    } finally {
      request.cancel(true);
    }
  }
}
