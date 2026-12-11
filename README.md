# MoDisplayColor

Android-App (Kotlin, ohne Fremdbibliotheken), die einen frei wählbaren Farbfilter über das ganze Display legt – gedacht vor allem, um stark eingefärbte Filme und Videos in Apps ohne eigene Farbeinstellung (z. B. Videoplayer, ARD Mediathek) abzumildern.

## Funktionen
- Farb-Vorlagen: Farben dämpfen (neutrales Grau), Nachtlicht, Sepia, Rot, Gelb, Grün, Blau, Violett, Nur dunkler
- Eigene Farbe per Rot/Grün/Blau-Regler
- Farbstärke (0–100 %) und Abdunkeln (0–90 %, nie komplett schwarz); ab Android 12 max. 80 % Deckkraft, damit Berührungen durchgehen
- **Wo färben?** Überall · nur in ausgewählten Apps · überall außer in ausgewählten Apps (offene App wird über den Nutzungszugriff erkannt)
- Kachel „Farbfilter“ in den Schnelleinstellungen
- Startet nach Neustart automatisch wieder (abschaltbar)

Bewusst **ohne Bedienungshilfe**: Apps mit Bedienungshilfe-Dienst werden beim Installieren außerhalb des Play Stores von Google Play Protect als riskant gemeldet oder blockiert.

## Bauen
GitHub Actions („APK bauen“) baut bei jedem Push auf `main`:
- Artifact `MoDisplayColor-APK`
- Release `latest` mit `MoDisplayColor.apk`

Lokal: `gradle :app:assembleRelease` (Android SDK nötig).

## Hinweis Play Store
Für den Store vorher einen eigenen Upload-Schlüssel als GitHub Secret einrichten – `signing/mofilter.jks` ist nur ein Entwicklungsschlüssel.
