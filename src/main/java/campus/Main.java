package campus;

import campus.ai.*;
import campus.io.*;
import campus.service.*;
import campus.ui.*;
import java.io.IOException;
import java.nio.file.*;
import java.time.*;
import java.util.Properties;
import javax.swing.*;

public final class Main {
  public static void main(String[] args) {
    boolean scripted = false;
    LocalDate date = null;
    Path folder = null;
    for (int i = 0; i < args.length; i++)
      switch (args[i]) {
        case "--demo" -> {
          scripted = true;
          if (date == null) date = LocalDate.of(2026, 12, 1);
        }
        case "--date" -> date = LocalDate.parse(args[++i]);
        case "--data" -> folder = Path.of(args[++i]);
        default ->
            throw new IllegalArgumentException("Use --demo, --date YYYY-MM-DD or --data PATH.");
      }
    final boolean demo = date != null;
    Clock clock =
        demo
            ? Clock.fixed(date.atTime(12, 0).atZone(LedgerService.KL).toInstant(), LedgerService.KL)
            : Clock.system(LedgerService.KL);
    Path appFolder = Path.of(System.getProperty("user.home"), ".campus-lunch-budget");
    Path dir = folder != null ? folder : appFolder.resolve(demo ? "demo" : "months");
    Properties config = readConfig(appFolder.resolve("config.txt"));
    String endpoint = setting(config, "ILMUCODE_API_URL", "LUNCH_AI_URL");
    String model = setting(config, "ILMUCODE_MODEL", "LUNCH_AI_MODEL");
    String key = setting(config, "ILMUCODE_API_KEY", "LUNCH_AI_KEY");
    ChatInterpreter ai =
        new ChatInterpreter(endpoint, model, key,
            scripted && endpoint == null && model == null && key == null);
    SwingUtilities.invokeLater(
        () -> {
          Theme.install();
          open(clock, dir, ai, demo);
        });
  }

  private static Properties readConfig(Path path) {
    Properties config = new Properties();
    try (var reader = Files.newBufferedReader(path)) {
      config.load(reader);
    } catch (NoSuchFileException ignored) {
      // A local config is optional when using environment variables.
    } catch (IOException | IllegalArgumentException ex) {
      config.clear();
      System.err.println("Could not read the local AI config.txt. Check the file and restart.");
    }
    return config;
  }

  private static String setting(Properties config, String name, String legacyName) {
    String value = System.getenv(name);
    if (value == null || value.isBlank()) value = System.getenv(legacyName);
    if (value == null || value.isBlank()) value = config.getProperty(name);
    return value == null || value.isBlank() ? null : value.strip();
  }

  private static void open(Clock clock, Path dir, ChatInterpreter ai, boolean demo) {
    while (true) {
      Store store = null;
      try {
        store = new Store(dir);
        LedgerService service = new LedgerService(clock, store);
        final Store active = store;
        Desk frame =
            new Desk(
                service,
                ai,
                demo,
                () -> {
                  close(active);
                  open(clock, dir, ai, demo);
                });
        frame.useResetHandler(service::reset);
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
