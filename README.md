# Graveto Calc

Fast multi-currency calculator with expense logging for Android. Made for
travellers: type an amount in any currency, see the conversion instantly,
and save the expense in one tap.

Calculadora rápida multi-moeda com registo de despesas para Android. Feita
para viajantes: escreve um valor em qualquer moeda, vê a conversão na hora
e guarda a despesa com um toque.

Built by **Almas Dev Studio** · Feita pela **Almas Dev Studio**.

## Features · Funcionalidades

- Calculator keypad with live currency conversion (USD, EUR, GBP, JPY, CNY
  and more)
- One-tap expense saving with categories and profiles
- History with daily summaries and swipe to delete
- CSV/TSV export and JSON backup/restore
- Floating "Quick Add" window over other apps
- Market mode: common phrases in the local language with Portuguese meaning
- Offline, no accounts, no ads, no tracking
- English and Portuguese (Portugal)

- Teclado de calculadora com conversão de moeda ao vivo (USD, EUR, GBP,
  JPY, CNY e mais)
- Guardar a despesa com um toque, com categorias e perfis
- Histórico com resumos diários e deslizar para apagar
- Exportação CSV/TSV e cópia de segurança/restauro em JSON
- Janela flutuante «Quick Add» por cima de outras apps
- Modo Mercado: frases comuns na língua local com o significado em português
- Offline, sem contas, sem anúncios, sem rastreamento
- Inglês e português (Portugal)

## Tech · Tecnologia

- Kotlin + Java, UI in Views built in code (no Jetpack Compose)
- Plain SQLite (`SQLiteOpenHelper`), no Room
- minSdk 24, compileSdk/targetSdk 34

- Kotlin + Java, UI em Views construídas em código (sem Jetpack Compose)
- SQLite direto (`SQLiteOpenHelper`), sem Room
- minSdk 24, compileSdk/targetSdk 34

## Build · Compilar

Requires JDK 17 and the Android SDK · Precisa de JDK 17 e do Android SDK.

```
gradle assembleDebug
```

This project uses a fixed debug signing key that is **not** in the repo, so
the build fails with a clear message if `debug.keystore` is missing from the
project root. To build your own copy, generate one and add a
`keystore.properties` (see `keystore.properties.example`):

Este projeto usa uma chave debug de assinatura fixa que **não** está no
repo, por isso o build falha com uma mensagem clara se faltar o
`debug.keystore` na raiz do projeto. Para compilar a tua cópia, gera uma e
adiciona um `keystore.properties` (vê `keystore.properties.example`):

```
keytool -genkeypair -v -keystore debug.keystore -alias graveto-debug \
  -keyalg RSA -keysize 2048 -validity 10000
```

Run the unit tests with `gradle testDebugUnitTest`.
Corre os testes unitários com `gradle testDebugUnitTest`.

## Contributing · Contribuir

Contributions are welcome as pull requests; every PR is reviewed and
approved by the author before merging. See [CONTRIBUTING.md](CONTRIBUTING.md).

Os contributos são bem-vindos por pull request; cada PR é revisto e
aprovado pelo autor antes de entrar. Vê [CONTRIBUTING.md](CONTRIBUTING.md).

## License · Licença

MIT — you may copy and use this code as long as you keep the
**Almas Dev Studio** credit. See [LICENSE](LICENSE).

MIT — podes copiar e usar este código desde que mantenhas o crédito
**Almas Dev Studio**. Vê [LICENSE](LICENSE).
