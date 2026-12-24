# NovaGuard – Anticheat für Paper 1.21.11

## 1. Jar mit GitHub bauen
1. Auf github.com ein neues Repository anlegen.
2. ZIP entpacken und **den Inhalt** (nicht den Ordner selbst) hochladen:
   "Add file" → "Upload files" → alles reinziehen → "Commit changes".
3. Prüfen, ob die Datei `.github/workflows/build.yml` mit hochgeladen wurde.
   Falls nicht: "Add file" → "Create new file", als Name genau
   `.github/workflows/build.yml` eintippen und den Inhalt reinkopieren.
4. Oben auf **Actions** → "Plugin bauen" → auf den grünen Lauf klicken.
5. Unten bei **Artifacts** `NovaGuard-jar` herunterladen, entpacken.
6. Die `.jar` in den `plugins`-Ordner vom Server legen und neu starten.

## 2. Rechte mit LuckPerms
```
/lp creategroup mod
/lp group mod permission set novaguard.alerts true
/lp group mod permission set novaguard.admin true
/lp user DeinName parent add mod
```
| Recht | Wirkung |
|---|---|
| `novaguard.alerts` | bekommt die Meldungen (OPs automatisch) |
| `novaguard.admin` | `/ng info`, `tp`, `reset`, `reload` |
| `novaguard.bypass` | wird **nicht** geprüft |

Achtung: Wer bei LuckPerms `*` hat, hat auch `bypass`. Zum Testen:
`/lp user DeinName permission set novaguard.bypass false`

## 3. Was geprüft wird
Fly, Speed, NoFall, Jesus, Timer, Reach, KillAura (Blickwinkel, durch Wände,
mehrere Ziele), AutoClicker, FastBreak, Block-Reichweite, Nuker, FastPlace,
Scaffold, viele Erze (X-Ray Verdacht).

### Grabweg-Analyse
Bei Diamant, Antikem Schrott und Smaragd wird bewertet (0 bis 100 %):
- wie wenige Steine zwischen zwei Adern abgebaut wurden
- ob zum Erz abgebogen oder senkrecht darauf zu gegraben wurde
- ob die Ader versteckt war (Erze aus offenen Höhlen zählen nicht als verdächtig)

Der Wert steht in der Erz-Meldung und in `/ng info`. Ab 70 % kommt eine eigene
Meldung. Er ist ein Hinweis und kein Beweis, also selbst nachschauen.

### Anti-Xray
Beim ersten Start schaltet NovaGuard das Anti-Xray von Paper ein (engine-mode 2),
in `config/paper-world-defaults.yml` und in der `paper-world.yml` von Nether und End.
Von geänderten Dateien bleibt eine Sicherung `*.novaguard-backup`.
**Danach den Server einmal neu starten** (nicht `/reload`).

### Anti-ESP
Spieler, die man nicht sehen kann, werden nicht an den Client geschickt.
- Sie fehlen in der Zeit auch in der Tab-Liste.
- Namensschilder sieht man nicht mehr durch Wände.
- Mobs und Items werden nicht versteckt.
- Kisten werden nur versteckt, wenn sie komplett eingebaut sind.
- Bei sehr vielen Spielern `check-every-ticks` erhöhen.

## 4. Befehle
`/ng alerts`, `/ng info <Spieler>`, `/ng tp <Spieler>`, `/ng reset <Spieler>`, `/ng reload`, `/ng antixray`

## 5. Gut zu wissen
- Es wird niemand automatisch gekickt oder gebannt. Wer das will, trägt in der
  `config.yml` bei einem Check `punish-vl` und `punish` ein.
- Bei Fehlalarmen die Grenzwerte in `config.yml` erhöhen oder den Check ausschalten.
- Plugins wie VeinMiner oder TreeFeller können Nuker-/Erz-Meldungen auslösen.
