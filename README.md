# Leseratte

Ein deutsches Wortpuzzle-Spiel für Android-Tablets (und Smartphones) im gemütlichen Bibliotheks-Stil – inspiriert von klassischen Buchstabenraster-Wortspielen. Komplett offline, kostenlos und werbefrei.

## Download (APK)

Die fertige, signierte Android-App findest du rechts unter **[Releases](../../releases)**.

### Installation auf Android
1. Lade die aktuelle `Leseratte-v1.0.apk` unter **Releases** herunter.
2. Öffne die Datei im Dateimanager deines Geräts.
3. Erlaube bei Bedarf einmalig die Installation aus dieser Quelle (*Einstellungen → Aus dieser Quelle zulassen*).
4. Falls Google Play Protect eine Standard-Warnung für Apps außerhalb des Play Stores anzeigt, wähle **Weitere Details → Trotzdem installieren**.

## Features

* **Versetztes 7-Spalten-Buchstabenraster** (6 Nachbarn pro Stein) mit Punktwerten nach Buchstaben-Schwierigkeit und `Qu`-Kombistein.
* **Bonussteine & Gefahren:** Goldene Käsesteine, Beeren- und Kristallsteine für lange Wörter – sowie verfaulte Steine, die bei zu vielen kurzen Wörtern erscheinen und bei Erreichen der untersten Zeile eine „Letzte Chance“ vor dem Game Over auslösen.
* **Level-System & Outfits:** Steige durch Punkte im Level auf, schalte neue klassische Bibliotheks-Outfits für die Leseratte frei und erfülle Level-Up-Wortmissionen für Bonuspunkte.
* **Komplett offline:** Großes deutsches Wörterbuch im kompakten binären DAWG-Format direkt in der App sowie eigene Soundeffekte mit Stummschalt-Funktion.
* **Tablet-optimiert:** Angepasstes Layout für Quer- und Hochformat ab Android 8.0 (API 26) bis Android 16 (API 36).

## Selbst kompilieren

1. Repository klonen und in **Android Studio** öffnen.
2. Gradle-Sync abwarten und das Projekt über **Build** kompilieren.
3. Optionales Neugenerieren der Assets:
   * Wörterbuch: `scripts/build_dictionary.py` (benötigt `de_DE_frami.dic` und `de_DE_frami.aff` im Ordner `scripts/raw_dicts/`).
   * Soundeffekte: `scripts/generate_sounds.py`.

## Wörterbuch & Quellenangaben

Das kompilierte deutsche Wörterbuch (`app/src/main/assets/dictionary_de.bin`) sowie die Missionswortliste (`app/src/main/assets/mission_words.txt`) basieren auf dem deutschen Hunspell-Wörterbuch **`de_DE_frami`** (ursprünglich aus dem Projekt **igerman98** von Björn Jacke, verteilt über die [LibreOffice Dictionaries](https://github.com/LibreOffice/dictionaries)).

* **Urheber der Wörterbuch-Daten:** Björn Jacke / igerman98-Mitwirkende
* **Lizenz der Wörterbuch-Daten:** GNU General Public License (GPL v2 / GPL v3)

*(Hinweis: Das App-Icon wurde KI-gestützt erstellt; alle Spielgrafiken im Spiel werden prozedural über Jetpack Compose Canvas gezeichnet und alle Soundeffekte per Python-Skript synthetisiert.Die komplette App ist Ki generiert. )*

## Lizenz

Dieses Projekt steht unter der **GNU General Public License v3.0 (GPL-3.0)** – siehe [LICENSE](LICENSE) für Details.
