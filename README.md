<p align="center"><img src="screens/garble-icon.svg" width="96" height="96" alt="Garble icon"></p>

<h1 align="center">Garble</h1>

<p align="center"><b>Private messages through any app, readable only by the phones you've paired.</b><br>A free, open-source Android app. No adverts, no tracking, no internet access.</p>

<p align="center"><a href="https://torusapps.com/garble/"><b>Download Garble APK</b></a> &nbsp;·&nbsp; <a href="https://torusapps.com/apps/">All Torus apps</a> &nbsp;·&nbsp; <a href="https://torusapps.com/garble/privacy/">Privacy policy</a></p>

<p align="center"><img src="screens/garble-1.webp" width="220" alt="Garble screen 1"> <img src="screens/garble-2.webp" width="220" alt="Garble screen 2"> <img src="screens/garble-3.webp" width="220" alt="Garble screen 3"></p>

## About Garble

Garble turns your message into garble that only the people you have paired with can read. Send it by WhatsApp, email, text or any social app: everyone else, including the app that carried it, sees nonsense. You pair once, in person, by scanning each other's QR codes, so the keys only ever exist on your two phones.

### Encryption

- **Proven building blocks:** X25519 key agreement when you pair, and XChaCha20-Poly1305 for every message.
- **A fresh key for every message:** old keys are thrown away, so a key taken from a phone later can't open earlier messages.
- **Garble gives nothing away:** no name, number or label inside it, and messages are padded so their length doesn't show.
- **Code or words:** garble can look like a code, or like a list of ordinary words.

### Pairing and contacts

- **Paired face to face:** both phones scan each other's QR codes, so nobody in between can swap the keys.
- **Six safety words:** both phones show the same six words when the pairing is genuine.
- **Groups:** one shared key for family or a team, joined with a code.
- **Practice contact:** try Garble on your own first.

### Messages and files

- **Chats:** the messages you've sent and opened, kept encrypted, or turn history off per contact.
- **Self-destruct and read once:** optional timers for messages that shouldn't linger.
- **Files up to 100 MB:** turn any file into a .garble file and send it however you like.
- **Works from any app:** select text and tap Garble in the menu, share to Garble, or use the quick settings tile.
- **Eleven languages:** English, French, Spanish, German, Italian, Portuguese (Brazil), Russian, Turkish, Hindi, Indonesian and Simplified Chinese. It follows your phone, or pick one in Settings, under Appearance.

### Security on the phone

- **Master password with Argon2id**, tied to your phone's security chip, with growing waits after wrong tries.
- **Fingerprint unlock** (Android 11 and later), **auto-lock**, and **decoy and wipe PINs**.
- **Clipboard clearing** after 30 seconds, **screenshot blocking**, and **encrypted backups**.

## Open source

Garble's full source code is here, so anyone can check how it keeps messages private. It is licensed under the GNU General Public License v3.0 only, with additional terms under section 7 (see [LICENSE](LICENSE) and [NOTICE](NOTICE)):

- Every copy or modified version must keep the credit "Based on Garble by Jonathan Jackson – torusapps.com" visible in its About screen.
- Modified versions must be marked as changed and use a different name and icon.

Found a security problem? See [SECURITY.md](SECURITY.md).

### Building it

1. Install JDK 17 or 21 and the Android SDK (platform 36, build-tools 35.0.0).
2. Create `local.properties` with `sdk.dir=/path/to/Android/sdk`.
3. Run `./gradlew testDebugUnitTest` for the tests (including published test vectors for X25519 and XChaCha20-Poly1305), and `./gradlew assembleDebug` to build.

Release APKs are signed with Jonathan Jackson's key (certificate SHA-256 `95:D0:04:FC:97:EA:FF:C6:5B:A9:D5:1F:2B:59:8B:A8:5F:EC:FC:07:E0:B4:0F:BD:A1:95:B7:62:8D:6A:1C:73`), so only official builds install over the official app.

## Download the Garble APK

- **Official download:** [torusapps.com/garble](https://torusapps.com/garble/), with the app's screens, release notes and privacy X-ray.
- **From GitHub:** the APK is attached to each release on the [Releases page](https://github.com/CustomGPTer/garble/releases).
- **Needs:** Android 10 or later. **Works on:** phones, tablets, foldables.
- **Updates:** the free [Torus Apps](https://torusapps.com/torusapps/) app installs every Torus app and keeps them up to date.

## Privacy

| Adverts | Trackers | Internet access | Source code |
| :---: | :---: | :---: | :---: |
| None | None | No | Open (GPL-3.0) |

Full details: [privacy policy](https://torusapps.com/garble/privacy/) and [terms of use](https://torusapps.com/garble/terms/).

---

Garble is developed by Jonathan Jackson and is one of the free Android apps at [Torus Apps](https://torusapps.com/), all with no adverts and no tracking. Questions: [hello@torusapps.com](mailto:hello@torusapps.com).

If it's useful to you, you can [buy me a coffee](https://torusapps.com/coffee?from=github). Even one helps, and nothing is ever locked.
