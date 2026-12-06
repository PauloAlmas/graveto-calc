# AGENTS.md - Graveto Calc

Regras permanentes. Aplicam-se a todo o trabalho neste repositório.

## 1. Estilo
- Responder sempre em Português de Portugal: direto, curto, sem rodeios.
- No chat: emojis e separadores/caixas ASCII simples sǜo bem-vindos (leve e legǜvel).
- Nunca meter emojis nem arte ASCII dentro de cǦdigo Kotlin nem em nomes de ficheiros.

## 2. Projeto
**Graveto Calc** - app Android de calculadora/conversor de moedas com registo de despesas, perfis, categorias, histǦrico, exportaǦo CSV e janela flutuante (ǦQuick AddǦ). Kotlin + algum Java; UI em Views construídas em cǦdigo (sem Jetpack Compose).
Pacote `pt.graveto.calc`, mǦdulo `:app`. Versǜo atual `0.1.51` / `versionCode 82` (compileSdk/targetSdk 34, minSdk 24).
Dados: SQLite direto (`SQLiteOpenHelper`, base `graveto.db`, esquema v7) + `SharedPreferences` (sem Room).
Pasta no PC: `C:\Dev\GravetoCalc`.

Ficheiros principais: `app/src/main/java/pt/graveto/calc/MainActivity.kt`, `CalculatorScreen.kt`, `KeypadComponent.kt`, `DatabaseModule.kt`, `CsvExport.kt`, `app/build.gradle.kts` (fonte da verdade da versǜo), `VERSAO.txt`, `CHANGELOG-0.1.51.txt`.

Ambiente e compilaǦǦo:
- Requisitos: JDK 17 e Android SDK (API 34).
- Existe `gradlew` / `gradlew.bat` na raiz, fixado em Gradle 8.11.1 (`gradle/wrapper/gradle-wrapper.properties`); usar `.\gradlew.bat`.
- Identificar a framework na raiz antes de compilar e usar o comando correspondente:
  - Neste projeto a raiz tem `build.gradle.kts`/`settings.gradle.kts` -' Android Gradle; usar o comando Gradle abaixo.
  - Se existir `flet` em `requirements.txt`/`pyproject.toml`: `flet build apk`.
  - Se existir `[tool.briefcase]` em `pyproject.toml`: `briefcase create android && briefcase build android && briefcase package android -p apk`.
  - Se existir `buildozer.spec`: `wsl buildozer android debug` (Buildozer nǜo corre nativamente no Windows).
- **NUNCA** alterar o cǦdigo-fonte durante o processo de build/compilaǦǦo; para inspecionar falhas da app, usar `adb logcat` filtrado para erros, sem tocar no cǦdigo.
- Tarefas comuns: `.\gradlew.bat assembleDebug`, `.\gradlew.bat assembleRelease`.
- Testes (JUnit + Robolectric, em `app/src/test/java/pt/graveto/calc/`): `.\gradlew.bat --no-daemon testDebugUnitTest`.
- Emulador Android neste PC: MuMu Player 12.
- ADB local (confirmar a porta no PC): `adb connect 127.0.0.1:16384` (alternativa: `7555`).
- Instalar o `.apk` gerado (normalmente em `build/apk/`, `dist/` ou `bin/`) diretamente no MuMu Player 12: `adb install -r <caminho-do-apk>`.

## 3. DependǦncias
- Proibido acrescentar dependǦncias alǸm das jǭ existentes no projeto.
- Nǜo afirmar tamanhos de APK/AAB ou de dependǦncias sem medir.
- Nunca gerar APK/AAB de release sem pedido explǦcito.

## 4. SeguranǦa do cǦdigo
- Manter intactas as migrações da base de dados (esquema v7, aditivas e nǜo destrutivas).
- Manter intacto o formato CSV de exportaçǜo validado no Money Manager (TAB, UTF-16 LE com BOM, CRLF, decimais com ponto).
- Manter intactos os ícones `R.drawable.ic_cat_*`: a base guarda esses ids, nǜo apagar nem renomear.
- Manter alinhados `values/strings.xml` (EN) e `values-pt/strings.xml` (PT); nunca deixar um `%` solto em texto.
- Nunca retirar proteçǜes para os testes passarem.

## 5. Testes isolados
- Redirecionar sempre os dados de teste para uma pasta temporǦria vazia.
- Usar apenas ficheiros e nomes sintǜticos.
  Nunca segredos, Ǧrea de transferǦncia real, rede ou contas reais.

## 6. Git seguro
- Branch principal de base: `main` (commit `a1bc160`, 0.1.51/vc82; mais o commit `e0fc87c` do wrapper Gradle 8.11.1).
- Trabalhar a partir da branch principal ou numa branch de tarefa (`fix/...`, `feat/...`).
  Nunca direto na principal.
- Nunca correr `git pull` sem pedido. `git fetch` sǜ se necessǦrio e avisando.
- Antes de editar: `git status`. Nunca `git add` cego.
  Outro ficheiro sujo inesperado ou erro: parar e explicar em linguagem simples.
- Nunca `git reset --hard`, `git checkout --` destrutivo, nem apagar branches sem confirmaçǜo.
- Push e merge para a principal sǜ com "sim" explǜito.

## 7. Modos rǦpidos
- `/visual` -' sǜ layout Views / UI.
- `/codigo` -' sǜ lǦgica Kotlin / APIs Android.
- `/pc` -' PowerShell fora da pasta do cǦdigo; listar antes de mover/apagar; preferir Reciclagem.
- `@reviewer` -' texto (nǜo ficheiro): invocar o subagente `reviewer` (read-only)
  para revisar o diff atual: bugs, regressǝs visuais e proteçǜes.

## 8. Entrega
- Alterar o mǜnimo pedido; nǜo criar funcionalidades nǜo pedidas.
- Terminar com um resumo visual curto: ficheiros alterados, o que foi testado
  (e o que nǜo foi), resultados reais.

## 9. Fluxo Vibe Coding (decidir antes de codar)
- Pedido novo de funcionalidade, ecrǦ ou alteraǦǦo visual **sem detalhes suficientes**: nǜo escrever cǦdigo nem alterar ficheiros primeiro.
- Usar obrigatoriamente a ferramenta `question` com 3 a 4 opçþes curtas e diretas.
- As opçþes devem cobrir decisþes prǦticas:
  - direçþo visual/UI (minimalista, moderna, cores, densidade);
  - complexidade (protǦtipo rǦpido com dados falsos vs. implementaçþo real);
  - arquitetura/bibliotecas (sempre dentro das dependǦncias jǭ existentes no projeto).
- A ǧltima opçþo Ǹ sempre **"Surpreende-me (escolhe a melhor abordagem)"**.
- Mesmo comportamento em bugs complexos ou refatoraǦes: apresentar abordagens possiveis com `question` antes de mexer em ficheiros.
- Exceçþo: pedido jǜ especǥfico (ficheiro, comportamento e resultado claros) ou correçþo trivial -' avançar sem perguntar.
- **Exceção explícita**: quando o utilizador pedir teste/depuraçþo autónoma ou usar o perfil 🎮 Dev Jogos & Apps, corrigir diretamente bugs e falhas de testes sem parar para perguntar.