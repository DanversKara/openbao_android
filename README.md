# BaoLock — pocket control for your OpenBao server

A simple Android app (Android 9+) for a self-hosted OpenBao reached by LAN IP or VPN.

- **Setup:** server IP → unseal keys + root token (checked against the server) → a 6, 9 or 12 digit PIN
- **Secrets tab:** browse every KV engine, its folders and its secrets. Values stay hidden until you tap Show, and Copy clears the clipboard after 30 s
- **Big red SEAL button** on every screen, one confirm, then `PUT /v1/sys/seal`
- **Access tab:** every active token (name, policies, login path, created, TTL, metadata), revoke button, login methods, audit devices
- **Server tab:** seal status, *Unseal with stored keys*, open `/ui/vault/settings/seal` in the browser, lock, erase
- **3 wrong PINs:** the hardware key is destroyed, all files are deleted and the uninstall prompt opens (most people are click happy and will click uninstall without thinking)

## Build the APK (no PC tools needed)

1. Put this folder in a GitHub repo (it can be private) and push to `main`.
2. Go to **Actions → Build BaoLock APK**. It runs automatically, or click *Run workflow*.
3. Download the **BaoLock-apk** artifact, unzip it, copy `app-release.apk` to the phone and install it (allow "install unknown apps").

**Updating later:** each build without secrets uses a new signing key, so you would have to uninstall first.
To update in place, create a keystore once and add two repo secrets:

```bash
keytool -genkeypair -keystore baolock.jks -alias baolock -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=BaoLock"
base64 -w0 baolock.jks   # → secret BAOLOCK_KEYSTORE_B64
# the password you typed  → secret BAOLOCK_KS_PASS (use the same one for the key)
```

Android Studio also works: open the folder and run the `release` build.

## How the keys are protected

| Layer | What it does |
|---|---|
| **Argon2id(PIN)** 64 MiB, 3 passes → AES-256-GCM | Inner encryption. The PIN is never stored, not even as a hash |
| **Android Keystore AES-256-GCM** (StrongBox chip if the phone has one, else the TEE), non-exportable, unlocked-device-only | Outer encryption. The key can't be copied off the chip, so a copied data folder can't be attacked on a PC |
| Failure counter written *before* each try | Killing the app mid-check still counts as an attempt |
| Wipe = delete hardware key first | Cryptographic erase: leftover bytes become permanently useless |
| `allowBackup=false` + extraction rules | Nothing goes to Google backup or phone-to-phone transfer |
| Non-debuggable release | `adb run-as` / `adb backup` get nothing |
| `FLAG_SECURE` | No screenshots or recordings, blank thumbnail in Recent apps |
| Auto-lock | Secrets are dropped from memory the moment the app leaves the screen |

The Server tab shows which hardware protects your key on your phone.

**Honest limits**
- **A 6-digit PIN is the weak point.** Someone with a rooted phone and lots of time could use the chip to try PINs on the device. With Argon2 that takes days for 6 digits and is hopeless for 12. **Use 12.**
- No app can protect secrets on a phone that is already compromised (malware with root, or a modified OS) while you are unlocked and using it.
- Android does not let a normal app uninstall itself silently. BaoLock erases everything first, then shows the system uninstall prompt. Even if nobody taps OK, nothing is left.
- Keeping **all** unseal keys with the root token in one place removes Shamir's "no single person/device can unseal" protection. That's your call for a home lab. Revoking the root token, using a lower-privilege admin token and keeping keys elsewhere is safer.

## About "who is connected"

OpenBao keeps no live connection table. The closest things are:
- **Tokens:** every login, app or service holding access. This is what the Access tab shows, and you can revoke any of them.
- **IP address, user-agent, which secret was read:** only written by an **audit device** to its log on the server. Enable one with
  `bao audit enable file file_path=/openbao/logs/audit.log`, then read that file on the server.

## Network

Plain `http://` to your IP works (cleartext is allowed). Self-signed HTTPS works too if you install your CA certificate on the phone.
