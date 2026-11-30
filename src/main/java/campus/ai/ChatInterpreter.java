package campus.ai;

import campus.model.*;
import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.Locale;
import java.util.regex.*;

/** The interpreter can produce drafts or ask a question. Only LedgerService can confirm them. */
public final class ChatInterpreter {
  public record Split(
      String original, String question, long total, Category first, Category second) {}

  public record Reply(Draft[] drafts, Split split) {}

  private final String endpoint, model, key;
  private final boolean rehearsal;
  private HttpClient client;

  public ChatInterpreter(String endpoint, String model, String key, boolean rehearsal) {
    this.endpoint = endpoint;
    this.model = model;
    this.key = key;
    this.rehearsal = rehearsal;
  }

  public String mode() {
    if (rehearsal) return "Scripted demo";
    return configured() ? "AI expense drafts" : "Manual entry · AI unconfigured";
  }

  public boolean configured() {
    return endpoint != null && !endpoint.isBlank() && model != null && !model.isBlank();
  }

  public Reply interpret(String message, LocalDate today, Split pending) throws Exception {
    if (message.isBlank() || message.length() > 2000)
      throw new IOException("Use 1 to 2,000 characters.");
    if (Pattern.compile(
            "(?i)([$€£¥₹]|\\b(USD|SGD|EUR|GBP|JPY|CNY|INR|AUD|CAD|IDR|THB|dollars?|euros?|pounds?)\\b)")
        .matcher(message)
        .find())
      throw new IOException(
          "Only RM purchases are supported. Enter the correct RM amount manually.");
    if (rehearsal) return demo(message, today, pending);
    if (!configured())
      throw new IOException(
          "AI is not configured. Enter the receipt manually, or configure the endpoint in the setup"
              + " guide.");
    String rules =
        "Extract Malaysian ringgit expense drafts. Today in Kuala Lumpur is "
            + today
            + ". Categories: FOOD, RENT, TRANSPORT, OTHER. Only JSON. Single purchase: exactly"
            + " {\"amount\":\"8.50\",\"date\":\"YYYY-MM-DD\",\"description\":\"brief purchase"
            + " description\",\"category\":\"FOOD\",\"needsClarification\":false}. Use today for an"
            + " omitted date. Never guess amounts or categories. If two categories share one"
            + " explicit total, return exactly"
            + " {\"needsClarification\":true,\"total\":\"12.00\",\"categories\":[\"FOOD\",\"TRANSPORT\"],\"question\":\"How"
            + " much was lunch and how much was the bus fare?\"}. For an answered split, return an"
            + " array of exactly two complete drafts in the same category order. For unsupported"
            + " currency, ambiguous or missing information return {\"error\":\"Manual review"
            + " required\"}. No additional fields.";
    String history =
        pending == null
            ? ""
            : msg("user", pending.original()) + "," + msg("assistant", pending.question()) + ",";
    String body =
        "{\"model\":"
            + Json.quote(model)
            + ",\"messages\":["
            + msg("system", rules)
            + ","
            + history
            + msg("user", message)
            + "]}";
    HttpRequest.Builder request =
        HttpRequest.newBuilder(URI.create(endpoint))
            .timeout(Duration.ofSeconds(60))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body));
    if (key != null && !key.isBlank()) request.header("Authorization", "Bearer " + key);
    if (client == null)
      client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    HttpResponse<InputStream> res =
        client.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
    try (InputStream in = res.body()) {
      if (res.statusCode() / 100 != 2)
        throw new IOException("AI endpoint returned HTTP " + res.statusCode() + ".");
      byte[] bytes = in.readNBytes(131073);
      if (bytes.length > 131072) throw new IOException("AI response was too large.");
      Json outer = Json.read(new String(bytes, StandardCharsets.UTF_8));
      Json result = Json.read(outer.get("choices").at(0).get("message").get("content").string());
      if (pending != null) {
        if (result.kind != '[' || result.size() != 2)
          throw new IOException("Two separate drafts are required.");
        return checkedSplit(
            pending, readDraft(result.at(0), today), readDraft(result.at(1), today));
      }
      if (result.kind != '{')
        throw new IOException("A single draft or a split question is required.");
      Json clarify = result.get("needsClarification");
      if (clarify.kind == 'v' && "true".equals(clarify.text)) {
        Json cats = result.get("categories");
        if (result.size() != 4 || cats.kind != '[' || cats.size() != 2)
          throw new IOException("Incomplete split.");
        long total = Money.parse(result.get("total").string(), "Amount");
        String q = result.get("question").string();
        Category a = Category.valueOf(cats.at(0).string()),
            b = Category.valueOf(cats.at(1).string());
        if (total <= 0 || a == b || q.isBlank() || q.length() > 240)
          throw new IOException("Invalid split question.");
        return new Reply(new Draft[0], new Split(message, q, total, a, b));
      }
      return new Reply(new Draft[] {readDraft(result, today)}, null);
    }
  }

  private static String msg(String role, String content) {
    return "{\"role\":" + Json.quote(role) + ",\"content\":" + Json.quote(content) + "}";
  }

  private static Draft readDraft(Json j, LocalDate today) throws Exception {
    if (j.kind != '{'
        || j.size() != 5
        || j.get("needsClarification").kind != 'v'
        || !"false".equals(j.get("needsClarification").text))
      throw new IOException("Invalid draft fields.");
    String a = j.get("amount").string(),
        date = j.get("date").string(),
        desc = j.get("description").string().strip();
    if (date.isBlank()) date = today.toString();
    LocalDate d = LocalDate.parse(date);
    if (d.isAfter(today)
        || !YearMonth.from(d).equals(YearMonth.from(today))
        || Money.parse(a, "Amount") <= 0
        || desc.isBlank()
        || desc.codePointCount(0, desc.length()) > 120)
      throw new IOException("Invalid draft values.");
    return new Draft(a, date, desc, Category.valueOf(j.get("category").string()));
  }

  private static Reply checkedSplit(Split s, Draft a, Draft b) throws Exception {
    long first = Money.parse(a.amount(), "Amount"), second = Money.parse(b.amount(), "Amount");
    if (first <= 0
        || second <= 0
        || a.category() != s.first()
        || b.category() != s.second()
        || first + second != s.total())
      throw new IOException(
          "The two amounts must add up to "
              + Money.rm(s.total())
              + " in the agreed category order.");
    return new Reply(new Draft[] {a, b}, null);
  }

  private static Reply demo(String message, LocalDate day, Split s) throws Exception {
    String m = message.strip().toLowerCase(Locale.ROOT).replaceAll("[.]$", "");
    String date = day.toString();
    if (s != null) {
      Matcher parts =
          Pattern.compile(
                  "(?:rm\\s*)?(\\d+(?:\\.\\d{1,2})?)\\s*(?:and|,)\\s*(?:rm\\s*)?(\\d+(?:\\.\\d{1,2})?)")
              .matcher(m);
      if (!parts.matches()) throw new IOException("Enter each amount, for example RM 8 and RM 4.");
      return checkedSplit(
          s,
          new Draft(parts.group(1), date, "Lunch", s.first()),
          new Draft(parts.group(2), date, "Bus fare", s.second()));
    }
    if (m.equals("lunch and bus fare came to rm 12"))
      return new Reply(
          new Draft[0],
          new Split(
              message,
              "How much was lunch and how much was the bus fare?",
              1200,
              Category.FOOD,
              Category.TRANSPORT));
    Draft d =
        switch (m) {
          case "i spent rm 8.50 on lunch at the canteen" ->
              new Draft("8.50", date, "Lunch at the canteen", Category.FOOD);
          case "i paid rm 300 for rent" -> new Draft("300.00", date, "Monthly rent", Category.RENT);
          case "i paid rm 28 for a bus pass" ->
              new Draft("28.00", date, "Monthly bus pass", Category.TRANSPORT);
          default ->
              throw new IOException(
                  "This message is outside the scripted demo. Enter its details manually.");
        };
    return new Reply(new Draft[] {d}, null);
  }
}
