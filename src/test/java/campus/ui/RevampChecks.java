package campus.ui;

import campus.Main;
import campus.io.Store;
import campus.model.Plan;
import campus.service.LedgerService;
import campus.service.WeeklyMeals;
import campus.service.MealFinder.MealPlan;
import campus.model.MealItem.CatalogueItem;
import java.awt.*;
import java.nio.file.*;
import java.time.*;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import javax.swing.*;
import javax.swing.text.JTextComponent;

public class RevampChecks {
  static <T> T edt(Callable<T> action) throws Exception {
    var f = new FutureTask<>(action);
    SwingUtilities.invokeAndWait(f);
    return f.get();
  }
  static <T extends Component> T find(Component c, Class<T> cls, String text) {
    if (cls.isInstance(c) && c.isShowing() && (text == null || c instanceof AbstractButton b && text.equals(b.getText())))
      return cls.cast(c);
    if (c instanceof Container p) for (Component k : p.getComponents()) {
      T result = find(k, cls, text);
      if (result != null) return result;
    }
    return null;
  }
  static <T extends Component> T waitFor(Class<T> cls, String text, String title) throws Exception {
    for (int i = 0; i < 120; i++) {
      T result = edt(() -> {
        for (Window w : Window.getWindows()) {
          if (title != null && (!(w instanceof JDialog d) || !title.equals(d.getTitle()))) continue;
          T v = find(w, cls, text);
          if (v != null) return v;
        }
        return null;
      });
      if (result != null) return result;
      Thread.sleep(60);
    }
    throw new AssertionError("Missing " + text + " in " + title);
  }
  static void click(String name, String window) throws Exception {
    JButton b = waitFor(JButton.class, name, window);
    if (!edt(b::isEnabled)) throw new AssertionError("Disabled " + name);
    SwingUtilities.invokeLater(b::doClick);
    Thread.sleep(160);
  }
  public static void main(String[] args) {
    try {
      Path dir = Files.createTempDirectory("weekly-ui-check");
      LocalDate day = LocalDate.now(LedgerService.KL);
      Main.main(new String[]{"--sample-chat","--data",dir.toString()});
      var user = waitFor(JTextField.class,null,null);
      edt(() -> {user.setText("StudentA"); return null;});
      var pass = waitFor(JPasswordField.class,null,null);
      edt(() -> {pass.setText("testonly123"); return null;});
      click("Create account",null);
      waitFor(JButton.class,"Continue",null);
      var display = waitFor(JTextField.class,null,null);
      edt(() -> {
        display.setText("Aina");
        var body = display.getParent().getParent();
        find((Container)body.getComponent(2),JTextField.class,null).setText("19");
        return null;
      });
      click("Continue",null);
      var allowance = waitFor(JTextField.class,null,null);
      edt(() -> {allowance.setText("32");return null;});
      click("Continue",null);
      var date = waitFor(JToggleButton.class,""+day.getDayOfMonth(),null);
      edt(() -> {date.doClick();return null;});
      click("Continue",null);
      click("Save plan",null);
      Desk desk = waitFor(Desk.class, null, null);
      waitFor(Dashboard.class,null,null);
      MealPlan basket = new MealPlan();
      basket.add(new CatalogueItem("G", "A", "Grilled Chicken Chop", "Makanan", "Grill", 1690), 1);
      basket.add(new CatalogueItem("J", "A", "Apple juice", "Minuman", "Juice", 790), 1);
      edt(() -> WeeklyPane.planner(desk).schedule(day, "Andalus Cafe", basket));
      long before = edt(() -> desk.service.budget().balance());
      click("Recommended for you", null);
      var taste = waitFor(JCheckBox.class, "Rice", "Recommended for you");
      edt(() -> { taste.doClick(); return null; });
      click("Save my tastes", "Recommended for you");
      JTable picks = waitFor(JTable.class, null, "Recommended for you");
      String chosen = edt(() -> {
        if (picks.getRowCount() < 1 || !picks.getValueAt(0, 2).equals("Rice")) throw new AssertionError("Rice picks");
        picks.setRowSelectionInterval(0, 0);
        return picks.getValueAt(0, 0).toString();
      });
      click("Add to cart", "Recommended for you");
      if (!edt(() -> picks.isShowing() && taste.isSelected() && picks.getSelectedRow() == 0))
        throw new AssertionError("Recommendation selection lost after add");
      String second = edt(() -> {
        for (int i = 1; i < picks.getRowCount(); i++) {
          if (picks.getValueAt(i, 1).equals(picks.getValueAt(0, 1))
              && !chosen.equals(picks.getValueAt(i, 0))) {
            picks.setRowSelectionInterval(i, i);
            return picks.getValueAt(i, 0).toString();
          }
        }
        throw new AssertionError("No second dish in the outlet");
      });
      click("Add to cart", "Recommended for you");
      click("View cart", "Recommended for you");
      JTable receipt = waitFor(JTable.class, null, "Estimated receipt");
      edt(() -> {
        if (receipt.getRowCount() != 2 || !chosen.equals(receipt.getValueAt(0, 0))
            || !second.equals(receipt.getValueAt(1, 0))) throw new AssertionError("Cart contents");
        return null;
      });
      click("Save receipt to Expense chat", "Estimated receipt");
      var chat = waitFor(WeeklyPane.class, null, null);
      JTable week = edt(() -> find(chat, JTable.class, null));
      if (!edt(() -> week.getValueAt(0, 3).equals("Pending") && desk.service.budget().balance() == before))
        throw new AssertionError("Pending receipt and balance");
      click("Mark as eaten", null);
      long afterFirst = edt(() -> desk.service.budget().balance());
      if (!edt(() -> week.getValueAt(1, 3).toString().contains("Saved") && afterFirst < before
          && !find(chat, JButton.class, "Mark as eaten").isEnabled())) throw new AssertionError("First confirmed once");
      edt(() -> { week.setRowSelectionInterval(0, 0); return null; });
      click("Mark as eaten", null);
      if (!edt(() -> week.getValueAt(0, 3).equals("Saved · T002") && desk.service.budget().balance() == afterFirst - 2480
          && !find(chat, JButton.class, "Mark as eaten").isEnabled())) throw new AssertionError("Second confirmed once");
      System.out.println("Swing passed: live KL date, two dishes added in one recommendations session, two receipts confirmed independently.");
      var ledger = desk.service;
      for (int i=0;i<24;i++)
        ledger.confirm(ledger.review(null),"1.15",day.toString(),campus.model.Category.values()[i%4],"Café lunch · Chicken and rice "+i,false);
      click("Dashboard",null);
      var dashboard=waitFor(Dashboard.class,null,null);
      edt(() -> {
        var image=new java.awt.image.BufferedImage(desk.getWidth(),desk.getHeight(),1);
        desk.paint(image.getGraphics());
        javax.imageio.ImageIO.write(image,"png",Path.of("work/ledger-dashboard.png").toFile());
        return null;
      });
      var report=campus.service.MonthlyStatement.forAccount(desk.account, YearMonth.from(day),day);
      if(report.totalSen!=ledger.budget().actual()) throw new AssertionError("incorrect total");
      ReceiptBook.save(Path.of("work/book-check.pdf"),report,"Aina",false);
      ReceiptBook.save(Path.of("work/book-check.eml"),report,"Aina",true);
      click("My profile",null);
      var veg=waitFor(JCheckBox.class,"Vegetarian","My profile");
      edt(() -> {veg.doClick();return null;});
      click("OK","My profile");
      if (!edt(() -> desk.preferences().tags().equals("VEGETARIAN") && desk.service.data().plan.tags.equals("ANY"))) throw new AssertionError("current preferences");
      click("Sign out",null);
      waitFor(JButton.class,"Sign in",null);
      var login=waitFor(JTextField.class,null,null);
      var password=waitFor(JPasswordField.class,null,null);
      edt(() -> {login.setText("StudentA");password.setText("testonly123");return null;});
      click("Sign in",null);
      Desk restored=waitFor(Desk.class,null,null);
      if (!edt(() -> restored.service.budget().actual()==report.totalSen && restored.preferences().tags().equals("VEGETARIAN") && WeeklyPane.planner(restored).week(day).meals().length==2)) throw new AssertionError("restart");
      System.out.println("Account onboarding, dashboard, export, updated dietary preferences, logout, sign in and planner restore passed.");
      System.exit(0);
    } catch (Throwable t) { t.printStackTrace(); System.exit(1); }
  }
}
