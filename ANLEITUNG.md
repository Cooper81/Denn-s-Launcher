# Denn's Launcher für Fire TV

Ein eigener Startbildschirm für dein Fire TV: Apps verschieben, ausblenden, installieren und
deinstallieren, Hintergrund ändern. Dazu der Manager für Windows oder Android-Handy, der alles per WLAN einrichtet.

## Was du brauchst
- Windows-PC **oder** Android-Handy (ab Android 7), und das Fire TV im **gleichen WLAN**
- Am Fire TV: *Einstellungen → Mein Fire TV → Info* – siebenmal auf den Gerätenamen klicken.
  Danach unter *Entwickleroptionen*: **ADB-Debugging** und **Apps unbekannter Herkunft** einschalten.
- Die IP-Adresse des Fire TV: *Einstellungen → Mein Fire TV → Info → Netzwerk*

## Installation mit dem Windows-PC
1. `DennLauncher-Setup.exe` starten. Windows meldet evtl. „Der Computer wurde durch Windows geschützt“,
   weil die Datei nicht signiert ist: **Weitere Informationen → Trotzdem ausführen**.
2. Den Manager öffnen, IP-Adresse eintragen, **Verbinden**. Am Fire TV die Anfrage mit
   **Immer zulassen** bestätigen. Beim ersten Start fragt der Manager, ob er ADB (ca. 7 MB, von Google) laden darf.
3. **Launcher installieren / aktualisieren**.
4. Optional: **Denn's IPTV APP installieren** – lädt immer die neueste Version von GitHub.
5. Optional: **Launcher aktivieren** (siehe unten).

## Installation mit dem Android-Handy
1. `DennLauncherManager-Handy.apk` aufs Handy kopieren und antippen. Falls Android fragt:
   **Installation aus dieser Quelle zulassen**.
2. App öffnen, IP-Adresse des Fire TV eintragen, **Verbinden**. Am Fire TV die Anfrage mit
   **Immer zulassen** bestätigen.
3. **Launcher installieren / aktualisieren**. Der Launcher ist in der App schon enthalten.
4. Optional: **Denn's IPTV APP installieren** und **Launcher aktivieren** (siehe unten).

Die Meldungen der App stehen unten im schwarzen Feld.

## Launcher öffnen
Der Launcher steht in der Apps-Liste des Fire TV als „Denn's Launcher“.

Mit **Launcher aktivieren** versucht der Manager (PC oder Handy), die Home-Taste auf den Launcher umzulenken.
Das lässt Amazon nicht auf jedem Gerät zu:
- Manche Geräte (z. B. Fire TV Cube) leiten nach der Home-Taste um, mit ca. 5 Sekunden Verzögerung.
- Andere (z. B. ältere Fire TV Sticks) erlauben es nicht. Dort startest du den Launcher selbst aus der Apps-Liste.
- Rückgängig machen: **Launcher deaktivieren**. Komplett entfernen: **Launcher komplett entfernen**.

## Bedienung im Launcher
- Menü-Taste (oder OK lange drücken) auf einer App: Öffnen, Verschieben, Ausblenden, Deinstallieren, App-Info.
- Verschieben: Pfeiltasten, OK speichert.
- Ausgeblendete Apps wieder einblenden: Regler-Symbol oben rechts.
- Hintergrund und Animation: Bild-Symbol oben, **Links/Rechts** wechselt zwischen den beiden Seiten.
- Am PC geht das im Manager über **Design & Effekte …**, am Handy über **Hintergrund & Animationen …**.
  Eigene Bilder schickst du mit **Eigenes Bild …**.

## Denn's Apps
Im Manager (PC oder Handy) installieren die Buttons unter **Denn's Apps** die neueste Version von
Denn's IPTV und Denn's Downloader auf dem Fire TV. Beide brauchen Android 7 oder neuer.

## App von einer Adresse installieren
Am Fire TV: Plus-Symbol oben → **App von URL installieren**. Im Manager (PC oder Handy) gibt es den Button
mit demselben Namen. Die Adresse muss mit https beginnen und direkt auf eine APK zeigen.
Installiere nur Apps aus Quellen, denen du vertraust.

## Hinweise
- Der Launcher sammelt keine Daten. Er fragt nur bei GitHub nach neuen Versionen.
- Updates: Launcher und Manager melden sich selbst, zeigen was neu ist und laden die neue Version
  nach deiner Bestätigung. Die Suche gibt es auch von Hand („Nach Updates suchen“).
- Zum Update einfach erneut **Launcher installieren / aktualisieren** klicken.
- Die Home-Weiterleitung nutzt einen Bedienungshilfe-Dienst von Android. Er liest nur den Namen der
  vordersten App, keine Inhalte.
