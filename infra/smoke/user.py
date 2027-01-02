"""A test user who signs up and signs in through Keycloak's real pages, like the app's browser."""

import base64
import hashlib
import html
import http.cookiejar
import json
import re
import secrets
import time
import urllib.error
import urllib.parse
import urllib.request

KEYCLOAK = "http://localhost:8081/realms/lifepilot/protocol/openid-connect"
MAILBOX = "http://127.0.0.1:8025/api/v1"
REDIRECT = "com.lifepilot.app:/oauth2redirect"


class AppRedirect(Exception):
    """The browser was sent back to the app."""


class StopAtApp(urllib.request.HTTPRedirectHandler):
    def http_error_302(self, req, fp, code, msg, headers):
        target = headers.get("Location", "")
        if target.startswith(REDIRECT):
            raise AppRedirect(target)
        return super().http_error_302(req, fp, code, msg, headers)

    http_error_303 = http_error_302


class User:
    def __init__(self) -> None:
        self.email = f"canary-{secrets.token_hex(8)}@example.test"
        self.password = f"canary-{secrets.token_urlsafe(16)}"
        self.tokens: dict[str, str] = {}
        self._page = ""
        # Browsers treat localhost as secure, so cookies marked Secure work there without HTTPS.
        policy = http.cookiejar.DefaultCookiePolicy(secure_protocols=("http", "https"))
        cookies = urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar(policy))
        self._browser = urllib.request.build_opener(cookies, StopAtApp)
        self._verifier = secrets.token_urlsafe(48)

    def open_sign_up(self) -> None:
        self._open("create")

    def submit_sign_up(self) -> None:
        """Keycloak asks for a password only after the email address is verified."""
        self._submit({"email": self.email})

    def choose_password(self, password: str | None = None) -> None:
        password = password or self.password
        self._submit({"password-new": password, "password-confirm": password})

    def open_sign_in(self) -> None:
        self._open("login")

    def submit_sign_in(self) -> None:
        """Completes only if the account is usable."""
        self._submit({"username": self.email, "password": self.password})

    def open_change(self, action: str) -> None:
        """Opens a password or email change, as the app does, and signs in first."""
        self.tokens = {}
        self._open("login", {"kc_action": action})
        self._submit({"username": self.email, "password": self.password})

    def submit_new_email(self, email: str) -> None:
        self._submit({"email": email})
        self.email = email

    def ask_for_password_reset(self) -> None:
        self.tokens = {}
        self._open("login")
        link = re.search(r'href="([^"]*reset-credentials[^"]*)"', self._page)
        assert link, "the page has no link to reset the password"
        self._visit(urllib.parse.urljoin(KEYCLOAK, html.unescape(link.group(1))))
        self._submit({"username": self.email})

    def sign_out(self) -> int:
        """Cancels the refresh token (RFC 7009), as the app does."""
        form = {"client_id": "lifepilot-app", "token": self.tokens["refresh_token"]}
        data = urllib.parse.urlencode(form).encode()
        with urllib.request.urlopen(f"{KEYCLOAK}/revoke", data, timeout=10) as response:
            return response.status

    def follow_link_from_email(self, subject: str) -> None:
        query = urllib.parse.urlencode({"query": f'to:{self.email} subject:"{subject}"'})
        for _ in range(40):
            with urllib.request.urlopen(f"{MAILBOX}/search?{query}", timeout=10) as response:
                messages = json.load(response)["messages"]
            if messages:
                break
            time.sleep(0.5)
        else:
            raise AssertionError(f"no email arrived with the subject {subject}")
        with urllib.request.urlopen(f"{MAILBOX}/message/{messages[0]['ID']}") as response:
            text = json.load(response)["Text"]
        link = re.search(r"http://localhost:8081/\S+", text)
        assert link, "the email has no link"
        self._visit(link.group())

    def refresh(self, token: str) -> int:
        """Returns the HTTP status."""
        return self._token_request({"grant_type": "refresh_token", "refresh_token": token})

    def page_says(self, text: str) -> bool:
        return text.lower() in self._page.lower()

    def _open(self, prompt: str, extra: dict[str, str] | None = None) -> None:
        digest = hashlib.sha256(self._verifier.encode()).digest()
        query = {
            "client_id": "lifepilot-app",
            "redirect_uri": REDIRECT,
            "response_type": "code",
            "scope": "openid",
            "state": "test",
            "prompt": prompt,
            "code_challenge_method": "S256",
            "code_challenge": base64.urlsafe_b64encode(digest).rstrip(b"=").decode(),
        }
        self._visit(f"{KEYCLOAK}/auth?{urllib.parse.urlencode(query | (extra or {}))}")

    def _submit(self, form: dict[str, str]) -> None:
        action = re.search(r'<form[^>]*\saction="([^"]+)"', self._page)
        assert action, "the page has no form"
        self._visit(html.unescape(action.group(1)), urllib.parse.urlencode(form).encode())

    def _visit(self, url: str, data: bytes | None = None) -> None:
        try:
            with self._browser.open(url, data, timeout=20) as response:
                self._page = response.read().decode()
        except AppRedirect as redirect:
            query = urllib.parse.parse_qs(urllib.parse.urlsplit(str(redirect)).query)
            assert "code" in query, f"sign-in failed: {query.get('error')}"
            form = {
                "grant_type": "authorization_code",
                "code": query["code"][0],
                "redirect_uri": REDIRECT,
                "code_verifier": self._verifier,
            }
            assert self._token_request(form) == 200, "the code was refused"
        except urllib.error.HTTPError as error:
            self._page = error.read().decode()

    def _token_request(self, form: dict[str, str]) -> int:
        data = urllib.parse.urlencode(form | {"client_id": "lifepilot-app"}).encode()
        try:
            with urllib.request.urlopen(f"{KEYCLOAK}/token", data, timeout=10) as response:
                self.tokens = json.load(response)
                return response.status
        except urllib.error.HTTPError as error:
            return error.code
