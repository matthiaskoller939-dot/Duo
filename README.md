# Duo

Claude und Gemini planen automatisch gemeinsam. Beim ersten Start entwerfen sie sich ihr Icon selbst.

## APK bekommen und aktualisieren
1. Repo auf GitHub hochladen (öffentlich), Branch `main`. Jeder Push baut automatisch eine APK und veröffentlicht sie unter "Releases".
2. Nutzer installieren die APK einmal. Danach meldet die App neue Versionen selbst: auf "Update" tippen, installieren, fertig.
   Beim ersten Mal fragt Android nach "Unbekannte Apps installieren" für Duo, einmal erlauben.

## Eigene APK (für jeden Nutzer)
1. Repo forken. Unter "Actions" die Workflows aktivieren.
2. In der App: Einstellungen, GitHub-Repo auf `deinname/Duo` setzen. Ein Push (oder "Run workflow") baut deine APK.
3. Mit einem GitHub-Token (Recht "Actions: Read and write") kann die App den Build per Knopf "Eigene APK bauen" selbst anstoßen.

## Hinweise
- API-Keys für Claude und Gemini trägt jeder Nutzer selbst in den Einstellungen ein. Sie bleiben nur auf dem Gerät.
- Der Signierschlüssel `app/duo-release.jks` liegt bewusst im Repo, damit Updates über alte Versionen passen. Nur für private Hobby-Nutzung gedacht.
- Lokal bauen: `./gradlew assembleRelease -PversionCode=1`
