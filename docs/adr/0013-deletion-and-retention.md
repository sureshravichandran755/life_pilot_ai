# ADR 0013: Erase on deletion, with a locked copy for one year

**Status:** Accepted, 1 January 2027

## Context

India's DPDP Act requires erasure on request unless another law requires retention. DPDP Rule 8(3), which applies from mid-May 2027, requires personal data and processing logs to be kept for at least one year, even after an account is deleted.

## Decision

Deletion erases data from the product at once. A copy that the running core can write but not read is kept for one year, then erased. What is kept is a setting for each type of data.

## Consequences

Users must be told what is kept. A lawyer must confirm what the rule requires, especially for health data, before M3. Before any health data goes into the copy, it must be encrypted with a key the running system does not hold.
