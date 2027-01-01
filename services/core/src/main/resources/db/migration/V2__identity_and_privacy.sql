-- Identity, consent, audit, deletion. See docs/modules/M1-identity-and-privacy.md.
--
-- Row-level security: every transaction sets app.user_id (UserTransactions.java), and
-- lifepilot_app sees only that user's rows. Without it, lifepilot_app sees none.

CREATE FUNCTION current_app_user() RETURNS uuid
    LANGUAGE sql STABLE
    RETURN nullif(current_setting('app.user_id', true), '')::uuid;

CREATE TABLE users (
    id                 uuid PRIMARY KEY,
    keycloak_id        text        NOT NULL UNIQUE,
    status             text        NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'deleting')),
    adult_confirmed_at timestamptz NOT NULL,
    created_at         timestamptz NOT NULL DEFAULT now()
);
ALTER TABLE users ENABLE ROW LEVEL SECURITY;
CREATE POLICY own_rows ON users TO lifepilot_app
    USING (id = current_app_user()) WITH CHECK (id = current_app_user());
GRANT SELECT, INSERT, UPDATE (status) ON users TO lifepilot_app;

-- Notices are never changed after publication. A new text is a new number.
CREATE TABLE notices (
    purpose           text        NOT NULL,
    number            int         NOT NULL CHECK (number > 0),
    language          text        NOT NULL,
    title             text        NOT NULL,
    body              text        NOT NULL,
    sha256            text        NOT NULL,
    -- True if the purpose changed, so earlier consent no longer counts.
    needs_new_consent boolean     NOT NULL,
    published_at      timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (purpose, number, language)
);
GRANT SELECT ON notices TO lifepilot_app;

CREATE TABLE consent_events (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id       uuid        NOT NULL REFERENCES users (id),
    purpose       text        NOT NULL,
    notice_number int         NOT NULL,
    language      text        NOT NULL,
    granted       boolean     NOT NULL,
    decided_at    timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (purpose, notice_number, language) REFERENCES notices (purpose, number, language)
);
CREATE INDEX ON consent_events (user_id, purpose, id DESC);
ALTER TABLE consent_events ENABLE ROW LEVEL SECURITY;
CREATE POLICY own_rows ON consent_events TO lifepilot_app
    USING (user_id = current_app_user()) WITH CHECK (user_id = current_app_user());
GRANT SELECT, INSERT ON consent_events TO lifepilot_app;

CREATE TABLE audit_events (
    id       bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id  uuid        NOT NULL REFERENCES users (id),
    actor    text        NOT NULL CHECK (actor IN ('user', 'system')),
    action   text        NOT NULL,
    detail   text,
    result   text        NOT NULL CHECK (result IN ('done', 'refused')),
    trace_id text,
    at       timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX ON audit_events (user_id, id DESC);
CREATE INDEX ON audit_events (at);
ALTER TABLE audit_events ENABLE ROW LEVEL SECURITY;
CREATE POLICY own_rows ON audit_events TO lifepilot_app
    USING (user_id = current_app_user()) WITH CHECK (user_id = current_app_user());
GRANT SELECT, INSERT ON audit_events TO lifepilot_app;

-- System table, not limited to one user, because the runner must find every user's jobs.
-- It holds IDs and settings only, never personal content. No endpoint exposes it.
CREATE TABLE jobs (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    type       text        NOT NULL,
    user_id    uuid        NOT NULL,
    payload    jsonb       NOT NULL,
    state      text        NOT NULL DEFAULT 'waiting' CHECK (state IN ('waiting', 'failed')),
    attempts   int         NOT NULL DEFAULT 0,
    run_after  timestamptz NOT NULL DEFAULT now(),
    last_error text,
    trace_id   text,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX ON jobs (run_after) WHERE state = 'waiting';
GRANT SELECT, INSERT, UPDATE, DELETE ON jobs TO lifepilot_app;

-- The locked copy of deleted data. lifepilot_app can add to it but never read it.
CREATE TABLE retained_records (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id     uuid        NOT NULL,
    data_type   text        NOT NULL,
    content     jsonb       NOT NULL,
    deleted_at  timestamptz NOT NULL DEFAULT now(),
    erase_after timestamptz NOT NULL
);
CREATE INDEX ON retained_records (erase_after);
GRANT INSERT ON retained_records TO lifepilot_app;

-- The functions below run with the owner's rights, so each does one narrow thing.

-- Sign-in happens before the user is known, so this looks up one Keycloak ID.
CREATE FUNCTION find_user(p_keycloak_id text)
    RETURNS TABLE (id uuid, status text, created_at timestamptz)
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = ''
AS $$
    SELECT u.id, u.status, u.created_at FROM public.users u WHERE u.keycloak_id = p_keycloak_id
$$;

-- Works only for the current user, and only once their account is being deleted.
CREATE FUNCTION erase_current_user() RETURNS void
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = ''
AS $$
DECLARE
    target uuid := public.current_app_user();
BEGIN
    PERFORM 1 FROM public.users WHERE id = target AND status = 'deleting' FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'the account is not being deleted' USING ERRCODE = 'insufficient_privilege';
    END IF;
    DELETE FROM public.consent_events WHERE user_id = target;
    DELETE FROM public.audit_events WHERE user_id = target;
    DELETE FROM public.users WHERE id = target;
END
$$;

-- Removes locked copies past their date, and audit entries older than one year.
CREATE FUNCTION erase_expired_records(OUT retained bigint, OUT audit bigint)
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = ''
AS $$
BEGIN
    DELETE FROM public.retained_records WHERE erase_after <= now();
    GET DIAGNOSTICS retained = ROW_COUNT;
    DELETE FROM public.audit_events WHERE at < now() - interval '1 year';
    GET DIAGNOSTICS audit = ROW_COUNT;
END
$$;

REVOKE ALL ON FUNCTION find_user(text), erase_current_user(), erase_expired_records() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION find_user(text), erase_current_user(), erase_expired_records()
    TO lifepilot_app;
