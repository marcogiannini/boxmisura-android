<h1 align="center">BoxMisura per Android</h1>

**Misura superfici e dimensioni di una facciata a partire da una foto.** È la versione per telefono di [BoxMisura](https://github.com/marcogiannini/boxmisura) per Windows, macOS e Linux: i progetti `.boxmisura` si aprono su entrambi, così puoi iniziare sul posto e finire al computer.

Creato da **Marco Giannini** – [Marco's Box](https://www.marcosbox.com) · [info@marcosbox.com](mailto:info@marcosbox.com)

## Come si usa

1. Scatta la foto il più possibile di fronte, oppure sceglila dalla galleria.
2. **Piano:** tocca i 4 angoli di un rettangolo sulla facciata. Tieni premuto per mirare con la lente, solleva per confermare.
3. **Misure note:** indica e scrivi due misure prese sul posto, una orizzontale e una verticale.
4. **Elementi:** disegna facciata, finestre, porte e balconi.
5. **Risultati:** superficie lorda, aperture e superficie netta. Condividi in PDF, DXF, CSV o PNG.

Le misure servono per computi preliminari e preventivi: non sostituiscono il rilievo sul posto quando serve precisione.

## Caratteristiche

- Android 8 o successivo, italiano e inglese, tema scuro e chiaro.
- Nessun permesso e nessuna connessione a Internet: vedi [PRIVACY.md](PRIVACY.md).
- Kotlin con le viste di Android, senza librerie esterne.

## Compilare

```
./gradlew :app:assembleGithubDebug
```

A ogni push su `main` GitHub Actions esegue i test, compila l'APK e prova l'app su tre emulatori: le schermate sono negli artefatti della build.

### Firma dell'APK

La Release viene pubblicata solo se nel repository ci sono i segreti `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` e `ANDROID_KEY_PASSWORD`, gli stessi delle altre app. Senza, l'APK è firmato con la chiave di prova e resta tra gli artefatti.

Per una nuova versione: cambia `versionName` e `versionCode` in `app/build.gradle.kts` e aggiungi le note in `.github/release-notes/vX.Y.Z.md`.

La variante `play` è per il Google Play Store e non contiene il link per le donazioni.

## Licenza

[MIT](LICENSE) © 2026 Marco Giannini - Marco's Box
