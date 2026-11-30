# Monitor Elettrovalvole

**Progettato da Praga Michele Fablab**

App Android che capisce, **senza contatto e senza cavi**, se la bobina di un'elettrovalvola è eccitata.
Basta appoggiare lo smartphone sulla bobina: il magnetometro del telefono misura il campo magnetico generato
dalla corrente nelle spire e lo schermo diventa **A RIPOSO** oppure **ECCITATA**.

<p align="center">
  <img src="docs/screenshot/1_a_riposo.png" width="250" alt="Valvola a riposo">
  <img src="docs/screenshot/2_eccitata.png" width="250" alt="Bobina eccitata">
  <img src="docs/screenshot/3_statistiche_registro.png" width="250" alt="Statistiche e registro eventi">
</p>

## Download

- **APK pronto da installare:** [`release/MonitorElettrovalvole-v2.0.apk`](release/MonitorElettrovalvole-v2.0.apk) (Android 8.0 o superiore)
- **Guida tecnica illustrata (PDF, 7 pagine):** [`docs/Monitor_Elettrovalvole_Guida.pdf`](docs/Monitor_Elettrovalvole_Guida.pdf)
- **Video esplicativo (55 s, 16:9):** [`docs/video/Monitor_Elettrovalvole.mp4`](docs/video/Monitor_Elettrovalvole.mp4)
- **Video verticale per lo stato di WhatsApp (30 s, 9:16):** [`docs/video/Monitor_Elettrovalvole_Stato_WhatsApp.mp4`](docs/video/Monitor_Elettrovalvole_Stato_WhatsApp.mp4)

## Come si usa

1. Appoggia il telefono sulla bobina, il più vicino possibile al centro, **con la valvola spenta**.
2. Premi **CALIBRA a valvola spenta** e non muovere il telefono per 3 secondi.
3. Fatto: ogni eccitazione viene segnalata con colore, animazione, vibrazione e segnale acustico.

Non serve accendere la valvola per calibrare. Il pulsante **Impara ON** è facoltativo: se puoi alimentare
la bobina, adatta le soglie al segnale reale.

## Caratteristiche

- Bobine in **continua** (12/24 V DC) e in **alternata** (24/230 V AC)
- Funziona con la sola calibrazione a valvola spenta
- **Slider di sensibilità**: soglie da ×4 (ignora i disturbi) a ×0,25 (bobine lontane)
- Isteresi (ON a 1,0 · OFF a 0,7) e antirimbalzo contro i falsi scatti
- **Giroscopio**: la misura si sospende automaticamente se il telefono si muove
- Elettrovalvola animata in sezione (bobina, campo B, molla, nucleo, fluido), tipo **NC** o **NA**
- Grafico degli ultimi 30 s, contatore delle eccitazioni, tempo ON totale e ultima durata
- Registro eventi esportabile in **CSV**

## Come funziona

| Canale | Bobine | Cosa misura |
|---|---|---|
| **DC** | 12/24 V DC | Spostamento del campo medio rispetto alla baseline di calibrazione |
| **AC** | 24/230 V AC | Valore efficace (RMS) delle oscillazioni del campo a 50 Hz |

L'app analizza finestre di 0,5 s, ricalcolate ogni 100 ms, e calcola un punteggio:

```
punteggio = max( ΔDC / soglia_DC , AC / soglia_AC ) × fattore_sensibilità
```

Le soglie nascono dal rumore misurato in calibrazione (`max(1,2 µT ; 6σ)` per il canale DC).
I dettagli, con grafici e schemi, sono nella [guida tecnica PDF](docs/Monitor_Elettrovalvole_Guida.pdf).

> **Nota sulle bobine AC:** per vedere bene il ronzio a 50 Hz il magnetometro deve campionare oltre ~150 Hz.
> L'app mostra la frequenza reale nella casella *Campionamento* e avvisa se è troppo bassa.

## Compilare il progetto

1. Apri la cartella in **Android Studio** (*File → Open*).
2. Attendi il Gradle sync.
3. Premi **Run** con il telefono collegato via USB.

Oppure da riga di comando:

```bash
./gradlew assembleDebug
```

Java puro, nessuna dipendenza esterna · `minSdk 26` · `targetSdk 35` · Android Gradle Plugin 8.7.

## Struttura

```
app/src/main/java/it/elettronica/bobinamonitor/
├── MainActivity.java        acquisizione sensori, calibrazione, decisione, registro
├── ValveView.java           elettrovalvola animata in sezione
├── LevelMeterView.java      barra del segnale rispetto alla soglia
├── GraphView.java           grafico degli ultimi 30 secondi
└── SensitivitySlider.java   slider della sensibilità
docs/
├── Monitor_Elettrovalvole_Guida.pdf   guida tecnica illustrata
├── guida-sorgente.html                sorgente HTML della guida
├── screenshot/                        schermate dell'app
├── video/                             video 16:9 e 9:16
└── sorgenti-video/                    animazioni HTML/Canvas da cui sono generati i video
release/
└── MonitorElettrovalvole-v2.0.apk
```

## Limiti

- Dopo la calibrazione il telefono deve restare fermo.
- Il segnale cala rapidamente con la distanza (circa 1/r³): appoggia il telefono sulla bobina.
- Android sospende i sensori in background: tieni l'app in primo piano (lo schermo resta acceso da solo).

## Licenza

Distribuito con licenza [MIT](LICENSE): puoi usare, modificare e ridistribuire liberamente il progetto,
mantenendo l'avviso di copyright.

---

**Praga Michele Fablab** · Monitor Elettrovalvole v2.0
