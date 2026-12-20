# Security

Garble is built to keep messages private, so reports of security problems are
very welcome.

## Reporting a problem

Email **hello@torusapps.com** with "Garble security" in the subject. Please
include the version (Settings › About), what you found and how to reproduce it.
Please don't open a public issue for a security problem until it has been fixed.

## What to look at

- `crypto/` – X25519 key agreement, XChaCha20-Poly1305, the per-message key
  chain, padding and the garble format.
- `security/` – the vault: Argon2id, the security-chip seal, wrong-password
  limits, decoy and wipe PINs.
- `data/` – contacts, groups, chat history and encrypted backups.

Tests with published test vectors are in `app/src/test`.

## Supported versions

Only the latest release gets fixes. Updates are on
https://torusapps.com/garble/ and in the Torus Apps app.
