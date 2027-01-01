-- Stands in for a later module, so that tests can use an optional consent purpose.
INSERT INTO notices (purpose, number, language, title, body, sha256, needs_new_consent)
VALUES ('diary', 1, 'en', 'Diary', 'Test notice', 'x', true);

CREATE TABLE diary_entries (
    id      bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id uuid NOT NULL REFERENCES users (id),
    text    text NOT NULL
);
ALTER TABLE diary_entries ENABLE ROW LEVEL SECURITY;
CREATE POLICY own_rows ON diary_entries TO lifepilot_app
    USING (user_id = current_app_user()) WITH CHECK (user_id = current_app_user());
GRANT SELECT, INSERT, DELETE ON diary_entries TO lifepilot_app;
