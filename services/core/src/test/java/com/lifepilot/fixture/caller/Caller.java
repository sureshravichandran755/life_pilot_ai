package com.lifepilot.fixture.caller;

import com.lifepilot.fixture.owner.internal.Secret;

/** Breaks the rule on purpose: uses another module's internal type. */
public class Caller {

    Secret secret;

    public Caller(Secret secret) {
        this.secret = secret;
    }
}
