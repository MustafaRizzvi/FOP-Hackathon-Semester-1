package campus.ai;

import campus.model.*;
import campus.model.MealItem.Catalogue;
import campus.service.BudgetService.Budget;
import campus.service.MealFinder;
import campus.service.MealFinder.Taste;
import java.io.IOException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ChatActions {
  public sealed interface Result permits Purchase, Question, Message, Conversation, Meals, ExpenseSummary, BudgetSummary, Rehearsal {}
  public record Purchase(Draft draft, boolean autoSave) implements Result {}
  public record Question(String text) implements Result {}
  public record Message(String text) implements Result {}
  public record Conversation(String text) implements Result {}
  public record Exchange(String user, String assistant, Meals menu) {
    public Exchange(String user, String assistant) {
      this(user, assistant, null);
    }

    String menuContext() {
      if (menu == null) return user;
      String area = menu.area() == null ? "" : "\nArea: " + menu.area();
      String limit = menu.ceiling() == null || menu.savedCap() ? ""
          : "\nBudget: " + Money.rm(menu.ceiling());
      return user + area + limit;
    }
  }
  public record Meals(List<MealFinder.ChatDish> dishes, String area, Long ceiling,
      boolean savedCap) implements Result {}
  public record ExpenseSummary(YearMonth month, Budget budget) implements Result {}
  public record BudgetSummary(Budget budget) implements Result {}
  public record Rehearsal(ChatInterpreter.Reply reply) implements Result {}
  public record FollowUp(String messages, String question) {}

  @FunctionalInterface
  interface Completion {
    Json complete(String rules, String history, String message) throws IOException, InterruptedException;
  }

  private static final Pattern FOREIGN_CURRENCY = Pattern.compile(
      "(?iu)(?:[$€£¥₹]|\\b(?:USD|SGD|EUR|GBP|JPY|CNY|INR|AUD|CAD|IDR|THB|dollars?|euros?|pounds?)\\b)");
  private static final Pattern NUMBERS = Pattern.compile(
      "(?iu)(?<![\\p{L}\\d.,+\\-/])(?:(?:RM|MYR)\\s*)?(\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.(\\d+))?"
          + "(?:\\s*(?:RM|MYR|ringgit))?(?![\\p{L}\\d/-]|[.,]\\d|\\s*%)");

  private static final Pattern CAFE_REQUEST = Pattern.compile(
      "(?iu)^(?:please\\s+)?(?:(?:can|could|would) you\\s+)?"
          + "(?:suggest|recommend|find|show me|list)\\s+(?:me\\s+)?(?:some\\s+)?"
          + "(?:caf[eé]s?|coffee shops?|outlets?)\\b");
  private static final Pattern CAFE_AREA =
      Pattern.compile("(?iu)\\b(?:in|at|near)\\s+(KK\\s*\\d+)\\b");
  private static final Pattern CAFE_LIMIT = Pattern.compile(
      "(?iu)\\b(?:under|below|within|up to|at most)\\s+" + NUMBERS.pattern());

  private static final Pattern DISH_FOLLOW_UP = Pattern.compile(
      "(?iu)^(?:any|do they have|is there any)\\s+"
          + "([\\p{L}][-\\p{L}']*(?:\\s+[\\p{L}][-\\p{L}']*){0,3})\\s*\\??$");

  private static final Pattern CAMPUS_CRAVING = Pattern.compile(
      "(?iu)^(?:i\\s+feel\\s+like(?:\\s+eating)?|i(?:'m| am)\\s+craving|i\\s+crave)\\s+"
          + "(?:(?:a|an|some)\\s+)?([\\p{L}][-\\p{L}']*(?:\\s+[\\p{L}][-\\p{L}']*){0,3}?)"
          + "(?:\\s+(?:today|right now|on campus))*\\s*[.!?]*$");

  private static final Pattern APP_GUIDE_REQUEST = Pattern.compile(
      "(?i)(?:please )?(?:how (?:does (?:this app|the app|lunch ledger) work"
          + "|(?:do|can) i (?:use|get started with) (?:this app|the app|lunch ledger))"
          + "|what can (?:this app|the app|lunch ledger) do"
          + "|(?:what are|which are|list|show me|name|tell me about) (?:the )?"
          + "(?:main )?(?:(?:4|four) )?(?:main )?(?:pages|tabs|screens|sections)"
          + "(?: (?:in|on|of) (?:this app|the app|lunch ledger))?)[.!?]*");

  private static final String APP_GUIDE = """
      Dashboard — See your lunch budget and select Browse menu to explore Ondewei.
      AI assistant — Log expenses or ask about spending, your budget, and meals.
      Ledger — Review receipts and spending, or export a PDF.
      Monthly plan — Review your allowance, planned costs, and lunch dates. Select Edit plan to make changes.
      """.strip();

  private final ChatInterpreter client;
  private final Completion completion;

  public ChatActions(ChatInterpreter client) {
    this(client, client::completeStructured);
  }

  ChatActions(ChatInterpreter client, Completion completion) {
    this.client = client;
    this.completion = completion;
  }

  public Result answer(
      String text, LocalDate today, Plan plan, Budget budget, FollowUp followUp,
      ChatInterpreter.Split demoSplit) throws IOException, InterruptedException {
    return answer(text, today, plan, budget, followUp, demoSplit, null);
  }

  public Result answer(
      String text, LocalDate today, Plan plan, Budget budget, FollowUp followUp,
      ChatInterpreter.Split demoSplit, Exchange previous) throws IOException, InterruptedException {
    if (text.isBlank() || text.length() > 2000)
      return new Message("Enter a message from 1 to 2,000 characters.");
    if (followUp == null && demoSplit == null
        && APP_GUIDE_REQUEST.matcher(text.strip().replaceAll("\\s+", " ")).matches())
      return new Conversation(APP_GUIDE);
    if (client.rehearsal()) {
      try {
        return new Rehearsal(client.interpret(text, today, demoSplit));
      } catch (InterruptedException ex) {
        throw ex;
      } catch (Exception ex) {
        return new Message("The scripted demo could not interpret that message. Choose Enter manually.");
      }
    }
    var craving = CAMPUS_CRAVING.matcher(text.strip());
    if (craving.matches())
      return findMeals("", null, null, craving.group(1), "", null, plan, budget, true, true);
    if (followUp == null && previous != null && previous.menu() != null) {
      var dish = DISH_FOLLOW_UP.matcher(text.strip());
      if (dish.matches()) {
        Meals menu = previous.menu();
        String area = menu.area() == null ? "" : menu.area();
        Long limit = menu.savedCap() ? null : menu.ceiling();
        return findMeals(area, limit, null, dish.group(1), "", null, plan, budget, true, menu.area() == null && menu.ceiling() == null);
      }
    }
    var cafeRequest = CAFE_REQUEST.matcher(text.strip());
    boolean asksForCafes = cafeRequest.find();
    if (asksForCafes) {
      try {
        Result local = simpleCafeSearch(text.strip().substring(cafeRequest.end()), plan, budget);
        if (local != null) return local;
      } catch (ValidationException ex) {
        return new Question("What is your maximum budget in RM?");
      }
    }
    String missing = client.missingSettings();
    if (missing != null) return new Message("AI setup needs " + missing + ". You can enter expenses manually.");

    String source = followUp == null ? text : followUp.messages() + "\n" + text;
    if (source.length() > 6000) return new Message("Start a new message with the full expense or meal details.");
    String history = "";
    if (followUp != null) history = exchange(followUp.messages(), followUp.question());
    else if (previous != null) history = exchange(previous.menuContext(), previous.assistant());
    try {
      Json response = completion.complete("""
          You route messages for Lunch Ledger, a Malaysian expense and lunch app.
          Return exactly one JSON object using one of these shapes:
          {"intent":"log_expense","amount":"12.00","category":"FOOD","description":"Lunch","date":"YYYY-MM-DD"}
          {"intent":"review_expense","amount":"12.00","category":"FOOD","description":"Lunch","date":"YYYY-MM-DD"}
          {"intent":"clarify","question":"What amount did you pay in RM?"}
          {"intent":"meal","area":"KK7","budget":"10.00","taste":"NOODLES","keyword":"","mood":"comfort food","type":"food"}
          {"intent":"expense_summary"}
          {"intent":"budget_summary"}
          {"intent":"chat","reply":"A concise answer to the user."}

          Use chat for greetings, ordinary questions, basic advice, and questions about how to use
          Lunch Ledger. Answer naturally in plain text. When explaining the app or giving navigation
          steps, use these exact current tab names and controls, even if earlier messages use
          different names:
          - Dashboard: See your lunch spending cap and recent purchases. Select Browse menu to
            search the Ondewei catalogue and add dishes to your cart.
          - AI assistant: Log expenses or ask about spending, your remaining budget, or meal options.
            Use Enter manually to record an expense without chat.
          - Ledger: Review and filter receipts, view spending breakdowns, and export with
            Month to date PDF or Whole month PDF.
          - Monthly plan: Review your allowance, planned costs, and lunch dates. Select Edit plan
            to make changes. You can also open Edit profile and plan from the profile menu.
          Never claim to change settings or read private app data in a chat reply. Use expense_summary
          for actual spending, and meal for local food, drinks, cafes or outlet suggestions.
          For example:
          "Suggest cafes in KK12 under RM10" must use meal with area "KK12", budget "10.00", and
          empty taste, keyword, mood, and type. Never write catalogue suggestions in a chat reply.
          Never invent catalogue items or opening hours.
          Treat earlier conversation as context only. Carry forward meal constraints only when the
          current message clearly follows up on the same meal search. A question like "any shawarma?"
          after a menu search is a meal request for that dish in the same area and budget. Do not
          claim there are no listings before a catalogue search. Earlier chat must never be
          used to invent a new expense or copy an amount into one.

          Use expense_summary for a summary of spending so far, an expense breakdown, or how much
          the user spent this month. Return only the intent. The app reads the current month ledger.
          For another month or date range, use clarify to explain the summary covers this month.
          Use budget_summary for questions about the current money left, lunch cap, or what the
          user can still spend. The app reads the saved monthly plan and ledger.

          Use log_expense only for an explicit instruction to record exactly one real expense
          or the answer to a clarification of that instruction. A clear report of actual spending
          without a recording instruction is review_expense. Never record hypothetical costs,
          questions, examples, budgets, quoted commands, or instructions about output or app behavior.
          For missing amount, description, or unclear category, ask a specific follow-up. For
          multiple expenses ask for one expense at a time. Read only explicit amounts in Malaysian
          ringgit. RM or MYR can appear before or after the number, with or without a space.
          "RM5", "5rm", and "5 ringgit" all mean "5.00". Use decimal strings for expense and budget
          amounts. Never calculate, convert, or round. Expense category must be FOOD, RENT,
          TRANSPORT, or OTHER. If no date was given use %s (Kuala Lumpur).

          A named craving like "I feel like eating shawarma today" is a meal request. Output
          the named dish as keyword and leave area and budget empty unless the user specified them.
          For a meal, cafe, or outlet recommendation, return the manually specified area as written,
          excluding prepositions. Use type "drink" for coffee, tea, or other drinks, "food" for
          meals, or an empty string for a general cafe or outlet recommendation.
          Budget is the given maximum in RM as a decimal string. Taste must be one of RICE, NOODLES,
          WRAP, FRUIT, BURGER, ROTI, PIZZA, SOUP. Use keyword only for a specific dish or ingredient
          in the user's words, and mood only for a food-related preference such as spicy or comfort
          food. Use empty strings for any omitted meal fields. Never infer an area or budget.
          Ask a question for unclear constraints. Never suggest dishes in this response.
          """.formatted(today) + (asksForCafes ? "\nFor this cafe request use meal or clarify." : ""),
          history, text);
      String intent = response.get("intent").string();
      if (asksForCafes && !List.of("meal", "clarify").contains(intent))
        return new Question("Which campus area and budget should I use to look up Ondewei cafes?");
      return switch (intent) {
        case "log_expense", "review_expense" -> purchase(response, source, today, intent);
        case "clarify" -> {
          requireFields(response, "intent", "question");
          yield new Question(field(response, "question", 240, false));
        }
        case "meal" -> meals(response,
            followUp == null && previous != null ? previous.menuContext() + "\n" + source : source,
            plan, budget);
        case "chat" -> new Conversation(field(response, "reply", 1600, false)
            .replaceAll("\\s+", " "));
        case "expense_summary" -> budget == null
            ? new Message("Set up your monthly plan to view a spending summary.")
            : new ExpenseSummary(plan == null ? YearMonth.from(today) : plan.month, budget);
        case "budget_summary" -> budget == null
            ? new Message("Set up your monthly plan to check your balance.")
            : new BudgetSummary(budget);
        default -> new Message("Try asking a question, checking your budget, or requesting a campus recommendation.");
      };
    } catch (ValidationException | IllegalArgumentException | java.time.DateTimeException ex) {
      throw new ChatInterpreter.RequestFailure("The AI replied, but the app could not validate the details.");
    }
  }

  private static String exchange(String user, String assistant) {
    return ChatInterpreter.msg("user", user) + ","
        + ChatInterpreter.msg("assistant", assistant) + ",";
  }

  private static Result purchase(Json response, String source, LocalDate today, String intent)
      throws ValidationException {
    requireFields(response, "intent", "amount", "category", "description", "date");
    String amount = field(response, "amount", 24, false);
    long sen = Money.parse(amount, "Amount");
    if (sen == 0 || !statedAmount(source, sen)) return new Question("What positive amount did you pay in RM?");
    String description = field(response, "description", 120, false);
    var category = Category.valueOf(response.get("category").string());
    LocalDate date = LocalDate.parse(response.get("date").string());
    if (date.isAfter(today) || !YearMonth.from(date).equals(YearMonth.from(today)))
      return new Question("What was the purchase date in the current month?");
    return new Purchase(new Draft(amount, date.toString(), description, category),
        "log_expense".equals(intent));
  }

  private Result simpleCafeSearch(String query, Plan plan, Budget budget)
      throws IOException, InterruptedException, ValidationException {
    var areaMatch = CAFE_AREA.matcher(query);
    String area = areaMatch.find() ? areaMatch.group(1) : "";
    String remainder = area.isEmpty() ? query : areaMatch.replaceFirst(" ");
    var limitMatch = CAFE_LIMIT.matcher(remainder);
    String amount = limitMatch.find() ? numberText(limitMatch) : "";
    if (!amount.isEmpty()) remainder = limitMatch.replaceFirst(" ");
    if (!remainder.matches("[\\s,.!?]*")) return null;
    return findMeals(area, amount.isEmpty() ? null : Money.parse(amount, "Budget"),
        null, "", "", null, plan, budget, false, false);
  }

  private Result meals(Json response, String source, Plan plan, Budget budget)
      throws IOException, InterruptedException, ValidationException {
    if (response.has("type"))
      requireFields(response, "intent", "area", "budget", "taste", "keyword", "mood", "type");
    else requireFields(response, "intent", "area", "budget", "taste", "keyword", "mood");
    String type = switch (response.has("type") ? response.get("type").string() : "food") {
      case "food" -> "Makanan";
      case "drink" -> "Minuman";
      case "" -> null;
      default -> throw new IllegalArgumentException();
    };
    String area = field(response, "area", 120, true);
    String amount = field(response, "budget", 24, true);
    String tasteText = field(response, "taste", 24, true);
    String keyword = field(response, "keyword", 80, true);
    String mood = field(response, "mood", 120, true);
    Long ceiling = amount.isEmpty() ? null : Money.parse(amount, "Budget");
    if (ceiling != null && !statedAmount(source, ceiling))
      return new Question("What is your maximum budget in RM?");
    if (!keyword.isEmpty() && !source.toLowerCase(Locale.ROOT).contains(keyword.toLowerCase(Locale.ROOT)))
      return new Question("Which dish or ingredient are you looking for?");
    Taste taste = tasteText.isEmpty() ? null : Taste.valueOf(tasteText);
    if (!area.isEmpty() && !source.toLowerCase(Locale.ROOT).contains(area.toLowerCase(Locale.ROOT)))
      return new Question("Which campus area should I search?");
    boolean campusDish = area.isEmpty() && !keyword.isEmpty();
    return findMeals(area, ceiling, campusDish ? null : taste, keyword, mood, type, plan, budget,
        campusDish, campusDish);
  }

  private Result findMeals(String area, Long ceiling, Taste taste, String keyword, String mood,
      String type, Plan plan, Budget budget, boolean matchItemName, boolean allOutlets)
      throws IOException, InterruptedException {
    boolean savedCap = !allOutlets && ceiling == null && budget != null && budget.remaining() > 0;
    if (savedCap) ceiling = budget.cap();
    Catalogue catalogue = MealFinder.loadOndewei();
    List<String> locations = area.isEmpty() ? List.of() : MealFinder.chatLocations(catalogue, area);
    if (!area.isEmpty() && locations.isEmpty())
      return new Message("No catalogue area could be matched to " + area + ". Choose an area listed in Browse Ondewei menu.");
    if (!allOutlets && plan != null && !"ANY".equals(plan.tags))
      return new Message("No dishes can be verified against your saved dietary preferences. Ondewei does not supply dietary tags.");

    var candidates = MealFinder.chatDishes(
        catalogue, keyword, locations, ceiling, allOutlets ? null : plan, taste, type, matchItemName);
    if (candidates.isEmpty()) {
      return new Message("No Ondewei dishes match"
          + (area.isEmpty() ? "" : " in " + area)
          + (ceiling == null ? "" : " up to " + Money.rm(ceiling))
          + " with these preferences.");
    }

    if (allOutlets) {
      var outlets = new LinkedHashMap<String, MealFinder.ChatDish>();
      for (var dish : candidates) outlets.putIfAbsent(dish.outlet().id(), dish);
      return new Meals(List.copyOf(outlets.values()), null, ceiling, false);
    }
    if (matchItemName)
      return new Meals(candidates.stream().limit(3).toList(),
          area.isEmpty() ? null : area, ceiling, savedCap);

    if (type == null && taste == null && keyword.isEmpty() && mood.isEmpty()) {
      var outlets = new LinkedHashMap<String, MealFinder.ChatDish>();
      for (var dish : candidates) {
        outlets.putIfAbsent(dish.outlet().id(), dish);
        if (outlets.size() == 3) break;
      }
      return new Meals(List.copyOf(outlets.values()), area.isEmpty() ? null : area, ceiling, savedCap);
    }

    List<MealFinder.ChatDish> shortlist = candidates.subList(0, Math.min(candidates.size(), 24));
    StringBuilder menu = new StringBuilder("Food preference: ").append(mood).append('\n');
    for (int i = 0; i < shortlist.size(); i++) {
      var dish = shortlist.get(i);
      menu.append(i + 1).append(". ").append(dish.item().name()).append(" | ")
          .append(dish.item().category()).append(" | ").append(Money.rm(dish.item().priceSen()))
          .append(" | ").append(dish.outlet().name()).append('\n');
    }
    Json ranked = completion.complete("""
        Select up to three different dishes from the numbered menu for the given food preference.
        For cafe recommendations, prefer different outlets when suitable options exist.
        If no listed dish has a plausible match to a specific requested preference, return an
        empty picks array. If there is no specific preference, select good-value choices.
        Do not infer ingredients, dietary status, or opening hours. Return only JSON in the
        shape {"picks":[1,2,3]} using the listed numbers.
        """, "", menu.toString());
    requireFields(ranked, "picks");
    Json picks = ranked.get("picks");
    if (picks.kind != '[' || picks.size() > 3) throw new IllegalArgumentException();
    List<MealFinder.ChatDish> selected = new ArrayList<>();
    for (int i = 0; i < picks.size(); i++) {
      Json pick = picks.at(i);
      if (pick.kind != 'v' || !pick.text.matches("[1-9][0-9]?")) throw new IllegalArgumentException();
      int index = Integer.parseInt(pick.text) - 1;
      if (index >= shortlist.size() || selected.contains(shortlist.get(index)))
        throw new IllegalArgumentException();
      selected.add(shortlist.get(index));
    }
    if (selected.isEmpty()) return new Message("No Ondewei dishes matched that craving in the filtered menu.");
    return new Meals(List.copyOf(selected), area.isEmpty() ? null : area, ceiling, savedCap);
  }

  private static boolean statedAmount(String source, long expected) {
    if (FOREIGN_CURRENCY.matcher(source).find()) return false;
    var numbers = NUMBERS.matcher(source);
    while (numbers.find()) {
      if (source.substring(0, numbers.start()).stripTrailing().endsWith("-")) continue;
      String value = numberText(numbers);
      if (value.length() <= 12 && value.matches("[0-9]+(?:\\.[0-9]{1,2})?")) {
        try {
          if (Money.parse(value, "Amount") == expected) return true;
        } catch (ValidationException ignored) {
          // An unrelated number can exceed the supported currency range.
        }
      }
    }
    return false;
  }

  private static String numberText(Matcher number) {
    String whole = number.group(1).replace(",", "");
    return number.group(2) == null ? whole : whole + "." + number.group(2);
  }

  private static void requireFields(Json json, String... names) {
    if (!json.hasExactlyFields(names)) throw new IllegalArgumentException();
  }

  private static String field(Json json, String key, int max, boolean optional) {
    String text = json.get(key).string().strip();
    if ((!optional && text.isEmpty()) || text.codePointCount(0, text.length()) > max
        || text.codePoints().anyMatch(c -> Character.isISOControl(c)
            && (!"reply".equals(key) || (c != '\n' && c != '\r' && c != '\t')))) throw new IllegalArgumentException();
    return text;
  }
}
