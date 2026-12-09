package campus.service;

import campus.model.*;
import campus.model.MealItem.Catalogue;
import campus.model.MealItem.CatalogueItem;
import campus.model.MealItem.CatalogueOutlet;
import java.io.IOException;
import java.text.Normalizer;
import java.time.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class MealFinder {
  public static Catalogue loadOndewei() throws IOException {
    try (var outlets = MealFinder.class.getResourceAsStream("/ondewei/outlets.csv");
         var menu = MealFinder.class.getResourceAsStream("/ondewei/menu.csv")) {
      if (outlets == null || menu == null) throw new IOException("Ondewei menu resources are missing.");
      return MealItem.readCatalogue(outlets, menu);
    }
  }

  public record CatalogueFilter(
      String query, String outletId, String location, String type, String category, Long maxPriceSen) {}

  public record CatalogueGroup(CatalogueOutlet outlet, CatalogueItem[] items, int itemCount) {}

  public record CatalogueResult(CatalogueGroup[] groups, int groupCount, int itemCount) {}

  public enum Taste {
    RICE("Rice", "rice|nasi|biryani|briyani"),
    NOODLES("Noodles & pasta", "noodles?|mee|mi|bihun|kueyteow|kuey teow|maggi|pasta|spaghetti|ramen"),
    WRAP("Wraps", "wraps?|shawarma|kebab|burrito"),
    FRUIT("Fruit", "fruits?|buah"),
    BURGER("Burgers", "burgers?"),
    ROTI("Roti & flatbreads", "roti|naan|chapati|murtabak"),
    PIZZA("Pizza", "pizza"),
    SOUP("Soups", "soups?|sup|tomyam|tom yam");

    private final String label;
    private final java.util.regex.Pattern words;
    Taste(String label, String words) {
      this.label = label;
      this.words = java.util.regex.Pattern.compile("\\b(?:" + words + ")\\b");
    }
    public String toString() { return label; }
    boolean matches(String text) { return words.matcher(text).find(); }
  }

  public static Set<String> previouslyBought(Catalogue catalogue, List<MonthData> history) {
    var purchased = new HashSet<String>();
    var descriptions = new HashMap<String, Set<String>>();
    for (int i = 0; i < catalogue.outletCount(); i++) {
      CatalogueOutlet outlet = catalogue.outlets()[i];
      for (int j = 0; j < catalogue.itemCount(); j++) {
        CatalogueItem item = catalogue.items()[j];
        if (!item.outletId().equals(outlet.id())) continue;
        descriptions.computeIfAbsent(normalize(item.name()), key -> new HashSet<>()).add(item.id());
        String receipt = item.name() + " (" + outlet.name() + ")";
        descriptions.computeIfAbsent(normalize(receipt), key -> new HashSet<>()).add(item.id());
      }
    }
    for (MonthData month : history) {
      for (int i = 0; i < month.revisionCount(); i++) {
        Expense expense = month.row(i);
        if (expense.category != Category.FOOD || month.latest(expense.id) != expense) continue;
        List<String> items = month.orderItems(expense.id);
        if (!items.isEmpty()) purchased.addAll(items);
        else {
          Set<String> matches = descriptions.get(normalize(expense.description));
          if (matches != null && matches.size() == 1) purchased.addAll(matches);
        }
      }
    }
    var availableIds = new HashSet<String>();
    for (int i = 0; i < catalogue.itemCount(); i++) availableIds.add(catalogue.items()[i].id());
    purchased.retainAll(availableIds);
    return purchased;
  }

  public record Pick(CatalogueItem item, CatalogueOutlet outlet, Taste taste) {}

  /** Taste matches are inferred from menu wording. The export supplies no verified dietary tags. */
  public static Pick[] recommend(Catalogue catalogue, Plan plan, Taste[] favourites, Long ceiling) {
    return recommend(catalogue, plan, favourites, ceiling, null);
  }

  public static Pick[] recommend(Catalogue catalogue, Plan plan, Taste[] favourites, Long ceiling,
      Set<String> purchases) {
    return recommend(catalogue, plan.categories, plan.tags, favourites, ceiling, purchases);
  }

  private static Pick[] recommend(Catalogue catalogue, String categories, String tags,
      Taste[] favourites, Long ceiling, Set<String> purchases) {
    if (!"ANY".equals(tags) && purchases == null) return new Pick[0];
    Pick[] found = new Pick[catalogue.itemCount()];
    int count = 0;
    for (int i = 0; i < catalogue.itemCount(); i++) {
      CatalogueItem item = catalogue.items()[i];
      if ((purchases == null ? !"Makanan".equalsIgnoreCase(item.type()) : !purchases.contains(item.id()))
          || item.priceSen() < 0
          || (ceiling != null && item.priceSen() > ceiling)) continue;
      String wording = normalize(item.name() + " " + item.category());
      Taste reason = null;
      boolean allowed = "ANY".equals(categories);
      for (Taste taste : Taste.values()) {
        if (!taste.matches(wording)) continue;
        if (contains(categories, taste.name())) allowed = true;
        boolean favourite = favourites.length == 0
            && ("ANY".equals(categories) || contains(categories, taste.name()));
        for (Taste selected : favourites) if (selected == taste) favourite = true;
        if (reason == null && favourite) reason = taste;
      }
      if (!allowed && (purchases == null || favourites.length > 0)) continue;
      if (favourites.length > 0 && reason == null) continue;
      for (int j = 0; j < catalogue.outletCount(); j++) {
        CatalogueOutlet outlet = catalogue.outlets()[j];
        if (outlet.id().equals(item.outletId())) {
          found[count++] = new Pick(item, outlet, reason);
          break;
        }
      }
    }
    Arrays.sort(found, 0, count, Comparator.comparingLong((Pick p) -> p.item().priceSen())
        .thenComparing(p -> p.outlet().name()).thenComparing(p -> p.item().name())
        .thenComparing(p -> p.item().id()));
    return Arrays.copyOf(found, count);
  }

  public record ChatDish(CatalogueItem item, CatalogueOutlet outlet) {}

  public static List<String> chatLocations(Catalogue catalogue, String area) {
    String query = normalize(area).replaceAll("[^a-z0-9]+", " ").strip();
    if (query.isEmpty()) return List.of();
    var found = new LinkedHashSet<String>();
    String campus = query.replace(" ", "");
    boolean college = campus.matches("kk[0-9]+");
    for (int i = 0; i < catalogue.outletCount(); i++) {
      String location = catalogue.outlets()[i].location();
      String normalized = normalize(location).replaceAll("[^a-z0-9]+", " ").strip();
      if (normalized.equals(query)) return List.of(location);
      if ((" " + normalized + " ").contains(" " + query + " ")
          || (college && normalized.replaceFirst("^kk +", "kk").startsWith(campus + " ")))
        found.add(location);
    }
    return List.copyOf(found);
  }

  public static List<ChatDish> chatDishes(
      Catalogue catalogue, String keyword, List<String> locations, Long ceiling, Plan plan,
      Taste taste, String type, boolean matchItemName) {
    String categories = plan == null || matchItemName ? "ANY" : plan.categories;
    String tags = plan == null ? "ANY" : plan.tags;
    if (!"ANY".equals(tags)) return List.of();
    var eligible = new HashSet<CatalogueItem>();
    boolean filterTaste = taste != null || (!"Minuman".equals(type) && !"ANY".equals(categories));
    if (filterTaste) {
      Taste[] favourites = taste == null ? new Taste[0] : new Taste[] {taste};
      for (Pick pick : recommend(catalogue, categories, tags, favourites, ceiling, null))
        eligible.add(pick.item());
    }
    String[] nameWords = matchItemName ? normalize(keyword).strip().split("\\s+") : new String[0];
    List<ChatDish> dishes = new ArrayList<>();
    for (String location : locations.isEmpty() ? List.of("") : locations) {
      var browsed = browse(catalogue, new CatalogueFilter(keyword, null, location, type, null, ceiling));
      for (int i = 0; i < browsed.groupCount(); i++) {
        var group = browsed.groups()[i];
        for (int j = 0; j < group.itemCount(); j++) {
          var item = group.items()[j];
          if (item.priceSen() >= 0 && (!filterTaste || eligible.contains(item))
              && includesWords(normalize(item.name()), nameWords))
            dishes.add(new ChatDish(item, group.outlet()));
        }
      }
    }
    dishes.sort(Comparator.comparingLong((ChatDish dish) -> dish.item().priceSen())
        .thenComparing(dish -> dish.outlet().name()).thenComparing(dish -> dish.item().name())
        .thenComparing(dish -> dish.item().id()));
    return dishes;
  }

  public record MealLine(CatalogueItem item, int quantity) {
    public long subtotalSen() {
      return Math.multiplyExact(item.priceSen(), quantity);
    }
  }

  /** A draft restaurant meal. It does not create an expense. */
  public static final class MealPlan {
    public static final int MAX_QUANTITY = 99;
    private MealLine[] lines = new MealLine[4];
    private int count;
    private long totalSen;

    public int count() { return count; }
    public long totalSen() { return totalSen; }
    public MealLine line(int index) {
      if (index < 0 || index >= count) throw new IndexOutOfBoundsException(index);
      return lines[index];
    }

    public void add(CatalogueItem item, int quantity) throws ValidationException {
      checkQuantity(quantity);
      if (item.priceSen() < 0) {
        throw new ValidationException("Meal plan", "This item has no listed price.");
      }
      if (count > 0 && !lines[0].item().outletId().equals(item.outletId())) {
        throw new ValidationException("Meal plan", "Remove the current items before switching outlets.");
      }
      for (int i = 0; i < count; i++) {
        if (lines[i].item().id().equals(item.id())) {
          setQuantity(i, lines[i].quantity() + quantity);
          return;
        }
      }
      MealLine added = new MealLine(item, quantity);
      long updatedTotal = updatedTotal(added, 0);
      if (count == lines.length) lines = Arrays.copyOf(lines, count * 2);
      lines[count++] = added;
      totalSen = updatedTotal;
    }

    public void setQuantity(int index, int quantity) throws ValidationException {
      checkQuantity(quantity);
      MealLine previous = line(index);
      MealLine updated = new MealLine(previous.item(), quantity);
      long updatedTotal = updatedTotal(updated, previous.subtotalSen());
      lines[index] = updated;
      totalSen = updatedTotal;
    }

    public void remove(int index) {
      totalSen -= line(index).subtotalSen();
      System.arraycopy(lines, index + 1, lines, index, count - index - 1);
      lines[--count] = null;
    }

    private long updatedTotal(MealLine line, long replacedSen) throws ValidationException {
      try {
        return Math.addExact(totalSen - replacedSen, line.subtotalSen());
      } catch (ArithmeticException e) {
        throw new ValidationException("Meal plan", "The estimated total is too large.");
      }
    }

    private static void checkQuantity(int quantity) throws ValidationException {
      if (quantity < 1 || quantity > MAX_QUANTITY) {
        throw new ValidationException("Quantity", "Choose 1 to " + MAX_QUANTITY + " per item.");
      }
    }
  }

  /** Full catalogue browsing is independent of the next lunch slot and saved plan filters. */
  public static CatalogueResult browse(Catalogue catalogue, CatalogueFilter filter) {
    String search = normalize(filter.query()).strip();
    String[] words = search.isEmpty() ? new String[0] : search.split("\\s+");
    CatalogueGroup[] groups = new CatalogueGroup[catalogue.outletCount()];
    int groupCount = 0;
    int itemCount = 0;
    for (int i = 0; i < catalogue.outletCount(); i++) {
      CatalogueOutlet outlet = catalogue.outlets()[i];
      if (!selected(filter.outletId(), outlet.id())
          || !selected(filter.location(), outlet.location())) continue;
      String outletText = normalize(outlet.name()) + " " + normalize(outlet.location());
      CatalogueItem[] matches = new CatalogueItem[8];
      int count = 0;
      for (int j = 0; j < catalogue.itemCount(); j++) {
        CatalogueItem item = catalogue.items()[j];
        if (!item.outletId().equals(outlet.id())) continue;
        if (!selected(filter.type(), item.type()) || !selected(filter.category(), item.category())) {
          continue;
        }
        if (filter.maxPriceSen() != null
            && (item.priceSen() < 0 || item.priceSen() > filter.maxPriceSen())) continue;
        if (words.length > 0 && !includesWords(
            outletText + " " + normalize(item.name()) + " " + normalize(item.category()), words)) {
          continue;
        }
        if (count == matches.length) matches = Arrays.copyOf(matches, count * 2);
        matches[count++] = item;
      }
      if (count == 0) continue;
      groups[groupCount++] = new CatalogueGroup(outlet, matches, count);
      itemCount += count;
    }
    return new CatalogueResult(groups, groupCount, itemCount);
  }

  private static boolean includesWords(String value, String[] words) {
    for (String word : words) if (!value.contains(word)) return false;
    return true;
  }

  private static boolean selected(String selection, String value) {
    return !specified(selection) || selection.equals(value);
  }

  private static boolean specified(String selection) {
    return selection != null && !selection.isBlank();
  }

  private static String normalize(String text) {
    if (text == null) return "";
    return Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
        .replaceAll("\\p{M}+", "");
  }

  public record Result(
      LocalDateTime arrival,
      MealItem[] open,
      MealItem[] uncertain,
      MealItem[] unpriced,
      MealItem cheapestAbove,
      String explanation) {}

  private static boolean contains(String csv, String value) {
    for (String word : csv.split(",")) if (word.equals(value)) return true;
    return false;
  }

  private static boolean matches(Plan p, MealItem meal) {
    if (!p.categories.equals("ANY") && !contains(p.categories, meal.category())) return false;
    if (!p.tags.equals("ANY"))
      for (String tag : p.tags.split(",")) if (!contains(meal.tags(), tag)) return false;
    return true;
  }

  private static final Comparator<MealItem> NAMES =
      Comparator.comparing(MealItem::outlet)
          .thenComparing(MealItem::name)
          .thenComparing(MealItem::id);
  private static final Comparator<MealItem> PRICES =
      Comparator.comparingLong(MealItem::price).thenComparing(NAMES);

  public static Result find(MonthData data, BudgetService.Budget budget, LocalTime departure) {
    LocalDate date = budget.next();
    LocalDateTime arrival =
        date == null ? null : date.atTime(departure).plusMinutes(data.plan.minutes);
    return findAt(data, budget, arrival);
  }

  public static Result findAtLunchTime(MonthData data, BudgetService.Budget budget, LocalTime lunchTime) {
    LocalDate next = budget.next();
    return findAt(data, budget, next == null ? null : next.atTime(lunchTime));
  }

  private static Result findAt(MonthData data, BudgetService.Budget budget, LocalDateTime arrival) {
    LocalDate date = budget.next();
    int size = data.itemCount();
    MealItem[] open = new MealItem[size],
        uncertain = new MealItem[size],
        unpriced = new MealItem[size];
    int o = 0, u = 0, x = 0;
    MealItem above = null;
    if (arrival != null && arrival.toLocalDate().equals(date)) {
      for (int i = 0; i < size; i++) {
        MealItem m = data.item(i);
        if (m.outlet().isBlank() || m.name().isBlank() || !matches(data.plan, m)) continue;
        if (m.verified() && m.intervalAt(arrival).isEmpty()) continue;
        if (m.price() < 0) {
          if (budget.balance() > 0) unpriced[x++] = m;
        } else if (m.price() <= budget.cap()) {
          if (m.verified()) open[o++] = m;
          else uncertain[u++] = m;
        } else if (m.verified() && (above == null || PRICES.compare(m, above) < 0)) above = m;
      }
    }
    Arrays.sort(open, 0, o, PRICES);
    Arrays.sort(uncertain, 0, u, PRICES);
    Arrays.sort(unpriced, 0, x, NAMES);
    String reason = "";
    if (date == null) reason = "No lunches planned.";
    else if (!arrival.toLocalDate().equals(date))
      reason = "Arrival falls outside the selected lunch date.";
    else if (o == 0) {
      if (above != null)
        reason =
            above.name()
                + " costs "
                + Money.rm(above.price())
                + ", "
                + Money.rm(above.price() - budget.cap())
                + " above your cap.";
      else if (u > 0) reason = "See Check hours before going for meals within your cap.";
      else reason = "No open preference match has a known price.";
    }
    return new Result(
        arrival,
        Arrays.copyOf(open, o),
        Arrays.copyOf(uncertain, u),
        Arrays.copyOf(unpriced, x),
        above,
        reason);
  }
}
