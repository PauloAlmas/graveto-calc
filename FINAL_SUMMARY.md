# Graveto Calc - Atualização Completa

## 1. Mudanças no Código-Fonte

### `app/src/main/java/pt/graveto/calc/SettingsActions.kt`
- **`importMoneyManagerStructure()`**: Abre seletor `ACTION_OPEN_DOCUMENT` com `type = "*/*"` para aceitar `.xlsx`, `.csv`, `.tsv`, `.txt`
- **`handleImportMMResult()`**: 
  - Deteta formato pelo cabeçalha ZIP (`0x50, 0x4B` = PK)
  - XLSX: `ZipInputStream` + `XmlPullParser` para ler `xl/sharedStrings.xml` e `xl/worksheets/sheet1.xml`
  - CSV/TSV: Parse com detecção de delimiter (vírgula vs tab) e suporte a aspas `"🧴 Higiene, Cuidados pessoais e Beleza"`
  - Transação SQLite: cria/atualiza perfis (`export_account`) e categorias (`export_name`) sem apagar `expenses`
  - Toast com totais e `recreate()` para atualizar UI

### `app/src/main/java/pt/graveto/calc/NavDrawer.kt`
- Removido item duplicado "Export CSV" da secção DATA
- Adicionado item **"Importar estrutura Money Manager"** (ícone pasta) abaixo de "Importar definições"

### `app/src/main/res/values/strings.xml` / `values-pt/strings.xml`
- `import_mm_structure` - "Importar estrutura Money Manager"
- `ui_090` - "Contas importadas: %d"  
- `ui_091` - "Categorias importadas: %d"

## 2. Build e Distribuição

- **`assembleDebug`**: BUILD SUCCESSFUL
- **APK**: `C:\Users\almas\Downloads\GravetoCalc-0.1.54.apk` (6,306,938 bytes)
- Próximo APK esperado: `GravetoCalc-0.1.55.apk` (após conclusão do build em curso)

## 3. Próximos Passos (autorizado com `sim`)
1. Finalizar build `assembleDebug` em curso
2. Copiar APK: `C:\Users\almas\Downloads\GravetoCalc-0.1.55.apk`
3. Commit: `git commit -m "Add xlsx support and structure import"`
4. Push: `git push origin main`

## Formatos Suportados
- **XLSX**: Excel nativo via `ZipInputStream` + `XmlPullParser` (`xl/sharedStrings.xml`, `xl/worksheets/sheet1.xml`)
- **CSV**: `Dia,Conta,Categoria,Receita/Despesa,...` (vírgula delimitadora)
- **TSV**: `Date\tAccount\tCategory\tIncome/Expense\t...` (tab delimitadora)
- **TXT**: Formato livre com detetor automático de delimiter

## Colunas Extraídas
- `Conta`/`Account` → `export_account` na tabela `profiles`
- `Categoria`/`Category` → `export_name` na tabela `categories` (apenas linhas onde `Income/Expense = "Despesa"`)
- `Receita/Despesa`/`Income/Expense` → filtro para apenas despesas

## Ícones Automáticos
Função `pickIconForCategory()` mapeia nomes de categorias para `R.drawable.ic_cat_*`:
- comida/restaur → `ic_cat_food`
- transporte/taxi/autocarro → `ic_cat_transport`
- alojamento/hotel/casa → `ic_cat_home`
- saúde/saúde/health → `ic_cat_health`
- higiene/beauty/beleza → `ic_cat_beauty`
- vestuário/vestuario/roupa → `ic_cat_clothes`
- lazer/cultura/fun → `ic_cat_fun`
- gift/presente → `ic_cat_gift`
- fallback → `ic_cat_other`

*Nota: Ajustar nomes exatos dos ficheiros em `res/drawable` se necessário.*