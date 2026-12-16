# Denn's Launcher für Fire TV

Ein eigener Startbildschirm für Fire TV, dazu der **Launcher Manager** für Windows und Android,
der alles per WLAN (ADB) einrichtet.

**Fertige Dateien:** siehe [Releases](../../releases/latest) · **Anleitung:** [ANLEITUNG.md](ANLEITUNG.md)

## Funktionen
- Apps verschieben, ausblenden, installieren und deinstallieren
- Hintergrund ändern (Vorlagen oder eigenes Bild)
- Launcher aktivieren, deaktivieren und vollständig entfernen
- [Denn's IPTV APP](https://github.com/Cooper81/Denn-s-IPTV) in der neuesten Version installieren

## Grenzen
- Die Home-Taste lässt Amazon nicht auf jedem Gerät umleiten. Wo es klappt, geschieht das per
  Bedienungshilfe-Dienst mit ca. 5 Sekunden Verzögerung. Sonst startet man den Launcher aus der App-Liste.
- *Anzeige & Töne* und *Barrierefreiheit* lassen sich nicht aus dem Launcher heraus öffnen.
- Denn's IPTV APP braucht Android 7 oder neuer.

## Aufbau
| Ordner | Inhalt |
|---|---|
| `launcher-android/` | Der Launcher (Kotlin) |
| `manager-android/` | Launcher Manager fürs Handy |
| `windows/` | Launcher Manager und Installer für Windows (C#) |
| `art/` | Logos, Icon-Erzeugung, Gesamt-Build |

## Selbst bauen
Benötigt: Windows, JDK 17, Android SDK (API 34), Gradle 8.2.

1. In `launcher-android/` und `manager-android/` je eine `local.properties` mit `sdk.dir=...` anlegen.
2. In `launcher-android/`: `gradle assembleRelease`, die APK als `apk/launcher.apk` und als
   `manager-android/app/src/main/assets/launcher.apk` ablegen.
3. In `manager-android/`: `gradle assembleRelease`.
4. Im Projektordner: `.\build.ps1` erzeugt `dist\DennLauncher-Setup.exe`.

Ohne eigenen Signaturschlüssel (`signing/keystore.properties`) wird mit dem Debug-Schlüssel signiert.
`art/build-all.ps1` erledigt alles in einem Schritt, erwartet aber JDK, SDK und Gradle unter `tools/`.
