-- The account notice from the M1 spec. It is a draft: square brackets mark missing details.
-- Before the pilot, add the reviewed text as number 2 in a new migration. Never edit this one.
INSERT INTO notices (purpose, number, language, title, body, sha256, needs_new_consent)
SELECT 'account', 1, 'en', 'Your LifePilot AI account', body, encode(sha256(convert_to(body, 'UTF8')), 'hex'), true
FROM (VALUES ($notice$To create and protect your account, [business name] uses:

- your email address, to sign you in and contact you about your account
- your password, stored only in a scrambled form that cannot be read back
- sign-in times, IP address and device type, to protect your account
- a record of your privacy choices and account activity
- your confirmation that you are 18 or over

We don't sell this data or use it for advertising. These companies process it for us: [hosting provider], [email provider].

You can see, download or correct your data, or delete your account, at any time in the app. After deletion, we keep a locked copy of your email address, privacy choices, and account and sign-in activity for one year [reason, to be confirmed by the lawyer]. Then we erase it.

Questions or complaints: [name], [email]. We reply within 90 days. If you are not satisfied, you can complain to the Data Protection Board of India.

We ask separately before using any health, fitness or AI features.$notice$)) AS text (body);
