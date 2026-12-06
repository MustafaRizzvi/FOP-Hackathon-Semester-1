package campus.service;

import campus.model.*;
import campus.model.MealItem.Catalogue;
import campus.model.MealItem.CatalogueItem;
import campus.model.MealItem.CatalogueOutlet;
import java.text.Normalizer;
import java.time.*;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;

public final class MealFinder {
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

  public record Pick(CatalogueItem item, CatalogueOutlet outlet, Taste taste) {}

  /** Taste matches are inferred from menu wording. The export supplies no verified dietary tags. */
  public static Pick[] recommend(Catalogue catalogue, Plan plan, Taste[] favourites, Long ceiling) {
    return recommend(catalogue, plan.categories, plan.tags, favourites, ceiling);
  }

  public static Pick[] recommendFor(AccountSession account, Catalogue catalogue,
      Taste[] favourites, Long ceiling) {
    var current = account.profile().preferences();
    return recommend(catalogue, current.categories(), current.tags(), favourites, ceiling);
  }

  private static Pick[] recommend(Catalogue catalogue, String categories, String tags,
      Taste[] favourites, Long ceiling) {
    if (!"ANY".equals(tags)) return new Pick[0];
    Pick[] found = new Pick[catalogue.itemCount()];
    int count = 0;
    for (int i = 0; i < catalogue.itemCount(); i++) {
      CatalogueItem item = catalogue.items()[i];
      if (!"Makanan".equalsIgnoreCase(item.type()) || item.priceSen() < 0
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
      if (!allowed || reason == null) continue;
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

  public enum Status {
    OPEN_AFFORDABLE,
    ABOVE_CAP,
    UNVERIFIED_HOURS_ONLY,
    PRICE_UNAVAILABLE,
    NO_MATCHES,
    NO_FREE_MEAL,
    NO_SLOT,
    OUTSIDE_LUNCH_DATE
  }

  public record MealDetails(
      String sourceLabel, String priceLabel, String hoursLabel,
      String categoryLabel, String dietaryTagsLabel) {}

  public record Result(
      LocalDateTime arrival,
      MealItem[] open,
      MealItem[] uncertain,
      MealItem[] unpriced,
      MealItem cheapestAbove,
      String explanation,
      long cap,
      Status status) {
    public long cheapestGapSen() {
      return cheapestAbove == null ? 0 : cheapestAbove.price() - cap;
    }

    /** Display details for a meal returned in a section or as the above-cap fallback. */
    public MealDetails details(MealItem meal) {
      String priceLabel = "Price unavailable";
      if (meal.hasKnownPrice()) {
        long difference = cap - meal.price();
        String comparison;
        if (difference == 0) comparison = "At cap";
        else if (difference > 0) comparison = Money.rm(difference) + " under cap";
        else comparison = Money.rm(-difference) + " above cap";
        priceLabel = Money.rm(meal.price()) + " of " + Money.rm(cap) + " · " + comparison;
      }
      String hoursLabel =
          meal.hasVerifiedHours()
              ? "Open at your " + arrival.toLocalTime() + " arrival · " + meal.intervalAt(arrival)
              : "Hours unverified";
      return new MealDetails(
          meal.sourceLabel(), priceLabel, hoursLabel, meal.categoryLabel(), meal.dietaryTagsLabel());
    }
  }

  private static boolean contains(String csv, String value) {
    if (csv == null) return false;
    for (String word : csv.split(",")) if (word.equals(value)) return true;
    return false;
  }

  private static boolean matches(String categories, String tags, MealItem meal) {
    if (!categories.equals("ANY") && !contains(categories, meal.category())) return false;
    if (!tags.equals("ANY"))
      for (String tag : tags.split(",")) if (!contains(meal.tags(), tag)) return false;
    return true;
  }

  private static final Comparator<MealItem> NAMES =
      Comparator.comparing(MealItem::outlet)
          .thenComparing(MealItem::name)
          .thenComparing(MealItem::id);
  private static final Comparator<MealItem> PRICES =
      Comparator.comparingLong(MealItem::price).thenComparing(NAMES);

  public static Result find(MonthData data, BudgetService.Budget budget, LocalTime departure) {
    return find(data, budget, departure, data.plan.categories, data.plan.tags);
  }

  public static Result find(MonthData data, BudgetService.Budget budget, LocalTime departure,
      String categories, String tags) {
    LocalDate date = budget.next();
    LocalDateTime arrival =
        date == null ? null : date.atTime(departure).plusMinutes(data.plan.minutes);
    int size = data.itemCount();
    MealItem[] open = new MealItem[size],
        uncertain = new MealItem[size],
        unpriced = new MealItem[size];
    int o = 0, u = 0, x = 0;
    MealItem above = null;
    boolean hasFunds = budget.balance() > 0;
    if (arrival != null && arrival.toLocalDate().equals(date)) {
      for (int i = 0; i < size; i++) {
        MealItem m = data.item(i);
        if (m.isAddOn() || m.outlet() == null || m.outlet().isBlank()
            || m.name() == null || m.name().isBlank() || !matches(categories, tags, m)) continue;
        boolean verified = m.hasVerifiedHours();
        if (verified && m.intervalAt(arrival).isEmpty()) continue;
        if (!m.hasKnownPrice()) {
          if (hasFunds) unpriced[x++] = m;
        } else if (m.price() <= budget.cap()) {
          if (verified) open[o++] = m;
          else uncertain[u++] = m;
        } else if (hasFunds && verified && (above == null || PRICES.compare(m, above) < 0)) {
          above = m;
        }
      }
    }
    Arrays.sort(open, 0, o, PRICES);
    Arrays.sort(uncertain, 0, u, PRICES);
    Arrays.sort(unpriced, 0, x, NAMES);
    Status status;
    if (date == null) status = Status.NO_SLOT;
    else if (!arrival.toLocalDate().equals(date)) status = Status.OUTSIDE_LUNCH_DATE;
    else if (o > 0) status = Status.OPEN_AFFORDABLE;
    else if (above != null) status = Status.ABOVE_CAP;
    else if (u > 0) status = Status.UNVERIFIED_HOURS_ONLY;
    else if (x > 0) status = Status.PRICE_UNAVAILABLE;
    else if (!hasFunds) status = Status.NO_FREE_MEAL;
    else status = Status.NO_MATCHES;

    String reason = switch (status) {
      case OPEN_AFFORDABLE -> "";
      case NO_SLOT -> "No lunches planned.";
      case OUTSIDE_LUNCH_DATE -> "Arrival falls outside the selected lunch date.";
      case ABOVE_CAP -> above.name() + " costs " + Money.rm(above.price()) + ", "
          + Money.rm(above.price() - budget.cap()) + " above your cap.";
      case UNVERIFIED_HOURS_ONLY -> "See Check hours before going for meals within your cap.";
      case PRICE_UNAVAILABLE -> "No open preference match has a known price. See Price unavailable.";
      case NO_MATCHES -> "No open preference match has a known price.";
      case NO_FREE_MEAL -> "No funds available. No matching free meal found.";
    };
    return new Result(
        arrival,
        Arrays.copyOf(open, o),
        Arrays.copyOf(uncertain, u),
        Arrays.copyOf(unpriced, x),
        status == Status.ABOVE_CAP ? above : null,
        reason,
        budget.cap(),
        status);
  }
}
