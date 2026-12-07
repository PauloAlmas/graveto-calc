# AGENTS.md — Graveto Calc

Regras permanentes. Aplicam-se a todo o trabalho neste repositório.

## 1. Estilo
- Responder sempre em Português de Portugal: direto, curto, sem rodeios.
- No chat: emojis e separadores/caixas ASCII simples são bem-vindos (leve e legível).
- Nunca meter emojis nem arte ASCII dentro de código Kotlin nem em nomes de ficheiros.

## 2. Projeto
**Graveto Calc** — app Android de calculadora/conversor de moedas com registo de despesas, perfis, categorias, histórico, exportação CSV/TSV e janela flutuante ("Quick Add"). Kotlin + algum Java; UI em Views construídas em código (sem Jetpack Compose).
Pacote base: `pt.graveto.calc` | Pacote debug: `pt.graveto.calc.debug` | Atividade principal: `pt.graveto.calc.MainActivity` | Módulo: `:app`.
Versão atual: `0.1.51` / `versionCode 82` (compileSdk/targetSdk 34, minSdk 24).
Dados: SQLite direto (`SQLiteOpenHelper`, base `graveto.db`, esquema **v8**) + `SharedPreferences` (sem Room).
Pasta no PC: `C:\Dev\GravetoCalc`.

Ficheiros principais:
- `app/src/main/java/pt/graveto/calc/MainActivity.kt`
- `app/src/main/java/pt/graveto/calc/CalculatorScreen.kt`
- `app/src/main/java/pt/graveto/calc/KeypadComponent.kt`
- `app/src/main/java/pt/graveto/calc/DatabaseModule.kt`
- `app/src/main/java/pt/graveto/calc/ProfilesModel.kt`
- `app/src/main/java/pt/graveto/calc/ProfilesUi.kt`
- `app/src/main/java/pt/graveto/calc/EditCategoriesScreen.kt`
- `app/src/main/java/pt/graveto/calc/HistorySheet.kt`
- `app/src/main/java/pt/graveto/calc/NavDrawer.kt`
- `app/src/main/java/pt/graveto/calc/CsvExport.kt`
- `app/build.gradle.kts` (fonte da verdade da versão)

## 3. Ambiente, Ferramentas e Compilação (Windows / PowerShell)
Nenhuma ferramenta está garantida no `PATH`. Usar sempre caminhos completos entre aspas precedidos de `&`:

- **Git:** `& "C:\Program Files\Git\cmd\git.exe"`
- **Gradle Wrapper:** `.\gradlew.bat` (Gradle 8.11.1, JDK 17, Android SDK API 34)
- **Emulador Android:** MuMu Player 12 (`-s 127.0.0.1:16384`, alternativa `127.0.0.1:7555`)
- **ADB (MuMu nativo):** `& "C:\Program Files\Netease\MuMuPlayer\nx_main\adb.exe"`
- **ADB (alternativa Google Play Games):** `& "C:\Program Files\Google\Play Games\current\emulator\adb.exe"`
- **APK Debug gerado:** `app\build\outputs\apk\debug\app-debug.apk`

Regras obrigatórias de terminal (PowerShell):
- Executar **sempre um único comando por chamada** (nunca usar `&&`, `||`, `;` encadeados, heredoc `<<` ou `$()`).
- **Proibido usar comandos Unix/Linux** (`head`, `grep`, `cat`, `tail`, `awk`, `sed`, `2>&1`) nem comandos CMD antigos (`copy`). Usar `Copy-Item`, `Get-Content`, `Select-String` ou as ferramentas internas `read`/`edit`/`write`.
- Editar ficheiros sempre com `read`/`edit`/`write` (nunca via redirecionamento no terminal, para preservar UTF-8 com acentos).
- **Nunca** alterar o código-fonte durante o processo de build/compilação.
- Tarefas comuns:
  - Testes unitários: `.\gradlew.bat --no-daemon testDebugUnitTest`
  - Build debug: `.\gradlew.bat assembleDebug`
  - Instalar no MuMu: `& "<caminho-adb>" -s 127.0.0.1:16384 install -r app\build\outputs\apk\debug\app-debug.apk`
  - Abrir app no MuMu: `& "<caminho-adb>" -s 127.0.0.1:16384 shell am start -n pt.graveto.calc.debug/pt.graveto.calc.MainActivity`
  - Testar UI no MuMu: usar sempre `uiautomator dump /sdcard/ui.xml` + `adb pull /sdcard/ui.xml` para ler as coordenadas exatas e fazer `input tap X Y` (nunca adivinhar coordenadas nem injetar SQL).
  - Inspecionar falhas: `adb logcat` filtrado para erros, sem tocar no código.

- **Ambiente sem Node.js:** Não existe Node.js nem `npx` instalados neste PC. Nunca tentar executar comandos `npm` ou `npx`.
- **Backups obrigatórios:** Antes de editar qualquer ficheiro `.kt`, `.java`, `.xml` ou `.gradle.kts`, fazer cópia de segurança para `old\backups\<nome_ficheiro>.bak` usando `Copy-Item`.
- **Python (se necessário):** Usar apenas `python -c "..."` numa linha única ou criar um script `.py` temporário (apagar no fim). Nunca usar blocos multi-linha no PowerShell.

## 4. Dependências
- Proibido acrescentar dependências além das já existentes no projeto.
- Não afirmar tamanhos de APK/AAB ou de dependências sem medir.
- Nunca gerar APK/AAB de release sem pedido explícito (requer `keystore.properties` baseado em `keystore.properties.example`).

## 5. Segurança do código
- Manter intactas as migrações da base de dados (esquema **v8**, sempre aditivas e não destrutivas, preservando `export_account` em `profiles` e `export_name` em `categories`).
- Manter intactos ambos os formatos de exportação:
  1. **CSV Padrão** da Graveto Calc.
  2. **Money Manager (.tsv)**: 10 colunas separadas por `TAB` (`Date`, `Account`, `Category`, `Subcategory`, `Note`, `Amount`, `Income/Expense`, `Description`, `Amount Sub`, `Currency`), data `MM/dd/yyyy`, `Income/Expense` fixo em `"Expenses"`, UTF-16 LE com BOM, CRLF e decimais com ponto.
- Manter intactos os ícones `R.drawable.ic_cat_*`: a base guarda esses IDs; não apagar nem renomear.
- Manter alinhados `values/strings.xml` (EN) e `values-pt/strings.xml` (PT); nunca deixar um `%` solto em texto.
- Nunca retirar proteções para os testes passarem.

## 6. Testes isolados
- Redirecionar sempre os dados de teste para uma pasta temporária vazia.
- Usar apenas ficheiros e nomes sintéticos. Nunca segredos, área de transferência real, rede ou contas reais.

## 7. Git seguro
- Branch principal: `main` (sincronizada com `origin/main`).
- Trabalhar a partir de `main` ou numa branch de tarefa (`fix/...`, `feat/...`). Nunca direto na `main` sem pedido.
- Nunca correr `git pull` sem pedido. `git fetch` só se necessário e avisando.
- Antes de editar: `git status`. Preservar sempre como `untracked` os ficheiros locais: `AGENTS.md`, `old/` e `opencode.json` (nunca `git add` cego).
- Nunca `git reset --hard`, `git checkout --` destrutivo, nem apagar branches sem confirmação.
- Push e merge para `main` só com **"sim"** explícito.

## 8. Modos rápidos
- `/visual` — só layout Views / UI.
- `/codigo` — só lógica Kotlin / APIs Android.
- `/pc` — PowerShell fora da pasta do código; listar antes de mover/apagar; preferir Reciclagem.
- `@reviewer` — texto (não ficheiro): invocar o subagente `reviewer` (read-only) para revisar o diff atual: bugs, regressões visuais e proteções.

## 9. Entrega
- Alterar o mínimo pedido; não criar funcionalidades não pedidas.
- Terminar com um resumo visual curto: ficheiros alterados, o que foi testado (e o que não foi), resultados reais.

## 10. Fluxo Vibe Coding (decidir antes de codar)
- Pedido novo de funcionalidade, ecrã ou alteração visual **sem detalhes suficientes**: não escrever código nem alterar ficheiros primeiro.
- Usar obrigatoriamente a ferramenta `question` com 3 a 4 opções curtas e diretas (incluindo como última opção **"Surpreende-me (escolhe a melhor abordagem)"**).
- Exceção: pedido já específico (ficheiro, comportamento e resultado claros) ou correção trivial — avançar sem perguntar.
- **Exceção explícita:** quando o utilizador pedir teste/depuração autónoma, corrigir diretamente bugs e falhas de testes sem parar para perguntar.