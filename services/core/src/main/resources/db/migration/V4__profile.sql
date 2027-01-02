-- Optional profile. See docs/modules/M2-app-shell-and-profile.md and ADR 0015.

CREATE TABLE sports (
    code     text PRIMARY KEY,
    name     text NOT NULL,
    position int  NOT NULL UNIQUE
);
GRANT SELECT ON sports TO lifepilot_app;

INSERT INTO sports (code, name, position)
SELECT replace(lower(name), ' ', '-'), name, position
FROM unnest(ARRAY[
    'Archery', 'Athletics', 'Badminton', 'Basketball', 'Boxing', 'Chess', 'Cricket', 'Cycling',
    'Football', 'Golf', 'Gymnastics', 'Handball', 'Hockey', 'Judo', 'Kabaddi', 'Karate',
    'Kho kho', 'Mountaineering', 'Rowing', 'Rugby', 'Shooting', 'Skating', 'Squash', 'Swimming',
    'Table tennis', 'Taekwondo', 'Tennis', 'Triathlon', 'Volleyball', 'Weightlifting',
    'Wrestling', 'Yoga', 'Other'
]) WITH ORDINALITY AS list (name, position);

CREATE TABLE profiles (
    user_id  uuid PRIMARY KEY REFERENCES users (id),
    name     text CHECK (char_length(name) BETWEEN 1 AND 50),
    mode     text        NOT NULL CHECK (mode IN ('normal', 'player')),
    saved_at timestamptz NOT NULL DEFAULT now()
);
ALTER TABLE profiles ENABLE ROW LEVEL SECURITY;
CREATE POLICY own_rows ON profiles TO lifepilot_app
    USING (user_id = current_app_user()) WITH CHECK (user_id = current_app_user());
GRANT SELECT, INSERT, UPDATE, DELETE ON profiles TO lifepilot_app;

CREATE TABLE profile_sports (
    user_id    uuid NOT NULL REFERENCES profiles (user_id) ON DELETE CASCADE,
    position   int  NOT NULL CHECK (position BETWEEN 1 AND 5),
    sport      text NOT NULL REFERENCES sports (code),
    other_name text CHECK (char_length(other_name) BETWEEN 1 AND 40),
    level      text NOT NULL CHECK (level IN ('recreational', 'amateur', 'professional')),
    PRIMARY KEY (user_id, position),
    CHECK ((sport = 'other') = (other_name IS NOT NULL))
);
CREATE UNIQUE INDEX ON profile_sports (user_id, sport) WHERE sport <> 'other';
ALTER TABLE profile_sports ENABLE ROW LEVEL SECURITY;
CREATE POLICY own_rows ON profile_sports TO lifepilot_app
    USING (user_id = current_app_user()) WITH CHECK (user_id = current_app_user());
GRANT SELECT, INSERT, DELETE ON profile_sports TO lifepilot_app;

-- A draft, like the account notice in V3. Never edit it here. Add number 2 instead.
INSERT INTO notices (purpose, number, language, title, body, sha256, needs_new_consent)
SELECT 'profile', 1, 'en', 'Your LifePilot AI profile', body, encode(sha256(convert_to(body, 'UTF8')), 'hex'), true
FROM (VALUES ($notice$If you agree, [business name] stores the name you choose, whether you use the app as a Normal User or a Player, and your sports and levels. We use this to adapt the app to you, and for nothing else.

We don't sell it or use it for advertising. [Hosting provider] stores it for us.

This is optional. You can change your profile at any time, or withdraw your agreement under Privacy and data. We then erase it from the app and keep a locked copy for one year [reason, to be confirmed by the lawyer].

Questions or complaints: [name], [email].$notice$)) AS text (body);
