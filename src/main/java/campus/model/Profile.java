package campus.model;

/** The details entered during onboarding, shared by setup and profile editing. */
public record Profile(String name, String age, String campus) {
  public String invalidName() {
    if (name.isEmpty()) return "Enter the name to show.";
    return name.length() > 40 ? "Use 40 characters or fewer." : null;
  }

  public String invalidAge() {
    return !age.isEmpty() && !age.matches("[0-9]{1,3}")
        ? "Enter a whole number, or leave this blank." : null;
  }

  public String invalidCampus() {
    return campus.length() > 60 ? "Use 60 characters or fewer." : null;
  }
}
