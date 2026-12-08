> [!CAUTION]
> **Warnung:** Sämtliche Zusätze und experimentelle Funktionen (einschließlich Sprach-Anruf per `ACTION_CALL`, `CALL_PHONE` und `READ_CONTACTS`) können zu Fehlern, Abstürzen oder unerwünschtem Verhalten führen.

# BetterAutoDE

Deutsche Anpassung und Erweiterung des Car-Launchers **BetterAuto** (Kotlin & Jetpack Compose).

## Enthalten in BetterAutoDE (Stand v0.4.9)

* **Bevorzugte Navigations-App:** Startet die ausgewählte Navigations-App – inklusive Auswahl-Overlay (u. a. per Long-Press und Map-Rail-Button) sowie Filterung auf Navigations-Apps.
* **Benachrichtigungen & WhatsApp vorlesen:** Liest eingehende Benachrichtigungen (inklusive WhatsApp) auf Deutsch vor, unterstützt Sprachantworten (`de-DE`) und bietet ein kompakteres Banner.
* **Sprach-Anruf (`ACTION_CALL`):** Startet Anrufe per Name (Kontaktsuche) oder Nummer über `ruf`, `rufe`, `anrufen` oder `call` (erfordert `CALL_PHONE` und `READ_CONTACTS`; noch experimentell).
* **Start-Audio beim Öffnen:** Spielt beim Öffnen eine Start-MP3 ab (ohne blockierenden Audio-Fokus) und beachtet `startOnHome` beim Start auf dem `HOME`-Screen.
* **App-Sortierung & Bedienbarkeit:** Sortierfunktion im Apps-Screen, Erhalt von Einträgen anderer App-Gruppen beim Umsortieren sowie übersetzte Bedienelemente (z. B. „Zurücksetzen“).
* **Navigations-App & Einstellungen:** Auswahl und Start der bevorzugten Navigations-App unter `SettingsCategory.APPS` („Navi-App“) mit Fallback auf `Section.HOME`.
* **Sicherheit & Stabilität:** Verschlüsselung des Gemini-API-Keys in `BuildConfig` sowie Bereinigung von Audio- und Build-/Klammerfehlern.

## Berechtigungen & Sprachbefehle

* **Benachrichtigungszugriff:** Erforderlich für das Vorlesen eingehender Benachrichtigungen (inkl. WhatsApp) sowie für Sprachantworten (`de-DE`).
* **Telefon & Kontakte (`CALL_PHONE`, `READ_CONTACTS`):** Erforderlich für direkte Sprach-Anrufe per `ACTION_CALL` (z. B. *„Ruf Max an“*, *„Anrufen 01701234567“*, *„Call Anna“*).
* **Hinweis zu Berechtigungen:** Ohne erteilte Laufzeitberechtigungen schlagen direkte Anrufe oder Kontaktsuchen fehl.

## Fahrzeug & Nutzung

* **Einsatz im Fahrzeug:** Als Car-Launcher bzw. Ergänzung im Zusammenspiel mit Android Auto gedacht – Bedienung während der Fahrt möglichst über Sprachbefehle oder kurze Interaktionen halten.
* **Hinweis:** Experimentelle Funktionen wie Sprach-Anrufe (`ACTION_CALL`) oder Sprachantworten (`de-DE`) können je nach Gerät, Berechtigungen und Audio-Routing variieren.

## Download

Den aktuellen Stand gibt es als APK direkt unter den Releases:
`BetterAutoDE-v0.4.9.apk`

## Aktuelle Änderungen & Extras (`wip-nav-cleanup` / `v0.4.11-wip`)

- **Menü-Reihenfolge (`SettingsCatalog.kt`):** `SettingsCategory.NAVIGATION` (bevorzugte Navi-App) steht im Einstellungsmenü als eigener Punkt direkt unter **Musik** (`SettingsCategory.MUSIC`).
- **Gemini & lokale Fahraktionen:** Allgemeine Fragen, Nachfragen, Unterhaltungen sowie Uhrzeit, Wetter und Kalender laufen über Gemini, während zeitkritische Fahraktionen (`still`/`stopp`, `nochmal`, `antworte ...`, `navigiere ...` inkl. `normalizeNavDestination` für Ziele wie `Arbeit` und `Zuhause` sowie `ruf ... an`) lokal bleiben.
- **Benachrichtigungen & Sprachnachrichten:**
  - `zIndex` schützt den `NotificationBanner` vor Überdeckung.
  - Buttons für Vorlesen (`CarIcons.Play`) und Antworten (`CarIcons.Mic`) im Banner.
  - Erkennung und Ansage von Sprachnachrichten sowie Audio-/Dauer-Hinweisen (`VoiceDurationRegex` nach den Imports) auch ohne reinen Text.
- **Medien, Navi-Widget & Audio-Stabilität:**
  - Sofortiger Platzhalter-`Track` beim Öffnen einer Musik-App und Bevorzugung der zuletzt benutzten App (`recentApps.firstOrNull()`) bei Session-Wechseln in `NowPlaying.kt`.
  - **Fokus-Entprellung (`AudioSinkChannel`):** Verzögert `NowPlaying.pause()` bei Medien-Fokusverlust um `250 ms` und bricht ab, wenn der Fokus sofort zurückkehrt (`GAIN`).
  - **Verzögertes Öffnen im `MapsWidget`:** Startet `PhoneAppDisplay.open(targetPkg)` nach `180 ms` Verzögerung mit Navi-App-Namen als Platzhalter bis zum ersten Karten-Frame.
  - **Niedrigere Worker-Priorität (`PhoneAppDisplay`):** Der `phone-apps`-Single-Thread-Executor läuft mit `Thread.NORM_PRIORITY - 1`, um UI- und Audiopfad bei Display-Aktionen weniger zu stören.
- **UI-Übergänge, Wetter & Build:**
  - `AnimatedContent` in `LauncherRoot` und `SettingsScreen` verzichtet auf `scaleIn`; `rowFocus` ist mit `remember(categories)` an die Kategorien gebunden.
  - Weawow (`com.weawow`) als Wetterquelle in `WeatherProviders.kt` ergänzt.
  - Debug-APK-Builds mit `./gradlew assembleDebug --no-daemon` und Upload nach `v0.4.11-wip`.
## WIP / Navigation & Voice (v0.4.11-wip)
- Menüreihenfolge angepasst (`Bevorzugte Navi-App` direkt unter `Musik`).
- `PhoneAppDisplay`-Worker-Priorität auf `Thread.NORM_PRIORITY` gesetzt und doppelte `MapsWidget`-Starts entfernt.
- `GeminiVoice` prüft leere Ziele, nutzt ausgelagerte Regex-Konstanten, öffnet bei bevorzugter Navi-App zuerst `PhoneAppDisplay` + `Section.PHONE_APP` vor dem `ACTION_VIEW`-Intent und fängt `SpeechRecognizer`-Fehler `11` mit einem einmaligen Neuversuch ab.
- Wake-Words um **Jarvis**, **Bohne**, **Mokka**, **Auto**, **Gemini** und **Assistent** (inkl. `hey`/`ok`-Varianten) erweitert.
