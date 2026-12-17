# NoteNest

Note-book application for Android.

App Android per scrivere e organizzare note in cartelle e sottocartelle, come un filesystem.

## Funzionalità (versione 0.1)

- **Cartelle e sottocartelle** senza limiti di profondità.
- **Due viste**, da scegliere dall'icona in alto o dalle Impostazioni:
  - *Albero*: le cartelle si espandono e si chiudono sul posto. Le linee guida verticali rendono evidente la gerarchia.
  - *Icone*: griglia della cartella corrente, con un percorso cliccabile (Home › Lavoro › …).
- Ogni nota mostra il **titolo** e i suoi **tag colorati**. Un'icona a sveglia segnala un promemoria in arrivo.
- **Pressione prolungata** su una nota o una cartella: menu con Apri, Modifica, Rinomina, Sposta, Tag, Promemoria, Elimina (per le cartelle anche Nuova nota qui e Nuova sottocartella). Nella vista ad albero le cartelle non hanno "Apri", perché un tocco le apre già.
- **Note a blocchi**: una nota può mescolare liberamente testo, elenchi puntati, elenchi numerati, liste di cose da fare, immagini, tabelle e allegati.
  - Una nota si apre in **sola lettura**. Si passa alla modifica con il pulsante matita.
  - In lettura si possono comunque spuntare le voci delle liste di cose da fare.
  - In modifica, la barra in alto inserisce un nuovo blocco dopo quello su cui stai lavorando; non viene mai coperta dalla tastiera e si mostra/nasconde con il pulsante in alto a destra (la scelta viene ricordata). Il menu ⋮ di ogni blocco permette di spostarlo, convertirlo o eliminarlo.
  - Nei blocchi di testo, quando li modifichi, compare una barra di formattazione: dimensione, grassetto, corsivo, sottolineato, barrato, colore del testo, evidenziatore e link. In lettura i link si aprono con un tocco.
  - **Annulla / Ripeti** in modifica: la digitazione viene raggruppata a ogni pausa, le modifiche ai blocchi (aggiunta, spostamento, eliminazione, conversione) sono un passo ciascuna.
  - **Cronologia versioni** (menu ⋮ della nota): ogni volta che inizi a modificare una nota, la versione precedente viene conservata (le ultime 30). Puoi vederle e ripristinarle; anche il ripristino finisce nella cronologia, quindi si può annullare.
  - Le righe selezionate di un blocco di testo (o la riga del cursore) si trasformano in elenco puntato, numerato o di cose da fare dal pulsante elenco della barra di formattazione; dal menu ⋮ di un elenco si torna al testo.
  - Un blocco di testo si divide in due nel punto del cursore (pulsante *Dividi qui* della barra di formattazione, o menu ⋮), per esempio per inserire in mezzo un'immagine o una tabella: il blocco aggiunto subito dopo va tra le due parti. Dal menu ⋮ si unisce un blocco di testo a quello sopra o sotto. La formattazione resta.
  - Le immagini si ridimensionano trascinando la maniglia nell'angolo, oppure dal menu ⋮ (piccola, media, grande, intera).
  - Nelle tabelle ogni riga e colonna ha una maniglia: toccala per inserire una riga/colonna prima o dopo, spostarla o eliminarla; trascinala per spostarla in un altro punto.
  - Negli elenchi, Invio crea una nuova voce. Invio su una voce vuota esce dall'elenco.
- **Posizioni**: il pulsante 📍 della barra di inserimento apre l'app di mappe (con la ricerca scritta, se c'è). Scelto il luogo, tocca *Condividi* e poi *NoteNest*: il luogo torna nella nota, con il nome come link che lo apre nell'app di mappe e l'indirizzo sotto. In alternativa si incolla il link di un luogo. In modifica si può cambiare il nome mostrato. Funziona con qualunque app di mappe che condivida un link (Google Maps, Waze, OsmAnd, Organic Maps…). Un luogo condiviso con NoteNest senza partire da una nota fa scegliere la nota (o crearne una nuova).
- **Tag** con nome e colore scelto dall'utente. Si gestiscono da "Gestisci tag" (con il numero di note che usano ciascun tag) o direttamente da una nota. Eliminare un tag usato da qualche nota chiede conferma.
- **Promemoria**: una nota può averne più di uno, ognuno con data, ora e un testo della notifica facoltativo (se vuoto si usa l'inizio della nota). Possono ripetersi ogni N giorni, settimane (scegliendo i giorni), mesi o anni, per sempre, per un certo numero di volte o fino a una data; l'editor mostra le prossime date. Toccando la notifica si apre la nota. Nella nota si vede il promemoria principale (scelto con la puntina nella lista dei promemoria; se non è scelto, il prossimo in scadenza); gli altri si aprono a tendina, in ordine di data, con il principale evidenziato. Ogni promemoria può essere aggiunto anche al calendario del telefono (per esempio quello dell'account Google, che Android sincronizza con Google Calendar), con la stessa ripetizione e la durata scelta (15 min, 30 min, 1 h, 2 h, personalizzata o tutto il giorno). Quando attivi l'opzione scegli il calendario (è già selezionato quello predefinito, impostabile nelle Impostazioni) e ogni promemoria resta nel proprio calendario; l'evento viene aggiornato o eliminato insieme al promemoria. L'app scrive solo gli eventi che crea e chiede il permesso del calendario solo quando attivi l'opzione. I promemoria vengono riprogrammati dopo un riavvio del telefono (quelli persi nel frattempo arrivano subito).
- **Condivisione** di una nota con altre app (icona di condivisione in lettura), in due modi:
  - *Testo e immagini* (predefinito): il testo con elenchi, cose da fare e tabelle, più le immagini allegate; i link restano come "testo: indirizzo", che le app di destinazione rendono cliccabile (le app email che accettano HTML ricevono anche la formattazione con i link veri). I file allegati sono indicati per nome. Alcune app (per esempio Telegram con più immagini) tengono solo le immagini: per questo il testo viene anche copiato negli appunti, pronto da incollare. Se la nota ha immagini c'è anche l'opzione *Solo testo*.
  - *PDF*: la nota impaginata in A4 con formattazione, immagini con didascalia, tabelle, link cliccabili e caselle delle cose da fare che si possono spuntare nel lettore PDF (sono campi di un modulo). Se la nota ha file allegati, si può scegliere di inviarli insieme al PDF.
- **Ricerca** in tutte le note (icona a lente nella schermata principale): titoli, testo, elenchi, cose da fare, tabelle, didascalie delle immagini e nomi degli allegati. Ignora maiuscole e accenti; con più parole trova le note che le contengono tutte. I risultati mostrano la cartella, i tag e un estratto con le parole evidenziate.
- **Tema chiaro e scuro**: segue il sistema oppure si sceglie nelle Impostazioni.
- **Lingue**: inglese (predefinita) e italiano. Si seguono le impostazioni di sistema, oppure si sceglie la lingua nelle Impostazioni dell'app.
- Le modifiche si salvano da sole. Una nota nuova lasciata vuota viene scartata.

## Come aprirla e compilarla

1. Apri la cartella `NoteNest` con **Android Studio** (File › Open), in una versione che supporti il plugin Android 9.5 e l'SDK 37.1 (installabile dal SDK Manager).
2. Attendi la sincronizzazione di Gradle (scarica Gradle 9.9.4 e le dipendenze).
3. Avvia su un emulatore o su un telefono (Android 8.0 / API 26 o superiore).

Da riga di comando: `./gradlew assembleDebug` (l'APK finisce in `app/build/outputs/apk/debug/`).

Il progetto contiene la propria chiave di debug (`app/debug.keystore`, password standard `android`): così un APK di debug compilato su qualsiasi computer può aggiornare l'app già installata senza doverla disinstallare (e perdere le note). Per pubblicare sul Play Store servirà una chiave di rilascio separata.

## Test

`./gradlew testDebugUnitTest` esegue, senza emulatore:
- `RecurrenceTest`: le regole di ripetizione dei promemoria (es. ogni lunedì, il giorno 5 per 3 mesi, il 31 nei mesi corti, cambio dell'ora legale);
- `DatabaseTest` (Robolectric): le migrazioni del database dalle versioni 1, 3, 4 e 5, il promemoria principale, la durata degli eventi e il calendario di ogni promemoria, la pianificazione e ripetizione dei promemoria, la cronologia delle versioni, le eliminazioni a cascata;
- `UndoAndCalendarRuleTest`: Annulla/Ripeti e la conversione delle ripetizioni nel formato dei calendari (RRULE);
- `SearchTest`: la ricerca (tutti i tipi di testo, accenti, più parole, estratti);
- `PlacesTest`: la lettura dei luoghi condivisi dalle app di mappe (Google Maps, link geo:, link incollati) e il loro testo condiviso;
- `SplitJoinTest`: la divisione e l'unione dei blocchi di testo con la loro formattazione;
- `RichTextSpacesTest`: gli spazi attorno al testo evidenziato o formattato restano dopo il salvataggio;
- `ShareExportTest`: la lettura della formattazione, il testo condiviso (link compresi) e l'aggiunta di link cliccabili e caselle spuntabili a un PDF.

## Tecnologie

Kotlin, Jetpack Compose (Material 3), Room (database locale), Navigation Compose,
kotlinx.serialization (contenuto delle note salvato come JSON di blocchi), Coil (immagini),
[Compose Rich Editor](https://github.com/MohamedRejeb/compose-rich-editor) (testo formattato, salvato come HTML nel blocco),
AlarmManager e notifiche per i promemoria.

## Struttura del codice

```
app/src/main/java/com/notenest/app/
├── NoteNestApp.kt, MainActivity.kt   avvio, container delle dipendenze
├── model/Blocks.kt                   tipi di blocco di una nota (testo, elenco, to-do, immagine, tabella, file)
├── data/                             Room (entità, DAO), repository, file allegati, impostazioni
├── reminder/                         pianificazione allarmi, notifiche, riavvio
├── ui/browser/                       elenco cartelle/note (albero e icone), menu a pressione lunga
├── ui/note/                          nota in lettura e in modifica, editor dei blocchi
├── ui/tags/, ui/settings/            gestione tag, impostazioni
└── ui/components/                    dialog condivisi (tag, sposta, promemoria, ...)
app/src/main/res/values/strings.xml      testi in inglese (predefiniti)
app/src/main/res/values-it/strings.xml   testi in italiano
```

## Note tecniche

- Immagini e allegati vengono **copiati** nella memoria privata dell'app, così la nota resta integra anche se il file originale viene spostato o cancellato.
- Su Android 12+ i promemoria **esatti** richiedono il permesso "Sveglie e promemoria". Senza quel permesso la notifica può arrivare con qualche minuto di ritardo. L'app lo segnala e porta alla schermata delle impostazioni per concederlo.
- Su Android 13+ l'app chiede il permesso per le notifiche la prima volta che imposti un promemoria.
