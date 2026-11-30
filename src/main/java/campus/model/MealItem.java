package campus.model;

import java.time.*;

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
  public String intervalAt(LocalDateTime arrival) {
    if (!verified) return "";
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
