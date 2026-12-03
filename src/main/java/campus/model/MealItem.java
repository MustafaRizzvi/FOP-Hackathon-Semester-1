package campus.model;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.Arrays;

public record MealItem(
    String id,
    String outlet,
    String name,
    String category,
    String tags,
    long price,
    boolean verified,
    String hours,
    String source) {
  public static final String ADD_ON_CATEGORY = "ADD_ON";

  public record CatalogueOutlet(
      String id, String name, String location, String weeklyHours, String sourceUrl) {}

  public record CatalogueItem(
      String id, String outletId, String name, String type, String category, long priceSen) {
    public String priceLabel() {
      return priceSen < 0 ? "Price unavailable" : Money.rm(priceSen);
    }
  }

  public record Catalogue(
      CatalogueOutlet[] outlets, int outletCount, CatalogueItem[] items, int itemCount) {}

  /** Reads the supplied Ondewei export. The caller owns the two streams. */
  public static Catalogue readCatalogue(InputStream outlets, InputStream items) throws IOException {
    CatalogueOutlet[] outletRows = new CatalogueOutlet[16];
    CatalogueItem[] itemRows = new CatalogueItem[64];
    int outletCount = 0;
    int itemCount = 0;
    BufferedReader outletReader = new BufferedReader(new InputStreamReader(outlets, StandardCharsets.UTF_8));
    BufferedReader itemReader = new BufferedReader(new InputStreamReader(items, StandardCharsets.UTF_8));
    checkHeader(outletReader, "id_kedai,nama_kedai,lokasi,", "outlet");
    checkHeader(itemReader, "id_item,id_kedai,nama_kedai,", "menu");
    String line;
    while ((line = outletReader.readLine()) != null) {
      if (line.isBlank()) continue;
      String[] fields = csvRow(line, 12);
      requireField(fields[0], "outlet ID");
      requireField(fields[1], "outlet name");
      if (outletCount == outletRows.length) outletRows = Arrays.copyOf(outletRows, outletCount * 2);
      outletRows[outletCount++] =
          new CatalogueOutlet(fields[0], fields[1], fields[2], fields[7], fields[10]);
    }
    while ((line = itemReader.readLine()) != null) {
      if (line.isBlank()) continue;
      String[] fields = csvRow(line, 14);
      requireField(fields[0], "item ID");
      requireField(fields[4], "item name");
      boolean knownOutlet = false;
      for (int i = 0; i < outletCount; i++) {
        if (outletRows[i].id().equals(fields[1])) {
          knownOutlet = true;
          break;
        }
      }
      if (!knownOutlet) throw new IOException("Unknown outlet for " + fields[0]);
      long price = -1;
      if (!fields[9].isBlank()) {
        try {
          price = Long.parseLong(fields[9]);
          if (price < 0) throw new NumberFormatException();
        } catch (NumberFormatException e) {
          throw new IOException("Invalid price for " + fields[0], e);
        }
      }
      if (itemCount == itemRows.length) itemRows = Arrays.copyOf(itemRows, itemCount * 2);
      itemRows[itemCount++] =
          new CatalogueItem(fields[0], fields[1], fields[4], fields[5], fields[7], price);
    }
    return new Catalogue(outletRows, outletCount, itemRows, itemCount);
  }

  private static void requireField(String value, String field) throws IOException {
    if (value.isBlank()) throw new IOException("Missing catalogue " + field);
  }

  private static void checkHeader(BufferedReader reader, String prefix, String label)
      throws IOException {
    String header = reader.readLine();
    if (header == null || !header.replaceFirst("^\uFEFF", "").startsWith(prefix)) {
      throw new IOException("Unexpected catalogue " + label + " CSV header");
    }
  }

  private static String[] csvRow(String line, int width) throws IOException {
    String[] fields = new String[width];
    int count = 0;
    StringBuilder field = new StringBuilder();
    boolean quoted = false;
    for (int i = 0; i < line.length(); i++) {
      char c = line.charAt(i);
      if (c == '"') {
        if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') {
          field.append('"');
          i++;
        } else {
          quoted = !quoted;
        }
      } else if (c == ',' && !quoted) {
        if (count >= width) throw new IOException("Extra catalogue columns");
        fields[count++] = field.toString();
        field.setLength(0);
      } else {
        field.append(c);
      }
    }
    if (quoted || count != width - 1) throw new IOException("Invalid catalogue CSV row");
    fields[count] = field.toString();
    return fields;
  }

  public boolean isAddOn() {
    return ADD_ON_CATEGORY.equals(category);
  }

  public boolean hasKnownPrice() {
    return price >= 0;
  }

  public String sourceLabel() {
    if ("DEMO".equals(source)) return "Demo menu";
    return missing(source) ? "Source unknown" : source;
  }

  public String categoryLabel() {
    return missing(category) ? "Category unknown" : category;
  }

  public String dietaryTagsLabel() {
    return missing(tags) ? "Dietary tags unknown" : tags;
  }

  public boolean hasVerifiedHours() {
    return verified && !missing(hours);
  }

  private static boolean missing(String field) {
    return field == null || field.isBlank() || field.equals("?");
  }

  public String intervalAt(LocalDateTime arrival) {
    if (!hasVerifiedHours()) return "";
    int day = arrival.getDayOfWeek().getValue();
    for (String interval : hours.split(",")) {
      String[] parts = interval.split("@");
      String[] days = parts[0].split("-");
      int first = Integer.parseInt(days[0]), last = Integer.parseInt(days[days.length - 1]);
      String[] times = parts[1].split("-");
      LocalTime time = arrival.toLocalTime();
      if (day >= first
          && day <= last
          && !time.isBefore(LocalTime.parse(times[0]))
          && time.isBefore(LocalTime.parse(times[1]))) return times[0] + "–" + times[1];
    }
    return "";
  }

  public static MealItem[] fixtures() {
    return new MealItem[] {
      new MealItem(
          "M1",
          "Demo Canteen",
          "Vegetable rice",
          "RICE",
          "VEGETARIAN",
          790,
          true,
          "1-5@10:00-14:00",
          "DEMO"),
      new MealItem("M2", "Demo Café", "Bean wrap", "WRAP", "VEGETARIAN", 800, false, "?", "DEMO"),
      new MealItem("M3", "Demo Café", "Fruit cup", "FRUIT", "VEGETARIAN", -1, false, "?", "DEMO"),
      new MealItem(
          "M4",
          "Demo Canteen",
          "Chicken rice",
          "RICE",
          "OMNIVORE",
          700,
          true,
          "1-5@10:00-14:00",
          "DEMO"),
      new MealItem(
          "M5",
          "Demo Stall",
          "Tofu noodles",
          "NOODLES",
          "VEGETARIAN",
          750,
          true,
          "1-5@14:00-17:00",
          "DEMO")
    };
  }
}
