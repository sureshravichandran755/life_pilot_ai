package com.lifepilot.core.identity;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Accounts in the sign-in system. Every method throws a {@code RestClientException} if it cannot be
 * reached. Changing an account that no longer exists does nothing.
 */
public interface SignInAccounts {

    /** Account details, without any credentials. */
    Optional<Map<String, Object>> find(String keycloakId);

    /** True if the account exists, is enabled and has a verified email address. */
    boolean isUsable(String keycloakId);

    /** Past sign-in events and open sessions. */
    List<Map<String, Object>> history(String keycloakId);

    /** Ends all sessions and prevents new ones. */
    void lock(String keycloakId);

    void delete(String keycloakId);
}
