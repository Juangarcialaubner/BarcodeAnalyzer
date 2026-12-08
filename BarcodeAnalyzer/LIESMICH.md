# Barcode Analyzer (Android)

Scannt Barcodes mit der Kamera oder aus einem Bild und zeigt:
- **Typ** (QR, Data Matrix, Aztec, PDF417, EAN-13/8, UPC, Code 128/39/93, ITF, Codabar, GS1 DataBar …)
- **Invertiert ja/nein** (helle Striche auf dunklem Grund)
- Ausrichtung, Fehlerkorrektur-Stufe (QR), Symbologie-ID, Land (EAN), Inhalt

So wird „invertiert“ erkannt: Das Bild wird erst normal gelesen. Klappt das nicht,
wird es invertiert und neu gelesen. Gelingt nur der zweite Versuch, ist der Code invertiert.

## APK bauen – Variante A: Android Studio
1. Ordner in Android Studio öffnen („Open“), Gradle-Sync abwarten.
2. Menü **Build → Build App Bundle(s)/APK(s) → Build APK(s)**.
3. APK liegt in `app/build/outputs/apk/debug/app-debug.apk`.

## APK bauen – Variante B: ohne eigene Installation (GitHub)
1. Neues GitHub-Repository anlegen und den kompletten Ordnerinhalt hochladen
   (inkl. des versteckten Ordners `.github`).
2. Reiter **Actions** → Workflow „APK bauen“ läuft automatisch (ca. 5 Min.).
3. Im fertigen Lauf unten unter **Artifacts** `BarcodeAnalyzer-apk` herunterladen.

## Installieren
APK aufs Handy kopieren, antippen, „Installation aus unbekannten Quellen“ erlauben.
Mindestens Android 7.0.
