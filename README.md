# MoDisplayColor

Android-App (Kotlin, ohne Fremdbibliotheken), die einen frei wählbaren Farbfilter dauerhaft über das ganze Display legt.

## Funktionen
- Farb-Vorlagen: Rot, Nachtlicht, Sepia, Gelb, Grün, Blau, Violett, Nur dunkler
- Eigene Farbe per Rot/Grün/Blau-Regler
- Farbstärke (0–100 %) und Abdunkeln (0–90 %, nie komplett schwarz)
- Zwei Modi:
  - **Bedienungshilfe (empfohlen):** deckt alles ab, inkl. Statusleiste, Navigationsleiste, Sperrbildschirm; volle Stärke; läuft ohne Dauer-Benachrichtigung. Liest keine Bildschirminhalte.
  - **Overlay-Berechtigung:** Vordergrunddienst mit Benachrichtigung; Stärke auf 80 % begrenzt (Android 12+ lässt sonst keine Berührungen durch).
- **Auto-Pause:** In Banking-, TAN-, Bezahl- und Krypto-Apps (automatisch erkannt am Paketnamen oder selbst ausgewählt) wird der Filter ausgeblendet, mit Benachrichtigung „Farbfilter pausiert“ und dem Knopf „Hier trotzdem filtern“. Schaltest du den Filter in einer App über die Kachel aus, bietet eine Benachrichtigung an, dort künftig automatisch zu pausieren. Die Vordergrund-App wird über die Bedienungshilfe erkannt, im Overlay-Modus über den Nutzungszugriff.
- Kachel „Farbfilter“ in den Schnelleinstellungen
- Startet nach Neustart automatisch wieder (abschaltbar)

## Bauen
GitHub Actions („APK bauen“) baut bei jedem Push auf `main`:
- Artifact `MoDisplayColor-APK`
- Release `latest` mit `MoDisplayColor.apk`

Lokal: `gradle :app:assembleRelease` (Android SDK nötig).

## Hinweis Play Store
Apps mit Bedienungshilfe-Dienst brauchen im Play Store eine Begründung (Accessibility-Deklaration). Für den Store vorher einen eigenen Upload-Schlüssel als GitHub Secret einrichten – `signing/mofilter.jks` ist nur ein Entwicklungsschlüssel.
