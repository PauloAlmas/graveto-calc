# AGENTS.md — Graveto Calc

Regras permanentes. Aplicam-se a todo o trabalho neste repositório.

## 1. Estilo
- Responder sempre em Português de Portugal: direto, curto, sem rodeios.
- No chat: emojis e separadores/caixas ASCII simples são bem-vindos (leve e legível).
- Nunca meter emojis nem arte ASCII dentro de código Kotlin nem em nomes de ficheiros.

## 2. Projeto
**Graveto Calc** — app Android de calculadora/conversor de moedas com registo de despesas, perfis, categorias, histórico, exportação CSV e janela flutuante («Quick Add»). Kotlin + algum Java; UI em Views construídas em código (sem Jetpack Compose).
Pacote `pt.graveto.calc`, módulo `:app`. Versão atual `0.1.51` / `versionCode 82` (compileSdk/targetSdk 34, minSdk 24).
Dados: SQLite direto (`SQLiteOpenHelper`, base `graveto.db`, esquema v7) + `SharedPreferences` (sem Room).
Pasta no PC: `C:\Dev\GravetoCalc`.

Ficheiros principais: `app/src/main/java/pt/graveto/calc/MainActivity.kt`, `CalculatorScreen.kt`, `KeypadComponent.kt`, `DatabaseModule.kt`, `CsvExport.kt`, `app/build.gradle.kts` (fonte da verdade da versão), `VERSAO.txt`, `CHANGELOG-0.1.51.txt`.

Ambiente e compilação:
- Requisitos: JDK 17 e Android SDK (API 34).
- Existe `gradlew` / `gradlew.bat` na raiz, fixado em Gradle 8.11.1 (`gradle/wrapper/gradle-wrapper.properties`); usar `.\gradlew.bat`.
- Identificar a framework na raiz antes de compilar e usar o comando correspondente:
  - Neste projeto a raiz tem `build.gradle.kts`/`settings.gradle.kts` → Android Gradle; usar o comando Gradle abaixo.
  - Se existir `flet` em `requirements.txt`/`pyproject.toml`: `flet build apk`.
  - Se existir `[tool.briefcase]` em `pyproject.toml`: `briefcase create android && briefcase build android && briefcase package android -p apk`.
  - Se existir `buildozer.spec`: `wsl buildozer android debug` (Buildozer não corre nativamente no Windows).
- **NUNCA** alterar o código-fonte durante o processo de build/compilação; para inspecionar falhas da app, usar `adb logcat` filtrado para erros, sem tocar no código.
- Tarefas comuns: `.\gradlew.bat assembleDebug`, `.\gradlew.bat assembleRelease`.
- Testes (JUnit + Robolectric, em `app/src/test/java/pt/graveto/calc/`): `.\gradlew.bat --no-daemon testDebugUnitTest`.
- Emulador Android neste PC: MuMu Player 12.
- ADB local (confirmar a porta no PC): `adb connect 127.0.0.1:16384` (alternativa: `7555`).
- Instalar o `.apk` gerado (normalmente em `build/apk/`, `dist/` ou `bin/`) diretamente no MuMu Player 12: `adb install -r <caminho-do-apk>`.

## 3. Dependências
- Proibido acrescentar dependências além das já existentes no projeto.
- Não afirmar tamanhos de APK/AAB ou de dependências sem medir.
- Nunca gerar APK/AAB de release sem pedido explícito.

## 4. Segurança do código
- Manter intactas as migrações da base de dados (esquema v5, aditivas e não destrutivas).
- Manter intactos os ids de ícones `R.drawable.ic_cat_*`: a base guarda esses ids, não apagar nem renomear.
- Manter intacto o formato CSV de exportação (cabeçalho exato, separador `;`, decimais com vírgula, UTF-8 sem BOM).
- Manter alinhados `values/strings.xml` (EN) e `values-pt/strings.xml` (PT); nunca deixar um `%` solto num texto.
- Nunca retirar proteções para os testes passarem.

## 5. Testes isolados
- Redirecionar sempre os dados de teste para uma pasta temporária vazia.
- Usar apenas ficheiros e nomes sintéticos.
  Nunca segredos, área de transferência real, rede ou contas reais.

## 6. Git seguro
- Branch principal de base: `main` (commit `a1bc160`, 0.1.51/vc82; mais o commit `e0fc87c` do wrapper Gradle 8.11.1).
- Trabalhar a partir da branch principal ou numa branch de tarefa (`fix/...`, `feat/...`).
  Nunca direto na principal.
- Nunca correr `git pull` sem pedido. `git fetch` só se necessário e avisando.
- Antes de editar: `git status`. Nunca `git add` cego.
  Outro ficheiro sujo inesperado ou erro: parar e explicar em linguagem simples.
- Nunca `git reset --hard`, `git checkout --` destrutivo, nem apagar branches sem confirmação.
- Push e merge para a principal só com "sim" explícito.

## 7. Modos rápidos
- `/visual` — só layout Views / UI.
- `/codigo` — só lógica Kotlin / APIs Android.
- `/pc` — PowerShell fora da pasta do código; listar antes de mover/apagar; preferir Reciclagem.
- `@reviewer` — texto (não ficheiro): invocar o subagente `reviewer` (read-only)
  para revisar o diff atual: bugs, regressões visuais e proteções.

## 8. Entrega
- Alterar o mínimo pedido; não criar funcionalidades não pedidas.
- Terminar com um resumo visual curto: ficheiros alterados, o que foi testado
  (e o que não foi), resultados reais.

## 9. Fluxo Vibe Coding (decidir antes de codar)
- Pedido novo de funcionalidade, ecrã ou alteração visual **sem detalhes suficientes**: não escrever código nem alterar ficheiros primeiro.
- Usar obrigatoriamente a ferramenta `question` com 3 a 4 opções curtas e diretas.
- As opções devem cobrir decisões práticas:
  - direção visual/UI (minimalista, moderna, cores, densidade);
  - complexidade (protótipo rápido com dados falsos vs. implementação real);
  - arquitetura/bibliotecas (sempre dentro das dependências já existentes no projeto).
- A última opção é sempre **"Surpreende-me (escolhe a melhor abordagem)"**.
- Mesmo comportamento em bugs complexos ou refatorações: apresentar abordagens possíveis com `question` antes de mexer em ficheiros.
- Exceção: pedido já específico (ficheiro, comportamento e resultado claros) ou correção trivial — avançar sem perguntar.
