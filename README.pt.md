<div align="center">
  <h1>🧮 Graveto Calc</h1>
  <p><strong>Calculadora multimoeda com registo de despesas num toque — a irmã pequena do Graveto.</strong></p>
  <p>Na Play Store: <strong>Graveto Calc: Gastos de Viagem</strong></p>
  <p>🌐 <a href="README.md">Read in English</a></p>

  <p>
    <img src="https://img.shields.io/badge/estado-teste%20fechado-blue" alt="Estado" />
    <img src="https://img.shields.io/badge/vers%C3%A3o-v0.9.0--beta.1-green" alt="Versão" />
    <img src="https://img.shields.io/badge/plataforma-Android-green" alt="Plataforma" />
  </p>

  <p><a href="#-funcionalidades-principais">✨ Funcionalidades</a> · <a href="#-instalar-o-graveto-calc-teste-fechado-na-google-play">📥 Instalar pela Google Play</a> · <a href="#️-galeria">🖼️ Galeria</a> · <a href="#️-roadmap-próximos-passos">🗺️ Roadmap</a> · <a href="#-feedback-e-bugs">💬 Feedback</a></p>

  <img src="docs/images/feature-graphic.jpg" alt="Graveto Calc — calculadora multimoeda com registo de despesas de viagem" width="100%" />
</div>

---

## 📲 Instalar o Graveto Calc (teste fechado na Google Play)

Usa a **mesma conta Google** nos três passos, a que tens sessão iniciada na Play Store do teu telemóvel Android.

1. [Abre a página do grupo de testadores](https://groups.google.com/g/almasdevstudio-testers/about), inicia sessão e carrega em **Aderir ao grupo**.
2. [Abre a página de adesão ao teste](https://play.google.com/apps/testing/pt.graveto.calc) e carrega em **Tornar-me testador**.
3. [Instala o Graveto Calc pela Google Play](https://play.google.com/store/apps/details?id=pt.graveto.calc).

> [!NOTE]
> Se a Google Play disser que a app não está disponível, confirma que tens sessão iniciada exatamente com a mesma conta Google no browser e na Play Store, espera alguns minutos e repete o passo 3.


---

## ℹ️ Sobre o Projeto
Calculadora rápida multimoeda com registo de despesas para Android, feita para viajantes. Projeto do Paulo Almas (Almas Dev Studio).
* **Início do projeto:** 5 novembro 2026
* **Última atualização:** 9 dezembro 2026 (v0.9.0-beta.1)
* **Plataformas:** Android

---

## ✨ Funcionalidades Principais
* **Conversor ao vivo:** teclado de calculadora com conversão de moeda (USD, EUR, GBP, JPY, CNY, LAK e mais).
* **Despesas num toque:** guardar com categorias e perfis; histórico com resumos diários e deslizar para apagar.
* **Janela flutuante:** «Quick Add» por cima de outras apps.
* **Modo mercado:** frases comuns na língua local com significado em português.
* **Exportação:** CSV/TSV, cópia de segurança em JSON e exportação direta para o Money Manager.
* **Idiomas:** inglês e português (PT).

---

## 🖼️ Galeria

| Modo mercado | Histórico | Frases do mercado |
| :---: | :---: | :---: |
| <img src="docs/screenshot.jpg" width="200" alt="Modo mercado com frases na língua local" /> | <img src="docs/gallery-history.jpg" width="200" alt="Histórico de despesas com resumos diários" /> | <img src="docs/gallery-phrases.jpg" width="200" alt="Lista de frases do mercado com significado em português" /> |
| Quick Add (flutuante) | Moedas | Menu lateral |
| <img src="docs/images/quick-add.jpg" width="200" alt="Janela flutuante Quick Add por cima de outra app" /> | <img src="docs/images/currencies.jpg" width="200" alt="Ecrã de escolha de moedas" /> | <img src="docs/images/drawer.jpg" width="200" alt="Menu lateral da app" /> |
| Gráfico de taxas | Histórico do dia | Nova categoria |
| <img src="docs/images/rates-chart.jpg" width="200" alt="Gráfico da evolução das taxas de câmbio" /> | <img src="docs/images/history.jpg" width="200" alt="Histórico das despesas do dia" /> | <img src="docs/images/new-category.jpg" width="200" alt="Criação de uma nova categoria de despesa" /> |

---

## 📋 Requisitos e permissões
* **Janela flutuante (Quick Add):** só se a usares, a app pede a permissão «Aparecer sobre outras apps». Sem ela, o Quick Add fica desligado e o resto da app funciona igual.
* **Internet:** opcional. Usada apenas para atualizar as taxas de câmbio (ER-API e Frankfurter) e, se escolheres, para abrir frases no Google Tradutor.
* **O resto funciona offline:** calculadora, registo de despesas, histórico e exportação.

---

## 🔒 Privacidade

Sem anúncios, sem necessidade de conta e sem rastreio integrado. A app guarda os registos de despesas no teu telemóvel.

**Taxas de câmbio offline:** quando há internet, a app atualiza as taxas (ER-API e Frankfurter). Sem internet — por exemplo, em viagem — usa as últimas taxas guardadas no telemóvel; podes atualizá-las quando voltares a ter ligação.

Se escolheres abrir o Google Tradutor, a frase selecionada é enviada para lá. Podes exportar ou partilhar os teus dados, e as cópias de segurança do Android podem incluir dados da app, conforme as tuas definições.

---

## 💬 Feedback e bugs
Sugestões, ideias novas e problemas encontrados no teste: deixa mensagem no [grupo de testadores Almas Dev Studio](https://groups.google.com/g/almasdevstudio-testers/about) (o mesmo grupo da instalação). Cada ideia fica registada em [IDEIAS.md](IDEIAS.md) e nada se constrói sem ordem do Paulo.

---

## 🛠️ Tecnologias Usadas
* **Linguagem:** Android nativo
* **Compilar:** Android Studio / Gradle

---

## 🗺️ Roadmap (Próximos Passos)

**🟢 Disponível**

- [x] Conversor multimoeda ao vivo
- [x] Registo de despesas com categorias, perfis e histórico
- [x] Janela flutuante «Quick Add»
- [x] Exportação CSV/TSV e Money Manager

**🟡 Planeado (por integrar)**

- [ ] Ícones vetoriais em todas as categorias (os ícones já existem no código; falta ligá-los a todas as categorias)
- [ ] Animação de confirmação ao guardar uma despesa
- [ ] Bolha flutuante do Quick Add (a bolha já existe no código; falta fechar o comportamento)
- [ ] Mapear as categorias restantes do Money Manager

**🔴 Ideia futura**

- [ ] Os registos de despesas passam para o Graveto
- [ ] Mais línguas no modo mercado, além das atuais
- [ ] Atalhos/widgets para o Quick Add
- [ ] Filtros e pesquisa no histórico
- [ ] Importação e cópia de segurança mais cómodas

Todas as ideias guardadas, com fonte e data, estão em [IDEIAS.md](IDEIAS.md). Nada se constrói sem ordem do Paulo.

---

## 📝 Últimas Atualizações (Changelog)
* **09 Dez 2026 (v0.9.0-beta.1, atual)**

<details>
<summary>Ver atualizações anteriores</summary>

* **07 Dez 2026 (v0.1.62–0.1.63):** aviso de moedas inativas ao exportar para o Money Manager
* **09–14 Nov 2026 (v0.1.48–0.1.49):** perfis e subcategorias, barra de categorias deslizante, janela flutuante
* **05 Nov 2026 (v0.1.0):** primeira build

Consulta o [arquivo de notas de versão antigas e da nota de organização da 0.1.25](docs/changelogs/).

</details>

O resumo acima cobre os marcos principais; o histórico completo está em [CHANGELOG.md](CHANGELOG.md) e o plano de trabalho em [ROADMAP.md](ROADMAP.md).

---

## 🙌 Créditos
Esqueleto inicial gerado pelo Claude a 5 novembro 2026 («ele monta o esqueleto, tu moldas depois»); desenvolvimento no PC com OpenCode.

---
Projeto de Paulo Almas — Almas Dev Studio (Estúdio Indie Pai & Filho) · Código aberto (MIT) · [CHANGELOG.md](CHANGELOG.md) · [ROADMAP.md](ROADMAP.md) · [IDEIAS.md](IDEIAS.md)

<p align="center"><img src="docs/images/almas-dev-studio-logo.png" alt="Almas Dev Studio" width="230" /></p>
