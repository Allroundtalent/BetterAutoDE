> [!CAUTION]
> **Warnung:** Sämtliche Zusätze und experimentelle Funktionen (einschließlich Sprach-Anruf per `ACTION_CALL`, `CALL_PHONE` und `READ_CONTACTS`) können zu Fehlern, Abstürzen oder unerwünschtem Verhalten führen. Der Sprach-Anruf ist noch experimentell und kann fehlerbehaftet sein.

> [!CAUTION]
> **Warnung:** Sämtliche Zusätze und experimentelle Funktionen (einschließlich Sprach-Anruf per `ACTION_CALL`, `CALL_PHONE` und `READ_CONTACTS`) können zu Fehlern, Abstürzen oder unerwünschtem Verhalten führen.

# BetterAutoDE

Deutsche Anpassung und Erweiterung des Car-Launchers **BetterAuto** (Kotlin & Jetpack Compose).

## Enthalten in BetterAutoDE (Stand v0.4.9)

* **Bevorzugte Navigations-App:** Startet die ausgewählte Navigations-App mit automatischem Fallback auf die integrierte Navigation – inklusive Auswahl-Overlay (u. a. per Long-Press und Map-Rail-Button) sowie Filterung auf Navigations-Apps.
* **Benachrichtigungen & WhatsApp vorlesen:** Liest eingehende Benachrichtigungen (inklusive WhatsApp) auf Deutsch vor, unterstützt Sprachantworten (`de-DE`) und bietet ein kompakteres Banner.
* **Start-Audio beim Öffnen:** Spielt beim Start des Launchers eine Start-MP3 ab (ohne blockierenden Audio-Fokus) und respektiert `startOnHome` auf dem `HOME`-Screen.
* **App-Sortierung & Bedienbarkeit:** Sortierfunktion im Apps-Screen, Erhalt von Einträgen anderer App-Gruppen beim Umsortieren sowie übersetzte Bedienelemente (z. B. „Zurücksetzen“).
* **Karten-Widget & Einstellungen:** Kompaktes `MapWidget` mit Anzeige der bevorzugten Navigations-App und angepassten Einstellungsbereichen.
* **Sicherheit & Stabilität:** Verschlüsselung des Gemini-API-Keys in `BuildConfig` sowie Bereinigung von Audio- und Build-/Klammerfehlern.

## Download

Den aktuellen Stand gibt es als APK direkt unter den Releases:
`BetterAutoDE-v0.4.9.apk`

- **Sprach-Anruf (`ACTION_CALL`):** Direktanruf per Name (Kontaktsuche) oder Nummer über `ruf`/`rufe`/`anrufen`/`call` (erfordert `CALL_PHONE` und `READ_CONTACTS`). **Hinweis:** Noch experimentell und kann fehlerbehaftet sein.
