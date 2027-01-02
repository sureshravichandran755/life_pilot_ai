# Keycloak for local development

`lifepilot-realm.json` is imported when the realm does not exist yet. Later changes to the file have no effect on an existing realm. To apply them, change the realm in the admin console at http://localhost:8081 too, or recreate your local data.

It has two clients:

| Client | Used by | Can |
|---|---|---|
| `lifepilot-app` | Mobile app | Sign users in, with PKCE and no secret |
| `lifepilot-core` | Core | Manage users and read sign-in events, with a secret |

`themes/lifepilot` gives the sign-in pages and emails our colours and wording. It changes only styles and texts, so Keycloak updates stay easy. Changes to it show after reloading the page.

If your realm is older than M2, set these in the admin console, or recreate your local data: under **Realm settings > Themes**, the login and email theme `lifepilot`; under **Authentication > Required actions**, switch on **Update Email**.

Do not use this setup in production. It runs in development mode without HTTPS.

`common-passwords.txt` lists passwords that users may not choose. It holds the 10,000 most common ones with at least 12 characters from [SecLists](https://github.com/danielmiessler/SecLists), which is under this licence:

> MIT License
>
> Copyright (c) 2018 Daniel Miessler
>
> Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions:
>
> The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.
>
> THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
