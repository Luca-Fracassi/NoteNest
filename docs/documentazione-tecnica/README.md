# Documentazione tecnica di NoteNest

Documentazione completa, in italiano, del funzionamento dell'app: architettura, dati,
schermate, editor a blocchi, testo formattato, annulla/ripeti, cronologia delle versioni, tag,
promemoria, calendario, impostazioni, integrazione con Android, build e test.

Ogni argomento si apre con un riquadro **«In breve»** (spiegazione ad alto livello) seguito dai
**dettagli tecnici** (classi, algoritmi, casi limite, motivazioni).

- `NoteNest-documentazione-tecnica.pdf` — il documento compilato, pronto da leggere.
- `main.tex` — preambolo, frontespizio e indice dei capitoli.
- `capitoli/` — un file per capitolo, più le appendici (mappa dei file, storia delle versioni,
  guida rapida per chi modifica il codice, glossario).

Il documento descrive la versione 0.3.3 dell'app (commit `70336d7`).

## Compilare

Serve una distribuzione TeX con pdfLaTeX (TeX Live o MiKTeX) e i pacchetti `tcolorbox`, `tikz`,
`listings`, `babel-italian`, `titlesec`, `enumitem`, `longtable`.

```
cd docs/documentazione-tecnica
latexmk -pdf main.tex          # oppure: pdflatex main.tex (due volte, per indice e riferimenti)
cp main.pdf NoteNest-documentazione-tecnica.pdf
latexmk -c                     # rimuove i file temporanei
```

Su Debian/Ubuntu: `apt-get install texlive-latex-recommended texlive-latex-extra texlive-lang-italian latexmk`.

## Convenzioni per chi aggiorna il testo

- Nuovo argomento: `\begin{panoramica} ... \end{panoramica}`, poi `\dettagli` e la parte tecnica.
- Nomi di codice con `\code{...}`, percorsi con `\file{...}`: il testo si scrive così com'è
  (per esempio `\code{EXTRA_NOTE_ID}`, senza `\_`); non usare `#` e `%` al loro interno.
- Casi limite e insidie nel riquadro `\begin{nota} ... \end{nota}`.
