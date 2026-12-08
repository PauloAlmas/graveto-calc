# Graveto Calc

Fast multi-currency calculator with expense logging for Android. Made for
travellers: type an amount in any currency, see the conversion instantly,
and save the expense in one tap.

Built by **Almas Dev Studio**.

## Features

- Calculator keypad with live currency conversion (USD, EUR, GBP, JPY, CNY
  and more)
- One-tap expense saving with categories and profiles
- History with daily summaries and swipe to delete
- CSV/TSV export and JSON backup/restore
- Floating "Quick Add" window over other apps
- Market mode: common phrases in the local language with Portuguese meaning
- Offline, no accounts, no ads, no tracking
- English and Portuguese (Portugal)

## Tech

- Kotlin + Java, UI in Views built in code (no Jetpack Compose)
- Plain SQLite (`SQLiteOpenHelper`), no Room
- minSdk 24, compileSdk/targetSdk 34

## Build

Requires JDK 17 and the Android SDK.

```
gradle assembleDebug
```

This project uses a fixed debug signing key that is **not** in the repo, so
the build fails with a clear message if `debug.keystore` is missing from the
project root. To build your own copy, generate one and add a
`keystore.properties` (see `keystore.properties.example`):

```
keytool -genkeypair -v -keystore debug.keystore -alias graveto-debug \
  -keyalg RSA -keysize 2048 -validity 10000
```

Run the unit tests with `gradle testDebugUnitTest`.

## Contributing

Contributions are welcome as pull requests; every PR is reviewed and
approved by the author before merging. See [CONTRIBUTING.md](CONTRIBUTING.md).

## License

MIT — you may copy and use this code as long as you keep the
**Almas Dev Studio** credit. See [LICENSE](LICENSE).
