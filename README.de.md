# GPS Ghost

[English](README.md) · [Aktuelle APK](https://github.com/LKWFahrer300KMH/GPS-Ghost/releases/latest)

Android-App für Standorttests ab Android 8 (API 26). Tippe auf die Karte, verschiebe die Markierung oder suche einen Ort. Mit dem Stern lassen sich benannte Favoriten auf dem Gerät speichern.

## Auf dem Handy starten

1. Öffne die [aktuelle Veröffentlichung](https://github.com/LKWFahrer300KMH/GPS-Ghost/releases/latest) und lade die APK unter **Assets** herunter.
2. Öffne die Datei auf deinem Android-Gerät. Falls Android danach fragt, erlaube die Installation für die App, mit der du die Datei geöffnet hast.
3. In den Entwickleroptionen des Handys unter **App für simulierte Standorte auswählen** die App **GPS Ghost** wählen und den Gerätestandort einschalten. Falls die Entwickleroptionen fehlen, unter **Über das Telefon** siebenmal auf **Build-Nummer** tippen. Die Menüpfade hängen vom Hersteller ab.
4. Einen Ort auswählen und **Simulation starten** antippen. Die Sitzung lässt sich unter ⓘ oder über die Benachrichtigung bewusst beenden. Beim Stoppen gibt die App die Testanbieter wieder frei. Andere Apps können bis zu ihrer nächsten Standortabfrage noch den letzten Wert anzeigen.

## Von der privaten Testversion wechseln

Die öffentliche App hat eine eigene App-ID. Beide Versionen können gleichzeitig installiert sein. Aktualisiere die bisherige Installation mit der privat signierten Umstiegsversion. Öffne in **GPS Ghost (Test)** die **Einstellungen → Daten exportieren**. Wähle anschließend in der öffentlichen App **Einstellungen → Daten importieren** und die gespeicherte JSON-Datei. Der Import ergänzt Favoriten und Zielsets und übernimmt die Simulationseinstellungen. Die Datei enthält lesbare Ortsdaten. Bewahre sie privat auf.

Wähle anschließend in den Entwickleroptionen die öffentliche App **GPS Ghost** aus. Prüfe deine Favoriten und Zielsets vor dem Entfernen der Testversion.

## Karten und Suche

Die Karte lädt die gerade sichtbaren OpenStreetMap-Kacheln über das Internet. Die lokale Städtesuche nutzt einen mitgelieferten GeoNames-Auszug. Für weitere Orte und Straßenadressen nutzt GPS Ghost den Android-Geocoder, sofern der Gerätehersteller diesen bereitstellt. Eine Adressanfrage kann an dessen Suchdienst übermittelt werden. Es werden keine API-Schlüssel, Abrechnungskonten oder kostenpflichtigen Dienste benötigt.

[Kartenbedingungen](https://operations.osmfoundation.org/policies/tiles/) · [Daten- und Lizenznachweise](app/src/main/assets/QUELLEN.txt)

## Standortsimulation

Ein vom Nutzer gestarteter Vordergrunddienst veröffentlicht den gewählten Punkt alle zwei Sekunden, während der Prozess ausgeführt wird. Android kennzeichnet ihn als Teststandort. Die App liest den echten Standort nicht aus. Android, Energiesparfunktionen oder ein manueller Stopp können den Dienst unterbrechen.

## Bewegung und Sprache

Startpunkt auswählen → **Bewegung planen** → Ziel antippen oder suchen → **Route berechnen**. Zur Auswahl stehen eine Straßenfahrt, eine direkte Verbindung und ein Flug. Die App zeigt die Strecke vor dem Start an. Der blaue Punkt ist die aktuelle simulierte Position. Am Ziel bleibt die Simulation dort aktiv, bis du sie beendest.

Für **Straßenfahrten** werden die ausgewählten Punkte nach Bestätigung einmalig per HTTPS an den [öffentlichen OSRM-Dienst von FOSSGIS](https://routing.openstreetmap.de/about.html) geschickt. Der Server kann Anfragen protokollieren. Bei einer Störung wird keine Straßenfahrt vorgetäuscht. Eine bereits geladene Route, die Luftlinie und ein Flug benötigen für ihre Wiedergabe kein Internet. Die zuletzt geplante Route bleibt lokal gespeichert. Beim **Flug** simuliert GPS Ghost einen Großkreisbogen mit steigender und sinkender Höhe, Richtung und Geschwindigkeit. Bei Start und Landung gilt die jeweils gewählte Basis- oder Geländehöhe. In den Einstellungen lassen sich Fahrgeschwindigkeit, Reisegeschwindigkeit und Reiseflughöhe wählen.

Die Oberfläche folgt der Gerätesprache. Deutsch ist enthalten, für andere Sprachen verwendet die App Englisch. Auf Android 13 und neuer kann die App-Sprache auch in den Systemeinstellungen gewählt werden.

## Überwachung und Schutz

Die bestätigte Zeitspanne läuft vom ersten bis zum letzten erfolgreichen Update der aktuellen Serie. Eine Lücke von mehr als 8,5 Sekunden, ein Fehler beim Setzen des Standorts oder ein erkannter Dienstneustart unterbricht die Serie. Die Internetanzeige ist getrennt davon. Eine fehlende Netzverbindung allein beendet keine vorbereitete Fahrt.

Die Simulation läuft in einem eigenen Vordergrunddienst-Prozess. Der Schutzdienst fordert nach einem Prozessverlust den Neustart derselben Sitzung an. Android kann den Neustart verzögern. Beim Öffnen versucht die App erneut, eine unterbrochene Sitzung wiederaufzunehmen. Während einer Störung ist außerdem **Erneut versuchen** verfügbar. Ohne Kill-Switch versucht er, ab der letzten bestätigten Position weiterzulaufen und eine neue Zeitspanne zu beginnen. Mit aktiviertem **Simulations-Kill-Switch** friert der Dienst den Routenfortschritt ein. Er prüft die Standortanbieter automatisch erneut und setzt die Bewegung nach einem bestätigten Update ab der letzten bestätigten Position fort. Eine bewusst gewählte neue Position übernimmt er beim nächsten erfolgreichen Update. Ein separater, gebundener Überwachungsprozess prüft den letzten bestätigten Zeitpunkt und versucht bei Unterbrechung die Testanbieter zu deaktivieren. Bei erteilter Benachrichtigungsfreigabe erscheint eine Warnung mit einem direkten Weg zu den Standorteinstellungen. Der CPU-Wachhaltemodus gilt nur für die laufende Sitzung und erhöht den Stromverbrauch.

**Eine normale Installation darf den Gerätestandort nicht systemweit ausschalten.** Andere Apps können echte oder zwischengespeicherte Positionen sehen. Für geräteweites Ausschalten muss der Nutzer den Android-Standortschalter betätigen. Bei erzwungenem Stopp, ausgeschaltetem Gerät oder vollständigem Tiefschlaf ist kein sofortiger Eingriff garantiert. Ein bewusster Stopp gibt die Testanbieter wieder frei. Einstellungen werden auch während einer Sitzung übernommen.

## Zielsets, Standortwechsel und Höhe

Über **Zielsets** öffnest du deine eigenen Reiserouten. Favoriten und selbst erstellte Zielsets aus Ortspunkt 1.2 bleiben beim Update erhalten.

Während einer Sitzung kannst du auf die Karte tippen, einen Favoriten auswählen oder nach einem Ort suchen. Mit **Hierher wechseln** wird der Punkt zum neuen festen Standort derselben Sitzung. Eine laufende Fahrt endet am gewählten Punkt. Der Sitzungstimer läuft weiter, solange die Standortanbieter die Updates bestätigen.

Unter **Einstellungen → Basishöhe (GPS)** lässt sich die manuelle Höhe (−500 bis 9000 m relativ zum WGS84-Ellipsoid) ändern. **Geländehöhe verwenden** schätzt die Bodenhöhe für jede simulierte Position aus einem mitgelieferten globalen Raster. Es benötigt weder Internet noch einen API-Schlüssel. Die Rasterweite beträgt 5 Bogenminuten (in Nord-Süd-Richtung rund 9 km), die Ausgangsdaten sind regional gröber. Die Schätzung kann besonders in Gebirgen, an Küsten und auf kleinen Inseln von der örtlichen Höhe abweichen. Über dem Ozean gilt Meereshöhe. Für die GPS-Ausgabe rechnet GPS Ghost die geschätzte Meereshöhe mit dem EGM96-Geoid auf WGS84 um. Beim Flug addiert die App das Höhenprofil. Beide Höhen stehen während der automatischen Simulation unter ⓘ.

**Bewegung planen** steht auch in einer laufenden Sitzung zur Verfügung. Während du Ziel und Bewegungsart auswählst und die Vorschau prüfst, läuft die bisherige Simulation weiter. **Bewegung starten** übernimmt die neue Strecke. Bei Luftlinie und Flug beginnt sie an der zuletzt bestätigten Position. Straßenrouten und gespeicherte Touren verwenden ihren geplanten Startpunkt. Du kannst ebenfalls ein Zielset öffnen, einen festen Ort übernehmen oder unter ⓘ die aktuelle Position halten.

Unter **Set erstellen** kannst du 2 bis 64 mit dem Stern gespeicherte Orte auswählen. Die Liste bietet Flug oder direkte Verbindung, Zufallsreihenfolge und Wiederholung. Eine zufällige Runde besucht jeden enthaltenen Ort einmal. Die Schleife schließt vom letzten Ziel zum ersten auf. Bei einer einmaligen Tour bleibt die Simulation am letzten Ziel aktiv. Die Vorschau zeigt die erste bzw. fortgesetzte Etappe. Mit **Bewegung starten** beginnt die Wiedergabe. Erreichte Ziele und die letzte bestätigte Position werden lokal gespeichert. Beim erneuten Öffnen eines Sets bietet die App Fortsetzen und Neustart an. Bei einer einzelnen vorbereiteten Strecke kann die App die gespeicherte Geometrie abwechselnd vorwärts und rückwärts durchlaufen.

Auf Geräten mit Google Play-Diensten aktiviert GPS Ghost deren offiziellen Testmodus. Beim Start fragt Android nach dem ungefähren Standort. **Während der Nutzung der App** genügt. Die Berechtigung ermöglicht das Senden der simulierten Position während der sichtbaren Vordergrunddienst-Sitzung. GPS Ghost ruft den tatsächlichen Standort nicht ab. Der Timer zählt bestätigte Updates der verfügbaren Android-Anbieter und, wenn installiert, des Play-Standortdienstes. Ohne installierte Play-Dienste benutzt GPS Ghost die Android-Anbieter. Über das ⓘ in der Kopfzeile öffnest du die Verbindungsinfo. Dort stehen Betriebsart, bestätigte Zeitspanne, Unterbrechungen, letzte Position, Höhe und verwendete Anbieter. Alle Zielsets und gespeicherten Strecken laufen ohne Internet.

[Google-Dokumentation zum Standort-Testmodus](https://developers.google.com/android/reference/com/google/android/gms/location/FusedLocationProviderClient#setMockMode(boolean))
