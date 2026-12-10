# Graveto Calc 0.1.25 — Organização por componentes

Base: fonte INTEGRAL 0.1.25 (versionName mantido "0.1.25"; versionCode 31 apenas para instalar por cima).
Conteúdo, comportamento e visual: IGUAIS à 0.1.25 original. Nada misturado das versões 0.1.26–0.1.29.

## Componentes

| Ficheiro | O que faz |
|---|---|
| **MainActivity.kt** | Ponto de entrada: estado partilhado, ciclo de vida, gestos globais (toque/voltar). |
| **CalculatorScreen.kt** | O ecrã principal: monta título, separadores, lista + teclado; gaveta de troca de moeda, diálogos, menu «Mais», partilha, pulso do aro. |
| **CurrencyListComponent.kt** | A lista de moedas do topo: linhas, seleção (gradiente + aro pulsante), conversões e formatação. |
| **KeypadComponent.kt** | O teclado numérico: teclas e lógica de entrada. Bloco isolado para o redesenho futuro. |
| **DatabaseModule.kt** | Guardar dados: (a) preferências da app e taxas (rede/cache) — código original 0.1.25; (b) secção separada e nova: a base SQLite de despesas (id, valor, moeda, categoria, data_hora, nota) com o aviso «Saved … UNDO». |
| **BottomSheet.kt** | Painel «Selecione a categoria»: 7 categorias ativas (Supermercado, Comida de Rua, Higiene, Saúde, Roupa, Alojamento, Transporte); tocar guarda e mostra o aviso «Saved … UNDO» (4 s). |
| **TaxasScreen.kt** | O ecrã «Taxas»: lista de câmbios, gráfico de histórico, favoritos. |
| **ActionBarComponent.kt** | Reservado (futuro): barra dos 9 ícones. Sem código ativo. |
| **HistoryScreen.kt** | Reservado (futuro): lista de despesas guardadas. Sem código ativo. |
| **EditCategoriesScreen.kt** | Reservado (futuro): personalização de categorias. Sem código ativo. |

## O que mudou em relação à 0.1.25 original

1. Código dividido pelos componentes acima, cada um com título e comentário a explicar a sua função.
2. O menu de categorias (que existia mas estava vazio) ficou ATIVO: tocar numa categoria guarda a despesa na base de dados SQLite e mostra o aviso «Saved: <valor> <moeda> - <categoria> · UNDO» durante 4 segundos. O UNDO apaga apenas o registo dessa operação. Proteção contra toque duplicado.
3. versionCode 26 → 31 (só para instalar por cima sem desinstalar). Nada mais de build mudou.

## Correção da lupa (018, aprovada por Paulo com 👍 à proposta, 13:47:42)

A lupa (lens do editor de valores) passa a mostrar os dígitos vizinhos ao deslizar o dedo: a janela centra no cursor com uma folga nas pontas e o conteúdo PARA nas pontas (sem metades vazias). Tudo medido em pixels. Só o CalcAmountEditor.kt mudou; piscar, gravação, gestos e resto do visual ficam iguais.

## O que NÃO mudou

- Visual completo da 0.1.25: teclado antigo, gradiente, pulso do aro (2 s), placeholder, gestos, duplo toque, swipes.
- Nenhuma barra de ícones nova. Nenhum redesenho.
- As preferências e dados anteriores ficam intactos (a base SQLite é nova e separada).

## Verificação

- Equivalência com a 0.1.25 original: as 50 funções originais estão intactas (só mudou a visibilidade interna e o ficheiro onde vivem); as únicas funções novas são as da gravação/anular e um auxiliar técnico.
- Compilação Kotlin: OK.
- Teste SQL real (sqlite3): esquema exato, inserção, e apagar SÓ o id do UNDO — correto.
- Validação em Android: A TESTAR pelo Paulo (instalação por cima, sem desinstalar). Sem emulador/dispositivo no ambiente de build.
