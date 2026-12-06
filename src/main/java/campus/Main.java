package campus;

import campus.ai.*;
import campus.io.*;
import campus.service.*;
import campus.ui.*;
import java.io.IOException;
import java.nio.file.*;
import java.time.*;
import javax.swing.*;

public final class Main {
  public static void main(String[] args) {
    java.util.Locale.setDefault(java.util.Locale.ENGLISH);
    boolean scripted = false;
    LocalDate date = null;
    Path folder = null;
    for (int i = 0; i < args.length; i++)
      switch (args[i]) {
        case "--sample-chat" -> scripted = true;
        case "--demo" -> {
          scripted = true;
          if (date == null) date = LocalDate.of(2026, 12, 1);
        }
        case "--date" -> date = LocalDate.parse(args[++i]);
        case "--data" -> folder = Path.of(args[++i]);
        default ->
            throw new IllegalArgumentException("Use --demo, --sample-chat, --date YYYY-MM-DD or --data PATH.");
      }
    final boolean demo = date != null;
    Clock clock =
        demo
            ? Clock.fixed(date.atTime(12, 0).atZone(LedgerService.KL).toInstant(), LedgerService.KL)
            : Clock.system(LedgerService.KL);
    Path dir =
        folder != null
            ? folder
            : Path.of(
                System.getProperty("user.home"), ".campus-lunch-budget", demo ? "demo" : "accounts");
    String endpoint = System.getenv("LUNCH_AI_URL"), model = System.getenv("LUNCH_AI_MODEL");
    ChatInterpreter ai =
        new ChatInterpreter(
            endpoint,
            model,
            System.getenv("LUNCH_AI_KEY"),
            scripted
                && (endpoint == null || endpoint.isBlank() || model == null || model.isBlank()));
    SwingUtilities.invokeLater(
        () -> {
          Theme.install();
          if (demo) open(clock, dir, ai, true);
          else StudentAccess.start(dir, clock, ai);
        });
  }

  private static void open(Clock clock, Path dir, ChatInterpreter ai, boolean demo) {
    while (true) {
      Store store = null;
      try {
        store = new Store(dir);
        LedgerService service = new LedgerService(clock, store);
        final Store active = store;
        WeeklyMeals planner = new WeeklyMeals(service, store.directory());
        Desk frame =
            new Desk(
                service,
                ai,
                demo,
                () -> {
                  close(active);
                  open(clock, dir, ai, demo);
                });
        frame.getRootPane().putClientProperty(WeeklyMeals.class, planner);
        frame.setVisible(true);
        return;
      } catch (StorageException ex) {
        if (store != null) close(store);
        if (JOptionPane.showOptionDialog(
                null,
                ex.getMessage(),
                "Cannot open month",
                JOptionPane.DEFAULT_OPTION,
                JOptionPane.ERROR_MESSAGE,
                null,
                new String[] {"Retry", "Exit"},
                "Retry")
            != 0) return;
      }
    }
  }

  private static void close(Store store) {
    try {
      store.close();
    } catch (IOException e) {
      System.err.println(e.getMessage());
    }
  }
}
