package campus.ai;

import campus.model.Category;

/** Editable expense fields; amount stays exact decimal text until Java validates it. */
public record Draft(String amount, String date, String description, Category category) {}
