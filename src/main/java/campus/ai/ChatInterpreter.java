package campus.ai;

import campus.model.Category;
import campus.model.Money;
import campus.model.ValidationException;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Interprets chat as editable drafts; only LedgerService can confirm them. */
public final class ChatInterpreter {
  public enum Outcome {
    SINGLE_DRAFT,
    CLARIFICATION,
    RESOLVED_SPLIT,
    MANUAL_REVIEW_REQUIRED
  }

  public interface ManualReviewFailure {
    Outcome outcome();

    String originalMessage();

    String earlierMessage();
  }

  public record Split(
      String original, String question, long total, Category first, Category second) {}

  /** Keeps the existing accessors while making each successful result explicit. */
  public record Reply(Draft[] drafts, Split split) {
    public Outcome outcome() {
      if (split != null) return Outcome.CLARIFICATION;
      if (drafts != null && drafts.length == 1) return Outcome.SINGLE_DRAFT;
      if (drafts != null && drafts.length == 2) return Outcome.RESOLVED_SPLIT;
      throw new IllegalStateException("A reply must contain a draft or a clarification.");
    }
  }

  /** A recoverable interpretation or endpoint error that the UI can route to manual review. */
  public static final class ManualReviewException extends IOException
      implements ManualReviewFailure {
    private final String originalMessage;
    private final String earlierMessage;

    private ManualReviewException(String detail, String originalMessage, String earlierMessage) {
      super(failureText(detail, originalMessage, earlierMessage));
      this.originalMessage = originalMessage == null ? "" : originalMessage;
      this.earlierMessage = earlierMessage == null ? "" : earlierMessage;
    }

    @Override
    public Outcome outcome() {
      return Outcome.MANUAL_REVIEW_REQUIRED;
    }

    @Override
    public String originalMessage() {
      return originalMessage;
    }

    @Override
    public String earlierMessage() {
      return earlierMessage;
    }
  }

  /** Preserves the old IllegalArgumentException contract for a non-string amount field. */
  public static final class ManualReviewArgumentException extends IllegalArgumentException
      implements ManualReviewFailure {
    private final String originalMessage;
    private final String earlierMessage;

    private ManualReviewArgumentException(
        String detail, String originalMessage, String earlierMessage) {
      super(failureText(detail, originalMessage, earlierMessage));
      this.originalMessage = originalMessage == null ? "" : originalMessage;
      this.earlierMessage = earlierMessage == null ? "" : earlierMessage;
    }

    @Override
    public Outcome outcome() {
      return Outcome.MANUAL_REVIEW_REQUIRED;
    }

    @Override
    public String originalMessage() {
      return originalMessage;
    }

    @Override
    public String earlierMessage() {
      return earlierMessage;
    }
  }

  private static final int MAX_MESSAGE = 2000;
  private static final int MAX_RESPONSE = 131072;
  private static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(60);
  private static final String PERMITTED_CATEGORIES = permittedCategories();
  private static final Pattern AMOUNT =
      Pattern.compile("[0-9]{1,20}(\\.[0-9]{1,2})?");
  private static final Pattern FOREIGN_CURRENCY =
      Pattern.compile(
          "(?iu)(?:[$€£¥₹₩₽₺₫฿₱₴₪]|\\b(?:USD|SGD|EUR|GBP|JPY|CNY|INR|AUD|CAD|IDR|THB|PHP|KRW|VND|RUB|HKD|NZD|CHF|AED|SAR|TWD|BND|MYR|RP|dollars?|euros?|pounds?|yen|yuan|rupees?|rupiah|baht|pesos?)\\b)");

  private final String endpoint;
  private final String model;
  private final String key;
  private final boolean rehearsal;
  private final Duration requestTimeout;
  private HttpClient client;

  public ChatInterpreter(String endpoint, String model, String key, boolean rehearsal) {
    this(endpoint, model, key, rehearsal, DEFAULT_TIMEOUT);
  }

  /** Package-private timeout injection keeps the HTTP timeout check fast and deterministic. */
  ChatInterpreter(
      String endpoint, String model, String key, boolean rehearsal, Duration requestTimeout) {
    if (requestTimeout == null || requestTimeout.isZero() || requestTimeout.isNegative())
      throw new IllegalArgumentException("The AI request timeout must be positive.");
    this.endpoint = endpoint;
    this.model = model;
    this.key = key;
    this.rehearsal = rehearsal;
    this.requestTimeout = requestTimeout;
  }

  public String mode() {
    if (rehearsal) return "Offline scripted rehearsal";
    return configured() ? "AI expense drafts" : "Manual entry · AI unconfigured";
  }

  public boolean configured() {
    return endpoint != null && !endpoint.isBlank() && model != null && !model.isBlank();
  }

  public Reply interpret(String message, LocalDate today, Split pending) throws Exception {
    String userText = message == null ? "" : message.strip();
    if (userText.isEmpty() || userText.length() > MAX_MESSAGE)
      throw reviewFailure(
          "Enter an expense message from 1 to 2,000 characters.", userText, pending);

    if (FOREIGN_CURRENCY.matcher(userText).find())
      throw reviewFailure(
          "Only amounts stated explicitly in RM are supported. Enter the correct RM amount manually.",
          userText,
          pending);

    if (rehearsal) {
      try {
        return demo(userText, today, pending);
      } catch (ManualReviewException | ManualReviewArgumentException ex) {
        throw ex;
      } catch (Exception ex) {
        throw reviewFailure(usefulDetail(ex, "The scripted rehearsal could not read this message."),
            userText, pending);
      }
    }

    if (!configured())
      throw reviewFailure(
          "AI is not configured. Set LUNCH_AI_URL and LUNCH_AI_MODEL; set LUNCH_AI_KEY when the"
              + " endpoint requires a bearer token. Enter or correct the receipt manually.",
          userText,
          pending);

    try {
      return request(userText, today, pending);
    } catch (ManualReviewException | ManualReviewArgumentException ex) {
      throw ex;
    } catch (HttpTimeoutException ex) {
      throw reviewFailure(
          "The AI request timed out. Retry the message or enter the receipt manually.",
          userText,
          pending);
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      throw ex;
    } catch (IOException ex) {
      throw reviewFailure(
          "The AI request could not be completed (" + ex.getClass().getSimpleName()
              + "). Check the endpoint and connection, then retry or enter the receipt manually.",
          userText,
          pending);
    } catch (IllegalArgumentException ex) {
      throw reviewFailure(
          "The configured endpoint or AI response is invalid. Check the endpoint and review the"
              + " expense manually.",
          userText,
          pending);
    } catch (Exception ex) {
      throw reviewFailure(
          usefulDetail(ex, "The AI response could not be used. Review the expense manually."),
          userText,
          pending);
    }
  }

  private Reply request(String message, LocalDate today, Split pending) throws Exception {
    String rules =
        "Extract editable Malaysian ringgit expense drafts. Today in Kuala Lumpur is "
            + today
            + ". Permitted categories are "
            + PERMITTED_CATEGORIES
            + ". Return one JSON value"
            + " only. Use the exact agreed fields and no extras. A single draft has exactly"
            + " {\"amount\":\"8.50\",\"date\":\"YYYY-MM-DD\",\"description\":\"brief purchase"
            + " description\",\"category\":\"FOOD\",\"needsClarification\":false}. Amount must"
            + " be a decimal string with no RM prefix; preserve its decimal digits exactly and"
            + " never round. Use today's date when the message omits a date. Never guess a missing"
            + " or ambiguous amount, date, description, category or currency. For missing or"
            + " ambiguous information, return exactly {\"error\":\"brief reason\"}. If one explicit"
            + " total covers two categories, ask a clarification with exactly"
            + " {\"needsClarification\":true,\"total\":\"12.00\",\"categories\":[\"FOOD\","
            + "\"TRANSPORT\"],\"question\":\"How much was lunch and how much was the bus fare?\"}."
            + " Keep categories in the order mentioned by the user. For a follow-up answer, return"
            + " an array of exactly two complete draft objects in that agreed category order. Do"
            + " not create IDs, assign slots, confirm purchases or write files.";

    String history =
        pending == null
            ? ""
            : msg("user", pending.original())
                + ","
                + msg(
                    "assistant",
                    pending.question()
                        + " Total RM "
                        + Money.digits(pending.total())
                        + ". Agreed category order: "
                        + pending.first()
                        + ", "
                        + pending.second()
                        + ".")
                + ",";
    String body =
        "{\"model\":"
            + Json.quote(model)
            + ",\"messages\":["
            + msg("system", rules)
            + ","
            + history
            + msg("user", message)
            + "]}";

    HttpRequest.Builder request;
    try {
      request =
          HttpRequest.newBuilder(URI.create(endpoint))
              .timeout(requestTimeout)
              .header("Content-Type", "application/json")
              .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
    } catch (IllegalArgumentException ex) {
      throw reviewFailure(
          "LUNCH_AI_URL is not a valid HTTP endpoint. Check the URL and enter the receipt manually.",
          message,
          pending);
    }
    if (key != null && !key.isBlank()) request.header("Authorization", "Bearer " + key);
    if (client == null)
      client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();

    HttpResponse<InputStream> response =
        client.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
    try (InputStream in = response.body()) {
      if (response.statusCode() / 100 != 2)
        throw reviewFailure(
            "The AI endpoint returned HTTP "
                + response.statusCode()
                + ". Retry the message or enter the receipt manually.",
            message,
            pending);

      byte[] bytes = in.readNBytes(MAX_RESPONSE + 1);
      if (bytes.length > MAX_RESPONSE)
        throw reviewFailure(
            "The AI endpoint response was too large to review safely.", message, pending);
      String envelopeText = new String(bytes, StandardCharsets.UTF_8);
      Json envelope;
      try {
        envelope = Json.read(envelopeText);
      } catch (IllegalArgumentException ex) {
        throw reviewFailure(
            "The AI service returned malformed JSON. Review the expense manually.",
            message,
            pending);
      }

      String content;
      try {
        Json choices = envelope.get("choices");
        if (choices.kind != '[' || choices.size() < 1)
          throw new IllegalArgumentException("No choice.");
        content = choices.at(0).get("message").get("content").string();
      } catch (IllegalArgumentException ex) {
        throw reviewFailure(
            "The AI service response is missing its agreed choices/message/content fields.",
            message,
            pending);
      }

      Json result;
      try {
        result = Json.read(content);
      } catch (IllegalArgumentException ex) {
        throw reviewFailure(
            "The AI response content is malformed JSON. Review the expense manually.",
            message,
            pending);
      }
      return decode(result, today, pending, message);
    }
  }

  private static Reply decode(Json result, LocalDate today, Split pending, String source)
      throws Exception {
    if (result.kind == '{' && result.has("error")) {
      if (!result.hasExactlyFields(new String[] {"error"}))
        throw reviewFailure(
            "The AI manual-review response contains unexpected fields.", source, pending);
      Json error = result.get("error");
      if (error.kind != '"')
        throw reviewFailure("The AI manual-review reason is invalid.", source, pending);
      String detail = safeModelText(error.string());
      if (detail.isBlank())
        throw reviewFailure(
            "The AI could not resolve the expense details. Review them manually.", source, pending);
      throw reviewFailure("The AI requests manual review: " + detail, source, pending);
    }

    if (pending != null) {
      if (result.kind != '[' || result.size() != 2)
        throw reviewFailure(
            "The answer must resolve into exactly two separate expense drafts.", source, pending);
      Draft first = readDraft(result.at(0), today, source, pending);
      Draft second = readDraft(result.at(1), today, source, pending);
      return checkedSplit(pending, first, second, source);
    }

    if (result.kind != '{')
      throw reviewFailure(
          "The AI response must be one draft or a clarification request.", source, null);
    if (!result.has("needsClarification"))
      throw reviewFailure(
          "The AI response is missing its clarification status. Review the expense manually.",
          source,
          null);

    Json clarification = result.get("needsClarification");
    if (clarification.kind != 'v')
      throw reviewFailure("The AI clarification status is invalid.", source, null);
    if ("true".equals(clarification.text)) return readSplitQuestion(result, source);
    if (!"false".equals(clarification.text))
      throw reviewFailure("The AI clarification status is invalid.", source, null);

    return new Reply(new Draft[] {readDraft(result, today, source, null)}, null);
  }

  private static Reply readSplitQuestion(Json result, String source) throws Exception {
    String[] fields = {"needsClarification", "total", "categories", "question"};
    if (!result.hasExactlyFields(fields))
      throw reviewFailure(
          "The split clarification is incomplete or contains unexpected fields.", source, null);

    long total = parseAmount(result.get("total"), "Split total", source, null);
    Json categories = result.get("categories");
    if (categories.kind != '[' || categories.size() != 2)
      throw reviewFailure(
          "A split must name exactly two categories in the order mentioned.", source, null);
    Category first = readCategory(categories.at(0), source, null);
    Category second = readCategory(categories.at(1), source, null);
    String question = readText(result.get("question"), "clarification question", source, null).strip();
    if (total <= 0 || first == second || question.isBlank() || question.length() > 240)
      throw reviewFailure(
          "The split clarification must have a positive total, two different categories and a"
              + " useful question.",
          source,
          null);
    return new Reply(
        new Draft[0],
        new Split(
            source,
            question,
            total,
            first,
            second));
  }

  private static Draft readDraft(Json json, LocalDate today, String source, Split pending)
      throws Exception {
    String[] fields = {"amount", "date", "description", "category", "needsClarification"};
    if (json.kind != '{' || !json.hasExactlyFields(fields))
      throw reviewFailure(
          json.kind == '{'
              ? "The AI draft is missing required fields or contains unexpected fields."
              : "The AI response did not contain a draft object.",
          source,
          pending);
    Json clarification = json.get("needsClarification");
    if (clarification.kind != 'v' || !"false".equals(clarification.text))
      throw reviewFailure(
          "A draft must explicitly say needsClarification is false.", source, pending);

    Json amountJson = json.get("amount");
    if (amountJson.kind != '"')
      throw reviewArgumentFailure(
          "The AI amount was not an exact decimal string. Review and enter the amount manually.",
          source,
          pending);
    String amount = amountJson.string();
    long sen = parseAmount(amountJson, "Amount", source, pending);
    if (sen <= 0)
      throw reviewFailure("The draft amount must be positive.", source, pending);

    Json dateJson = json.get("date");
    String date = readText(dateJson, "date", source, pending).strip();
    if (date.isBlank()) date = today.toString();
    LocalDate expenseDate;
    try {
      expenseDate = LocalDate.parse(date);
    } catch (RuntimeException ex) {
      throw reviewFailure("The draft date is not a valid ISO date.", source, pending);
    }
    if (expenseDate.isAfter(today) || expenseDate.getYear() != today.getYear()
        || expenseDate.getMonthValue() != today.getMonthValue())
      throw reviewFailure(
          "The draft date must be in the current Kuala Lumpur month and no later than today.",
          source,
          pending);

    String description = readText(json.get("description"), "description", source, pending).strip();
    if (description.isBlank()
        || description.codePointCount(0, description.length()) > 120)
      throw reviewFailure(
          "The draft needs a description from 1 to 120 characters.", source, pending);
    Category category = readCategory(json.get("category"), source, pending);
    return new Draft(amount, expenseDate.toString(), description, category);
  }

  private static long parseAmount(Json value, String field, String source, Split pending)
      throws Exception {
    if (value.kind != '"')
      throw reviewFailure(field + " must be an exact decimal string.", source, pending);
    String text = value.string();
    if (!AMOUNT.matcher(text).matches())
      throw reviewFailure(
          field + " must have at most two decimal places and no currency prefix.", source, pending);
    try {
      return Money.parse(text, field);
    } catch (ValidationException ex) {
      throw reviewFailure(ex.getMessage(), source, pending);
    }
  }

  private static String readText(Json value, String field, String source, Split pending)
      throws Exception {
    if (value.kind != '"')
      throw reviewFailure("The AI response is missing a usable " + field + ".", source, pending);
    return value.string();
  }

  private static Category readCategory(Json value, String source, Split pending) throws Exception {
    String category = readText(value, "category", source, pending).strip();
    try {
      return Category.valueOf(category.toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      throw reviewFailure(
          "The AI category must be one of " + PERMITTED_CATEGORIES + ".", source, pending);
    }
  }

  private static String permittedCategories() {
    Category[] categories = Category.values();
    StringBuilder names = new StringBuilder();
    for (int i = 0; i < categories.length; i++) {
      if (i > 0) names.append(", ");
      names.append(categories[i].name());
    }
    return names.toString();
  }

  private static Reply checkedSplit(
      Split split, Draft firstDraft, Draft secondDraft, String source) throws Exception {
    long first = Money.parse(firstDraft.amount(), "First amount");
    long second = Money.parse(secondDraft.amount(), "Second amount");
    if (first <= 0
        || second <= 0
        || firstDraft.category() != split.first()
        || secondDraft.category() != split.second()
        || first + second != split.total())
      throw reviewFailure(
          "The two amounts must be positive and add up to "
              + Money.rm(split.total())
              + " in the agreed category order. Correct the split before confirmation.",
          source,
          split);
    return new Reply(new Draft[] {firstDraft, secondDraft}, null);
  }

  private static String msg(String role, String content) {
    return "{\"role\":" + Json.quote(role) + ",\"content\":" + Json.quote(content) + "}";
  }

  private static Reply demo(String message, LocalDate day, Split split) throws Exception {
    String lower = message.strip().toLowerCase(Locale.ROOT).replaceAll("[.]$", "");
    String date = day.toString();
    if (split != null) {
      Matcher parts =
          Pattern.compile(
                  "(?:rm\\s*)?(\\d+(?:\\.\\d{1,2})?)\\s*(?:and|,)\\s*(?:rm\\s*)?(\\d+(?:\\.\\d{1,2})?)")
              .matcher(lower);
      if (!parts.matches())
        throw reviewFailure(
            "Enter each amount, for example RM 8 and RM 4.", message, split);
      return checkedSplit(
          split,
          new Draft(parts.group(1), date, "Lunch", split.first()),
          new Draft(parts.group(2), date, "Bus fare", split.second()),
          message);
    }
    if (lower.equals("lunch and bus fare came to rm 12"))
      return new Reply(
          new Draft[0],
          new Split(
              message,
              "How much was lunch and how much was the bus fare?",
              1200,
              Category.FOOD,
              Category.TRANSPORT));

    Draft draft =
        switch (lower) {
          case "i spent rm 8.50 on lunch at the canteen" ->
              new Draft("8.50", date, "Lunch at the canteen", Category.FOOD);
          case "i paid rm 300 for rent" ->
              new Draft("300.00", date, "Monthly rent", Category.RENT);
          case "i paid rm 28 for a bus pass" ->
              new Draft("28.00", date, "Monthly bus pass", Category.TRANSPORT);
          default ->
              throw reviewFailure(
                  "This message is outside the offline scripted rehearsal. Enter its details manually.",
                  message,
                  null);
        };
    return new Reply(new Draft[] {draft}, null);
  }

  private static ManualReviewException reviewFailure(
      String detail, String source, Split pending) {
    return new ManualReviewException(
        detail, source, pending == null ? null : pending.original());
  }

  private static ManualReviewArgumentException reviewArgumentFailure(
      String detail, String source, Split pending) {
    return new ManualReviewArgumentException(
        detail, source, pending == null ? null : pending.original());
  }

  private static String failureText(String detail, String source, String earlier) {
    StringBuilder text = new StringBuilder(detail);
    text.append("\nEnter or correct the receipt manually before confirmation.");
    if (earlier != null && !earlier.isBlank())
      text.append("\nOriginal expense: “").append(displayContext(earlier)).append("”");
    if (source != null && !source.isBlank())
      text.append("\nMessage to recover: “").append(displayContext(source)).append("”");
    return text.toString();
  }

  private static String displayContext(String value) {
    StringBuilder clean = new StringBuilder(value.length());
    for (int i = 0; i < value.length(); i++) {
      char c = value.charAt(i);
      clean.append(Character.isISOControl(c) ? ' ' : c);
    }
    return clean.toString();
  }

  private static String safeModelText(String value) {
    String text = displayContext(value).strip();
    if (text.length() > 240) return text.substring(0, 240);
    return text;
  }

  private static String usefulDetail(Exception error, String fallback) {
    String detail = error.getMessage();
    return detail == null || detail.isBlank() ? fallback : detail;
  }
}
