<div align="center">
  <h1>🧮 Graveto Calc</h1>
  <p><strong>Multi-currency calculator with one-tap expense logging — Graveto's little sister.</strong></p>
  <p>On Google Play: <strong>Graveto Calc: Travel Expenses</strong></p>
  <p>🌐 <a href="README.pt.md">Ler em Português</a></p>

  <p>
    <img src="https://img.shields.io/badge/status-closed%20testing-blue" alt="Status" />
    <img src="https://img.shields.io/badge/version-v0.9.0--beta.1-green" alt="Version" />
    <img src="https://img.shields.io/badge/platform-Android-green" alt="Platform" />
  </p>

  <p><a href="#-key-features">✨ Features</a> · <a href="#-install-graveto-calc-google-play-closed-testing">📥 Install on Google Play</a> · <a href="#️-gallery">🖼️ Gallery</a> · <a href="#️-roadmap-next-steps">🗺️ Roadmap</a> · <a href="#-feedback-and-bugs">💬 Feedback</a></p>

  <img src="docs/images/feature-graphic.jpg" alt="Graveto Calc — multi-currency calculator with travel expense logging" width="100%" />
</div>

---

## 📲 Install Graveto Calc (Google Play closed testing)

Use the **same Google account** for all three steps, the one signed in to the Google Play Store on your Android phone.

1. [Open the tester group page](https://groups.google.com/g/almasdevstudio-testers/about), sign in, and click **Join group**.
2. [Open the test opt-in page](https://play.google.com/apps/testing/pt.graveto.calc) and tap **Become a tester**.
3. [Install Graveto Calc from Google Play](https://play.google.com/store/apps/details?id=pt.graveto.calc).

> [!NOTE]
> If Google Play says the app is unavailable, make sure you are signed in with the exact same Google account in your browser and in the Play Store, then wait a few minutes and try step 3 again.


---

## ℹ️ About the Project
Fast multi-currency calculator with expense logging for Android, made for travellers. An Almas Dev Studio project by Paulo Almas.
* **Project start:** 5 November 2026
* **Last update:** 9 December 2026 (v0.9.0-beta.1)
* **Platforms:** Android

---

## ✨ Key Features
* **Live converter:** calculator keypad with live currency conversion (USD, EUR, GBP, JPY, CNY, LAK and more).
* **One-tap expenses:** save with categories and profiles; history with daily summaries and swipe to delete.
* **Floating window:** "Quick Add" over other apps.
* **Market mode:** common phrases in the local language with Portuguese meaning.
* **Export:** CSV/TSV, JSON backup and direct export to Money Manager.
* **Languages:** English and Portuguese (PT).

---

## 🖼️ Gallery

| Market mode | History | Market phrases |
| :---: | :---: | :---: |
| <img src="docs/screenshot.jpg" width="200" alt="Market mode with phrases in the local language" /> | <img src="docs/gallery-history.jpg" width="200" alt="Expense history with daily summaries" /> | <img src="docs/gallery-phrases.jpg" width="200" alt="Market phrase list with Portuguese meaning" /> |
| Quick Add (floating) | Currencies | Side menu |
| <img src="docs/images/quick-add.jpg" width="200" alt="Floating Quick Add window over another app" /> | <img src="docs/images/currencies.jpg" width="200" alt="Currency selection screen" /> | <img src="docs/images/drawer.jpg" width="200" alt="App side menu" /> |
| Rates chart | Today's history | New category |
| <img src="docs/images/rates-chart.jpg" width="200" alt="Exchange-rate evolution chart" /> | <img src="docs/images/history.jpg" width="200" alt="Today's expense history" /> | <img src="docs/images/new-category.jpg" width="200" alt="Creating a new expense category" /> |

---

## 📋 Requirements and permissions
* **Floating window (Quick Add):** only if you use it, the app asks for the "Appear on top of other apps" permission. Without it, Quick Add stays off and everything else works the same.
* **Internet:** optional. Used only to update exchange rates (ER-API and Frankfurter) and, if you choose, to open phrases in Google Translate.
* **Everything else works offline:** calculator, expense logging, history and export.

---

## 🔒 Privacy

No ads, no account required, and no built-in tracking. The app stores your expense records on your device.

**Offline exchange rates:** when online, the app updates rates (ER-API and Frankfurter). Without internet — for example, while travelling — it uses the latest rates stored on your phone; you can refresh them once you're back online.

If you choose to open Google Translate, the selected phrase is passed to it. You can export or share your data, and Android system backups may include app data, depending on your settings.

---

## 💬 Feedback and bugs
Suggestions, new ideas and problems found during testing: leave a message in the [Almas Dev Studio tester group](https://groups.google.com/g/almasdevstudio-testers/about) (the same group used for installation). Every idea is logged in [IDEIAS.md](IDEIAS.md) and nothing is built without Paulo's order.

---

## 🛠️ Technologies Used
* **Language:** Native Android
* **Build:** Android Studio / Gradle

---

## 🗺️ Roadmap (Next Steps)

**🟢 Available**

- [x] Live multi-currency converter
- [x] Expense logging with categories, profiles and history
- [x] "Quick Add" floating window
- [x] CSV/TSV and Money Manager export

**🟡 Planned (to be wired in)**

- [ ] Vector icons in every category (the icons already exist in the code; they still need to be linked to all categories)
- [ ] Success animation when saving an expense
- [ ] Quick Add floating bubble (the bubble already exists in the code; the behaviour needs finishing)
- [ ] Map the remaining Money Manager categories

**🔴 Future idea**

- [ ] Expense records move into Graveto
- [ ] More languages in market mode
- [ ] Quick Add shortcuts/widgets
- [ ] Filters and search in history
- [ ] Easier import and backup

Every saved idea, with source and date, lives in [IDEIAS.md](IDEIAS.md). Nothing is built without Paulo's order.

---

## 📝 Latest Updates (Changelog)
* **09 Dec 2026 (v0.9.0-beta.1, current)**

<details>
<summary>See older updates</summary>

* **07 Dec 2026 (v0.1.62–0.1.63):** inactive-currency warning on Money Manager export
* **09–14 Nov 2026 (v0.1.48–0.1.49):** profiles and subcategories, sliding category bar, floating window
* **05 Nov 2026 (v0.1.0):** first build

See the [archive of older release notes and the 0.1.25 organisation note](docs/changelogs/).

</details>

The summary above covers the main milestones; the full history is in [CHANGELOG.md](CHANGELOG.md) and the work plan in [ROADMAP.md](ROADMAP.md).

---

## 🙌 Credits
Initial skeleton generated by Claude on 5 November 2026; developed on PC with OpenCode.

---
Project by Paulo Almas — Almas Dev Studio (Father & Son Indie Dev Studio) · Open-source (MIT) · [CHANGELOG.md](CHANGELOG.md) · [ROADMAP.md](ROADMAP.md) · [IDEIAS.md](IDEIAS.md)

<p align="center"><img src="docs/images/almas-dev-studio-logo.png" alt="Almas Dev Studio" width="230" /></p>
