package campus.ui;

import campus.io.StorageException;
import campus.service.LedgerService;

/** Clears the current data folder and returns its empty ledger service. */
@FunctionalInterface
public interface ResetHandler {
  LedgerService reset() throws StorageException;
}
