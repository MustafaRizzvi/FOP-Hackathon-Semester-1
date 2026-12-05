package campus.io;

import static java.nio.file.StandardCopyOption.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Properties;

public final class AccountFiles {
  private AccountFiles() {}

  public static Properties read(Path file) throws StorageException {
    Properties values = new Properties();
    try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
      values.load(reader);
      if (!"1".equals(values.remove("version"))) throw new IOException("Unsupported version.");
    } catch (NoSuchFileException ex) {
      return values;
    } catch (IOException | IllegalArgumentException ex) {
      throw new StorageException("Cannot read " + file, ex);
    }
    return values;
  }

  public static void write(Path file, Properties values) throws StorageException {
    Path temp = null;
    try {
      temp = Files.createTempFile(file.getParent(), "account-", ".tmp");
      Properties copy = new Properties();
      copy.putAll(values);
      copy.setProperty("version", "1");
      try (var writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
        copy.store(writer, null);
      }
      Files.move(temp, file, ATOMIC_MOVE, REPLACE_EXISTING);
    } catch (IOException ex) {
      if (temp != null) {
        try {
          Files.deleteIfExists(temp);
        } catch (IOException cleanup) {
          ex.addSuppressed(cleanup);
        }
      }
      throw new StorageException("Cannot save " + file, ex);
    }
  }
}
