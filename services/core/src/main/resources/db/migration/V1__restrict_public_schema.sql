-- The runtime role may use the schema but not create anything in it.
-- Each later migration grants access to its own tables explicitly.
REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO lifepilot_app;
