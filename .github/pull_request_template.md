## Summary

<!-- What does this PR change and why? Link related issues with "Fixes #...". -->

## Type of change

- [ ] Bug fix
- [ ] New feature
- [ ] UI polish
- [ ] Tor / privacy / security hardening
- [ ] Documentation only
- [ ] Build/CI change
- [ ] HTML game or games loader change

## Testing

- [ ] CI build passes (`assembleDebug`)
- [ ] Unit tests pass (`testDebugUnitTest`) or N/A for docs-only
- [ ] Tested on a real Android device (describe device/build below)
- [ ] Tested with Shields on/off, as applicable
- [ ] Tested with Tor on/off, as applicable

Device/build tested:

<!-- e.g. build number, Android version, device model. Write "CI only" if no device test was possible. -->

## Screenshots / recordings

<!-- For UI changes. Redact private URLs, history, cookies, and personal data. -->

## Checklist

- [ ] No passwords, API keys, keystore secrets, tokens, or private data are committed.
- [ ] I used the repository secret names from README (`KEYSTORE_PASSWORD`, `KEY_PASSWORD`, etc.) without printing their values anywhere.
- [ ] User-facing changes are reflected in `apex://docs` and/or README where needed.
- [ ] Third-party code/assets include their license and credit (`THIRD-PARTY.md` where applicable).
- [ ] I did not weaken Tor fail-closed behavior, Shield defaults, private-tab isolation, or permission prompts.
- [ ] HTML games remain offline-only/self-contained and do not load network resources.

## Notes for reviewers

<!-- Anything risky, unfinished, intentionally deferred, or needing device verification. -->
