# Security policy

## Supported versions

Apex is in beta. Security fixes are applied to the latest `main` branch and
the most recent beta release. Older beta builds should be updated rather than
patched in place.

| Version | Supported |
| --- | --- |
| `0.1.x` beta | Yes |
| Older / pre-release builds | No |

## Reporting a vulnerability

Please report vulnerabilities privately through
[GitHub Security Advisories](https://github.com/dwip-the-dev/Apex/security/advisories/new)
for this repository. Do **not** open a public issue for a security problem,
and do not post working exploits against third-party websites publicly.

Useful report contents (redact secrets first — this helps us fix it fast):

- Apex version/build number and commit, if known
- Android version and device model
- Tor engine (Direct / Built-in / Orbot), Shields and Block trackers state,
  private-tab state
- Exact steps to reproduce, including the type of URL involved
  (do not include private URLs, credentials, cookies, or tokens)
- Impact: what leaks, executes, bypasses, crashes, or corrupts

## Scope notes

Areas we especially want to hear about: Tor fail-open/DNS leaks, private-tab
data leaking into normal storage or suggestions, Shield filter bypasses that
execute blocked content, permission-prompt confusion, deep-link/intent
validation bypasses, download path traversal or wrong-file deletion, and
stored-XSS through titles/URLs.

This project collects no telemetry and operates no servers in the browsing
path; there is no Apex account system to compromise. Reports about upstream
components (GeckoView, Tor, AndroidX) are still welcome here if Apex's use of
them is the issue — include the component version from the build log.

## Handling secrets

Never commit or paste keystore passwords, API keys, bridge credentials,
cookies, or tokens into issues, PRs, logs, or screenshots. Repository secrets
are listed in [README.md](README.md#ci-secrets-requiredoptional) by name only.
If you believe a secret was exposed in this repo, say so in the advisory
without re-posting the secret itself.
