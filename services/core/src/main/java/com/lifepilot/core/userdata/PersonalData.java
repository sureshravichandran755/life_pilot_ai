package com.lifepilot.core.userdata;

import java.util.Set;
import java.util.UUID;

/**
 * One type of personal data that a module stores. Each module with user data registers a bean, so
 * that export and deletion cover everything. A test fails if a user table is missing here.
 */
public interface PersonalData {

    /** The purpose that every account needs. */
    String ACCOUNT = "account";

    /** Name in exports, in the deletion response and in the setting lifepilot.retention.rules. */
    String name();

    /** The consent purpose that allows storing this data. */
    String purpose();

    /** Database tables that hold this data. */
    Set<String> tables();

    /** Everything stored about the user. Runs inside the user's transaction. */
    Object export(UUID userId);

    /** Deletes the data. Runs inside the user's transaction and must be safe to repeat. */
    void erase(UUID userId);
}
