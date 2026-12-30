# The iPhone app

The same app as on Android: `shared` compiles the Kotlin files of `../android/app/src/main/java` for the iPhone. Nothing in the Android folder
is changed for it, and the Android build does not know this folder.

- What Kotlin on the iPhone does not have (`org.json`, `java.net`, `java.math`, `java.time` ...) is in `shared/src/iosMain/kotlin`, with the
  same package, names and results, only as much as the app uses.
- A file that is about Android itself is listed in `shared/android-only.txt` and written again in `shared/src/iosMain/kotlin`, with the same
  package, functions and parameters, so the rest of the app does not notice.
- `./check.sh` compiles on Linux. The last step, linking and running, needs a Mac with Xcode.

Keys: the private key of a sign-in stays in the Secure Enclave (P-256, asks for Face ID or the code). Everything else that is secret is
sealed with a key from there. No secret in UserDefaults, no secret in a log, nothing readable while the phone is locked.

## Build it yourself

You need a Mac with Xcode, a Java 21 (JAVA_HOME, or in `~/jdk`), and an Apple account; a free one is enough.

1. Put your team and a name of your own into `app/Account.xcconfig`.
2. Open `Tetnic.xcodeproj`, connect the iPhone, choose it at the top and press Run. The first time takes longer: the shared code is compiled.
3. On the iPhone: Settings > General > VPN & Device Management > trust your own account.

With a free account the app runs for 7 days; then press Run again. The data on the phone stays.

## Updating

New versions come about once a week. The app does not update itself unless it came from the App Store or TestFlight, and it is in neither yet.

Before the first update, once: write down your 24 words, if you have a wallet in the app. They are the only way back when something goes wrong.

**You built it yourself, on a Mac**

1. `git pull` in the folder of the app. Your own values in `ios/app/Account.xcconfig` stay: our updates do not touch that file.
2. Open `Tetnic.xcodeproj`, connect the iPhone and press Run.

**You installed the finished file, `Tetnic.ipa`, without a Mac**

1. Download the new `Tetnic.ipa` from the release page and compare its SHA-256 with the one printed there (Linux: `sha256sum Tetnic.ipa`,
   Windows: `certutil -hashfile Tetnic.ipa SHA256`).
2. Connect the iPhone and install it with the same tool as the first time.

**Three rules, so that your keys stay**

- Install the new version OVER the old one. Never delete the app first: that deletes its keys and wallets.
- Use the same Apple account and the same app name (bundle identifier) every time. With another one the iPhone makes a second, empty app.
- An update is also the weekly renewal: with a free Apple account the app stops opening after 7 days until it is installed again. The data waits.

If it does not open after an update: Settings > General > VPN & Device Management, trust the account again. Do not delete the app; ask first.
