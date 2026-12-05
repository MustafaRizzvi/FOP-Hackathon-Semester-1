package campus.io;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public final class AccountDataStore {

    private final String accountId;
    private final Path accountDirectory;
    private final Path monthsDirectory;

    // Constructor
    public AccountDataStore(Path dataDirectory, String accountId)
            throws IOException {

        // Validate account ID
        if (accountId == null ||
                !accountId.matches("[a-zA-Z0-9_-]{1,80}")) {

            throw new IllegalArgumentException(
                    "Invalid account ID: " + accountId
            );
        }

        this.accountId = accountId;

        // Main accounts directory
        Path accountsDirectory = dataDirectory
                .toAbsolutePath()
                .normalize()
                .resolve("accounts");

        // Individual account directory
        this.accountDirectory = accountsDirectory
                .resolve(accountId)
                .normalize();

        // Prevent directory traversal
        if (!this.accountDirectory.startsWith(accountsDirectory)) {
            throw new IllegalArgumentException(
                    "Invalid account directory"
            );
        }

        // Monthly data directory
        this.monthsDirectory =
                accountDirectory.resolve("months");

        // Create required directories
        Files.createDirectories(accountDirectory);
        Files.createDirectories(monthsDirectory);
    }

    // ==========================================
    // ACCOUNT INFORMATION
    // ==========================================

    public String accountId() {
        return accountId;
    }

    public Path accountDirectory() {
        return accountDirectory;
    }
public Path monthsDirectory() {
    return monthsDirectory;
}
    // ==========================================
    // PROFILE STORAGE
    // ==========================================

    public Path profileFile() {
        return accountDirectory.resolve("profile.txt");
    }

    public void saveProfile(String content) throws IOException {
        writeFile(profileFile(), content);
    }

    public String loadProfile() throws IOException {
        return readFile(profileFile());
    }

    // ==========================================
    // ONBOARDING STORAGE
    // ==========================================

    public Path onboardingFile() {
        return accountDirectory.resolve("onboarding.txt");
    }

    public void saveOnboarding(String content) throws IOException {
        writeFile(onboardingFile(), content);
    }
    public String loadOnboarding() throws IOException {
        return readFile(onboardingFile());
    }

    // ==========================================
    // EMAIL PREFERENCES STORAGE
    // ==========================================

    public Path preferencesFile() {
        return accountDirectory.resolve("preferences.txt");
    }

    public void savePreferences(String content) throws IOException {
        writeFile(preferencesFile(), content);
    }

    public String loadPreferences() throws IOException {
        return readFile(preferencesFile());
    }
public boolean isEmailEnabled() throws IOException {
    String preferences = loadPreferences();

    if (preferences == null) {
        return false;
    }

    for (String line : preferences.split("\\R")) {
        if (line.startsWith("EMAIL_ENABLED|")) {
            return line.equals("EMAIL_ENABLED|true");
        }
    }

    return false;
}
    // ==========================================
    // MONTHLY DATA STORAGE
    // ==========================================

    public Path monthDirectory(String month) {

    if (month == null) {
        throw new IllegalArgumentException(
                "Month cannot be null"
        );
    }

    try {
        java.time.YearMonth parsed =
                java.time.YearMonth.parse(month);

        return monthsDirectory.resolve(
                parsed.toString()
        );

    } catch (java.time.format.DateTimeParseException e) {
        throw new IllegalArgumentException(
                "Invalid month. Use YYYY-MM.",
                e
        );
    }
}

    // ==========================================
    // FILE READING
    // ==========================================

    private String readFile(Path file) throws IOException {

        Path safeFile = validatePath(file);

        if (!Files.exists(safeFile)) {
            return null;
        }

        return Files.readString(
                safeFile,
                StandardCharsets.UTF_8
        );
    }

    // ==========================================
    // FILE WRITING
    // ==========================================

    private void writeFile(Path file, String content)
            throws IOException {

        if (content == null) {
            throw new IllegalArgumentException(
                    "File content cannot be null"
            );
        }

        Path safeFile = validatePath(file);

        Path parent = safeFile.getParent();

        Files.createDirectories(parent);

        // Create temporary file beside destination
        Path temporaryFile = Files.createTempFile(
                parent,
                ".account-",
                ".tmp"
        );

        try {

            // Write using UTF-8
            Files.writeString(
                    temporaryFile,
                    content,
                    StandardCharsets.UTF_8
            );

            // Replace destination atomically
            Files.move(
                    temporaryFile,
                    safeFile,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
            );

        } finally {

            // Remove temporary file if it still exists
            Files.deleteIfExists(temporaryFile);
        }
    }

    // ==========================================
    // PATH VALIDATION
    // ==========================================

    private Path validatePath(Path file) {

        Path safeFile = file
                .toAbsolutePath()
                .normalize();

        if (!safeFile.startsWith(accountDirectory)) {
            throw new IllegalArgumentException(
                    "File is outside account directory"
            );
        }

        return safeFile;
    }
// ==========================================
// MONTHLY STORE INTEGRATION
// ==========================================
// EMAIL DELIVERY TRACKING

public Path emailDeliveryFile(String month) {
    try {
        java.time.YearMonth parsed =
                java.time.YearMonth.parse(month);

        return accountDirectory.resolve(
                "email-delivery-" + parsed + ".txt"
        );

    } catch (java.time.format.DateTimeParseException e) {
        throw new IllegalArgumentException(
                "Invalid month. Use YYYY-MM.", e
        );
    }
}

public boolean isEmailDelivered(String month)
        throws IOException {

    String status = readFile(emailDeliveryFile(month));
    return "SENT".equals(status);
}

public void markEmailDelivered(String month)
        throws IOException {

    writeFile(emailDeliveryFile(month), "SENT");
}
public Store openMonthStore() throws StorageException {
    return new Store(monthsDirectory);
}
}

