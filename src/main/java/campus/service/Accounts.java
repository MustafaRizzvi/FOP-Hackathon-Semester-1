package campus.service;

import campus.io.*;
import campus.model.ValidationException;
import java.nio.file.Path;
import java.security.*;
import java.time.Clock;
import java.util.*;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Entry point for the startup controller. One desktop instance owns the account directory. */
public final class Accounts implements AutoCloseable {
  public enum Screen { WELCOME, SIGN_IN, ONBOARDING, DASHBOARD }

  public record Startup(Screen screen, AccountSession.Step step, boolean needsPlan) {}

  private static final SecureRandom RANDOM = new SecureRandom();
  private static final int HASH_ITERATIONS = 600_000;
  private final Store lock;
  private final Path registry;
  private final Clock clock;
  private Properties users;
  private AccountSession active;
  private boolean closed;

  public Accounts(Path directory, Clock clock) throws StorageException {
    this.clock = clock.withZone(LedgerService.KL);
    lock = new Store(directory);
    registry = directory.resolve("accounts.properties");
    try {
      users = AccountFiles.read(registry);
      String id = users.getProperty("active");
      if (id != null) active = open(id);
    } catch (StorageException ex) {
      try {
        lock.close();
      } catch (java.io.IOException cleanup) {
        ex.addSuppressed(cleanup);
      }
      throw ex;
    }
  }

  public synchronized Startup startup() throws StorageException {
    requireOpen();
    if (active != null) return active.startup();
    Screen screen = users.containsKey("visited") ? Screen.SIGN_IN : Screen.WELCOME;
    return new Startup(screen, null, false);
  }

  public synchronized AccountSession current() {
    requireOpen();
    return active;
  }

  public synchronized AccountSession register(String username, char[] password)
      throws ValidationException, StorageException {
    requireSignedOut();
    String key = usernameKey(username);
    if (users.containsKey(key)) throw new ValidationException("Username", "Username is in use.");
    if (password == null || password.length < 8 || password.length > 256)
      throw new ValidationException("Password", "Enter 8 to 256 characters.");
    byte[] salt = new byte[16];
    RANDOM.nextBytes(salt);
    var encoder = Base64.getEncoder();
    String id = UUID.randomUUID().toString();
    return activate(id, key, id + "|" + encoder.encodeToString(salt)
        + "|" + encoder.encodeToString(hash(password, salt)));
  }

  public synchronized AccountSession signIn(String username, char[] password)
      throws ValidationException, StorageException {
    requireSignedOut();
    String saved = users.getProperty(usernameKey(username));
    if (saved != null && password != null && password.length <= 256) {
      String[] parts = saved.split("\\|", -1);
      try {
        if (parts.length != 3) throw new IllegalArgumentException("Invalid account entry.");
        var decoder = Base64.getDecoder();
        byte[] salt = decoder.decode(parts[1]);
        byte[] expected = decoder.decode(parts[2]);
        if (salt.length != 16 || expected.length != 32)
          throw new IllegalArgumentException("Invalid password hash.");
        if (MessageDigest.isEqual(expected, hash(password, salt)))
          return activate(parts[0], null, null);
      } catch (IllegalArgumentException ex) {
        throw new StorageException("Cannot read credentials from " + registry, ex);
      }
    }
    throw new ValidationException("Password", "Incorrect username or password.");
  }

  public synchronized void logout() throws StorageException {
    requireOpen();
    if (active == null) return;
    Properties next = copyUsers();
    next.remove("active");
    AccountFiles.write(registry, next);
    users = next;
    AccountSession previous = active;
    active = null;
    previous.close();
  }

  @Override
  public synchronized void close() throws StorageException {
    if (closed) return;
    closed = true;
    try {
      if (active != null) active.close();
    } finally {
      active = null;
      try {
        lock.close();
      } catch (java.io.IOException ex) {
        throw new StorageException("Cannot close the account directory.", ex);
      }
    }
  }

  private AccountSession activate(String id, String key, String value) throws StorageException {
    AccountSession candidate = open(id);
    try {
      Properties next = copyUsers();
      if (key != null) next.setProperty(key, value);
      next.setProperty("active", id);
      next.setProperty("visited", "true");
      AccountFiles.write(registry, next);
      users = next;
      active = candidate;
      return active;
    } catch (StorageException ex) {
      try {
        candidate.close();
      } catch (StorageException cleanup) {
        ex.addSuppressed(cleanup);
      }
      throw ex;
    }
  }

  private AccountSession open(String id) throws StorageException {
    try {
      if (!UUID.fromString(id).toString().equals(id)) throw new IllegalArgumentException(id);
    } catch (IllegalArgumentException ex) {
      throw new StorageException("Invalid account ID in " + registry, ex);
    }
    return new AccountSession(id, clock, lock.directory().resolve(id));
  }

  private Properties copyUsers() {
    Properties copy = new Properties();
    copy.putAll(users);
    return copy;
  }

  private void requireOpen() {
    if (closed) throw new IllegalStateException("The account directory is closed.");
  }

  private void requireSignedOut() {
    requireOpen();
    if (active != null) throw new IllegalStateException("Sign out before switching accounts.");
  }

  private static String usernameKey(String name) throws ValidationException {
    String normalized = name == null ? "" : name.strip().toLowerCase(Locale.ROOT);
    if (!normalized.matches("[a-z0-9][a-z0-9_.@+-]{0,119}"))
      throw new ValidationException("Username", "Enter a username using letters, digits or ._@+-.");
    return "user." + normalized;
  }

  private static byte[] hash(char[] password, byte[] salt) throws StorageException {
    PBEKeySpec spec = new PBEKeySpec(password, salt, HASH_ITERATIONS, 256);
    try {
      return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
    } catch (GeneralSecurityException ex) {
      throw new StorageException("Password hashing is unavailable.", ex);
    } finally {
      spec.clearPassword();
    }
  }
}
