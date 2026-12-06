package campus.ui;

import campus.io.StorageException;
import campus.service.LedgerService;

/**
 * Supplied by the application entry point so "Reset Demo Profile" can clear stored data. The UI
 * cannot do this itself: the store belongs to the backend.
 *
 * <p>Expected behaviour: stop using the current ledger, delete the saved month snapshot(s) in the
 * data folder, reopen the store, and return a fresh, empty {@link LedgerService}. Throw {@link
 * StorageException} if anything could not be cleared, leaving the existing data as it was.
 *
 * <p>Example for Main, using only the existing {@code Store} API (the snapshots are the {@code
 * YYYY-MM.txt} files in {@code store.directory()}):
 *
 * <pre>{@code
 * desk.useResetHandler(() -> {
 *   Path dir = active.directory();
 *   close(active);                        // releases the folder lock
 *   deleteSnapshots(dir);                 // Main's own helper: delete each *.txt month file
 *   active = new Store(dir);
 *   return new LedgerService(clock, active);
 * });
 * }</pre>
 */
@FunctionalInterface
public interface ResetHandler {
  LedgerService reset() throws StorageException;
}
