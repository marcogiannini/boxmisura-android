<p align="center"><img src="play-store/icona-play.png" width="128" alt="BoxMisura"></p>

<h1 align="center">BoxMisura per Android</h1>

**Fotografa una facciata, scrivi due misure e ottieni tutte le altre.** BoxMisura raddrizza la foto, trova finestre, porte e balconi e calcola superfici lorde e nette. Funziona tutto sul telefono, senza Internet e senza permessi.

È la versione per telefono di [BoxMisura](https://github.com/marcogiannini/boxmisura) per Windows, macOS e Linux: i progetti `.boxmisura` si aprono su entrambi, così puoi iniziare sul posto e finire al computer.

Creato da **Marco Giannini** – [Marco's Box](https://www.marcosbox.com) · [info@marcosbox.com](mailto:info@marcosbox.com)

## Come si usa

1. Scatta la foto il più possibile di fronte, oppure sceglila dalla galleria.
2. **Piano:** tocca i 4 angoli di un rettangolo sulla facciata. Tieni premuto per mirare con la lente, solleva per confermare.
3. **Misure note:** indica e scrivi due misure prese sul posto, una orizzontale e una verticale.
4. **Elementi:** «Trova gli elementi» propone finestre, porte e balconi. Togli quelli sbagliati con un tocco e aggiungi a mano quello che manca.
5. **Risultati:** superficie lorda, aperture e superficie netta. Condividi in PDF, DXF, CSV o PNG.

Se l'edificio ha più lati, aggiungi un prospetto per ciascuno toccando il nome in alto: i totali si sommano.

Le misure servono per computi preliminari e preventivi: non sostituiscono il rilievo sul posto quando serve precisione.

## Caratteristiche

- **Più prospetti** nello stesso progetto, con il totale dell'edificio.
- **Copie in fila:** disegni una finestra e la ripeti sulla riga e sui piani, allineata e con le stesse dimensioni.
- **Computo** con i tuoi prezzi: ponteggio, intonaco, pittura, cappotto, infissi o altre voci. Conta anche le spallette.
- **PDF** con foto, disegno quotato in scala (1:50, 1:100…), tabelle e computo, con il nome e il logo del tuo studio.
- Android 8 o successivo, italiano e inglese, tema scuro e chiaro.
- Nessun permesso e nessuna connessione a Internet: vedi [PRIVACY.md](PRIVACY.md).
- Kotlin con le viste di Android, senza librerie esterne.

## Riconoscimento automatico

Una piccola rete neurale (2 MB) cerca finestre, porte e balconi sulla foto raddrizzata. Gira sul computer o sul telefono, senza Internet. Su 90 facciate mai usate per l'addestramento:

| | Trovati | Proposte giuste |
|---|---|---|
| Finestre | 84% | 91% |
| Porte | 65% | 78% |
| Balconi | 59% | 68% |

Sulle stesse foto la 0.2.1 trovava l'80% delle finestre, il 64% delle porte e il 50% dei balconi.

I bordi proposti hanno un errore tipico del 5% circa su larghezza e altezza: **controllali e correggili** prima di usare le superfici. La rete è stata addestrata anche con persiane e tapparelle chiuse simulate. Le finestre larghe possono essere divise in due.

Il modello è addestrato con [CMP Facade Database](https://cmp.felk.cvut.cz/~tylecr1/facade/) (R. Tyleček, R. Šára, CC BY-SA, parti «base» ed «extended») e con le [facciate di San Pietroburgo](https://github.com/Urban-Research-Lab/building-facades-advertising-dataset) di Urban Research Lab (CC0), partendo da MobileNetV2 di [timm](https://github.com/huggingface/pytorch-image-models) (Apache 2.0). Il file `riconoscimento.bin` è distribuito con licenza CC BY-SA. Gli script sono in `tools/riconoscimento`.

## Compilare

```
./gradlew :app:assembleGithubDebug
```

A ogni push su `main` GitHub Actions esegue i test, compila l'APK e prova l'app su tre emulatori: le schermate sono negli artefatti della build.

La variante `play` è per il Google Play Store e non contiene il link per le donazioni.

## Licenza

[MIT](LICENSE) © 2026 Marco Giannini - Marco's Box
