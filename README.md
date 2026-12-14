# Workouts: FisioCircuito

Guida vocale con timer per i circuiti di fisioterapia.

## App Android (versione 2.x), da usare
- Codice nella cartella `android/`: app nativa Kotlin per Motorola G35 5G (Android 16).
- Ogni modifica a `android/` fa partire GitHub Actions (`.github/workflows/android.yml`), che costruisce
  l'app, la firma e la pubblica tra le Release; l'app installata propone l'aggiornamento da sola.
- Installazione: aprire sul telefono
  https://github.com/Stebar3000/Workouts/releases/latest/download/FisioCircuito.apk
  (oppure inquadrare `installa-app-qr.png`).
- Il circuito si legge da `circuito.json` nella cartella Dropbox `Sviluppo/Workouts`, tramite il link
  impostato in `Configurazione.kt` (`LINK_DROPBOX`); se manca, l'app usa la copia salvata o quella inclusa.

## PWA per iPhone (versione 1.x), dismessa
`index.html` e `circuito.json` nella radice: la vecchia versione web, lasciata com'è.
