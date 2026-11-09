# Architecture de Chessalizer

Chessalizer est une application **Spring Boot 4 / Java 25** qui reçoit une partie d'échecs au
format PGN, la fait analyser coup par coup par le moteur **Stockfish**, et classe chaque coup
(théorique, meilleur coup, bon, imprécision, erreur, gaffe). Elle reconnaît aussi l'ouverture
jouée grâce à une base de théorie embarquée, et découpe la partie en phases (ouverture, milieu
de jeu, finale) selon la théorie et le matériel.

- [1. Vue d'ensemble](#1-vue-densemble)
- [2. Liaisons avec l'extérieur](#2-liaisons-avec-lextérieur)
- [3. Organisation du code](#3-organisation-du-code)
- [4. Déroulement d'une analyse](#4-déroulement-dune-analyse)
- [5. Les classes une par une](#5-les-classes-une-par-une)
- [6. Configuration](#6-configuration)
- [7. Tests](#7-tests)
- [8. Limites connues](#8-limites-connues)

---

## 1. Vue d'ensemble

```mermaid
flowchart LR
    U["Navigateur<br/>(page index.html)<br/>ou curl"] -- "HTTP POST /api/analysis<br/>PGN en texte" --> APP

    subgraph APP["Application Chessalizer (JVM, port 8080)"]
        WEB["web<br/>AnalysisController"] --> SVC["application<br/>GameAnalyzer + PgnParser"]
        SVC --> LIB["chesslib<br/>(librairie Java embarquée)"]
        SVC --> PORT["domain.port<br/>ChessEngine"]
        SVC --> PORT2["domain.port<br/>OpeningBook"]
        PORT -. "implémenté par" .-> SF["infrastructure<br/>StockfishEngine"]
        PORT2 -. "implémenté par" .-> OB["infrastructure<br/>LichessOpeningBook"]
        OB --> TSV["resources/openings/*.tsv<br/>(base Lichess, CC0)"]
    end

    SF -- "stdin / stdout<br/>protocole UCI" --> EXE["stockfish.exe<br/>(processus séparé, même machine)"]
```

En une phrase : **la page web envoie un PGN → Spring le transmet à `GameAnalyzer` → chesslib
rejoue la partie et produit chaque position → la base d'ouvertures dit si la position est
théorique → Stockfish évalue chaque position → on compare l'évaluation avant/après chaque coup
pour le classer, et on calcule la phase de jeu.**

---

## 2. Liaisons avec l'extérieur

### 2.1 À l'exécution (quand l'application tourne)

| Élément extérieur | Comment on y accède | Réseau ? | Obligatoire ? |
|---|---|---|---|
| **Stockfish** (`stockfish-windows-x86-64-universal.exe`) | Processus lancé par l'application, dialogue texte via **stdin/stdout** (protocole UCI) | **Non** — tout est local | Oui pour analyser ; l'appli démarre sans, mais `/api/analysis` répond **503** |
| **Base d'ouvertures Lichess** (`src/main/resources/openings/a.tsv` … `e.tsv`) | Fichiers texte **embarqués dans l'application**, lus une fois au démarrage | **Non** — copiés dans le projet | Oui (l'appli refuse de démarrer si un fichier manque) |
| **Clients HTTP** (navigateur, curl, Postman…) | Appellent l'API REST sur le port 8080 | Oui (entrant) | — |

**Point important : Stockfish n'est ni une librairie Java ni un service en ligne.**
C'est un programme C++ indépendant, téléchargé une fois depuis le GitHub officiel
(`official-stockfish/Stockfish`, version 19) et installé dans
`C:\Users\AbedM\tools\stockfish\`. Chessalizer **n'appelle aucune API externe** et
**ne fait aucune requête Internet** pour analyser une partie.

Comment ça marche concrètement (`StockfishEngine`) :

```mermaid
sequenceDiagram
    participant J as StockfishEngine (Java)
    participant S as stockfish.exe
    Note over J,S: 1er appel seulement : démarrage
    J->>S: lancement du processus (ProcessBuilder)
    J->>S: uci
    S-->>J: id name Stockfish 19 ... uciok
    J->>S: setoption name Threads value 2
    J->>S: setoption name Hash value 128
    J->>S: ucinewgame / isready
    S-->>J: readyok
    Note over J,S: Pour chaque position
    J->>S: position fen <FEN>
    J->>S: go depth 16
    S-->>J: info depth 1 ... score cp 20 ...
    S-->>J: info depth 16 ... score cp 34 ...
    S-->>J: bestmove e2e4
    Note over J: on garde le dernier score lu (cp 34)
    Note over J,S: À l'arrêt de l'appli
    J->>S: quit
```

- Le processus est **démarré au premier besoin** puis **réutilisé** pour toutes les analyses.
- Il est arrêté proprement à l'arrêt de Spring (`@PreDestroy`).
- Licence : Stockfish est sous **GPLv3**. Tant qu'il tourne sur ta machine/ton serveur sans être
  redistribué, il n'y a aucune obligation. Si un jour tu distribues le binaire avec l'appli,
  il faudra fournir sa licence et un lien vers ses sources. Le code de Chessalizer n'est pas
  « contaminé », car il communique avec Stockfish comme avec un programme séparé.

**La base d'ouvertures** provient du dépôt `lichess-org/chess-openings` (licence **CC0**,
domaine public : aucune obligation). Elle a été téléchargée une fois et copiée dans
`src/main/resources/openings/`. Elle contient 3 864 lignes nommées (code ECO + nom + coups),
soit 7 981 positions théoriques. Pour la mettre à jour, il suffit de remplacer les 5 fichiers.

### 2.2 Au build (compilation avec Maven)

| Dépôt | Ce qui en vient |
|---|---|
| **Maven Central** | Spring Boot, JUnit, commons-lang3, etc. |
| **JitPack** (`https://jitpack.io`, déclaré dans `pom.xml`) | **chesslib 1.3.4** (`com.github.bhlangonijr:chesslib`, licence Apache 2.0) |

chesslib est une **librairie Java embarquée** dans l'application : elle connaît les règles des
échecs (coups légaux, mat, pat, notation SAN, FEN). Elle ne fait aucun appel réseau.

### 2.3 Outillage de développement

| Élément | Rôle | Liaison externe |
|---|---|---|
| Hook git `.githooks/post-commit` + `.githooks/claude-test-agent.sh` | Après chaque commit touchant `src/main/java`, lance l'agent IA `unit-test-writer` (`.claude/agents/`) pour écrire des tests | **Oui** : le CLI `claude` envoie le code modifié à l'**API d'Anthropic** pour générer les tests |
| Endpoints Actuator (`spring-boot-starter-actuator`) | `/actuator/health` pour savoir si l'appli est en vie | Aucune (exposé localement) |

---

## 3. Organisation du code

Le code suit une **architecture en couches de type hexagonale** : le cœur métier (`domain`)
ne dépend de rien, et les détails techniques (Stockfish, HTTP) sont à l'extérieur.

```
src/main/java/fr/mehdi/chessalizer/
├── ChessalizerApplication.java      point d'entrée Spring Boot
├── PingController.java              GET /ping (vérification simple)
├── GreetingsService.java            message renvoyé par /ping
│
├── domain/                          ── CŒUR MÉTIER : Java pur, aucune dépendance technique
│   ├── model/
│   │   ├── Color.java               Blancs / Noirs
│   │   ├── Material.java            pièces restantes + occupation des rangées du fond
│   │   ├── GamePhase.java           ouverture / milieu / finale selon théorie + matériel
│   │   ├── MoveClassification.java  BOOK / BEST / GOOD / INACCURACY / MISTAKE / BLUNDER
│   │   ├── MoveEvaluation.java      un coup + évaluation avant/après
│   │   ├── AnalyzedMove.java        MoveEvaluation + camp + phase + théorique ?
│   │   ├── Opening.java             ouverture nommée (code ECO + nom)
│   │   ├── GameAnalysis.java        résultat complet : ouverture + coups
│   │   └── EngineScore.java         score brut d'un moteur (centipions ou mat)
│   └── port/
│       ├── ChessEngine.java         interface « un moteur sait évaluer une position »
│       └── OpeningBook.java         interface « une base sait si une position est théorique »
│
├── application/                     ── CAS D'USAGE : orchestration
│   ├── GameAnalyzer.java            analyse une partie complète
│   ├── PgnParser.java               nettoie un PGN → liste de coups
│   ├── MaterialCounter.java         échiquier chesslib → Material
│   └── InvalidGameException.java    PGN vide / coup illégal
│
├── infrastructure/stockfish/        ── ADAPTATEUR TECHNIQUE vers Stockfish
│   ├── StockfishEngine.java         implémente ChessEngine en pilotant stockfish.exe
│   ├── UciParser.java               lit les lignes texte renvoyées par Stockfish
│   ├── StockfishProperties.java     configuration (chemin, profondeur…)
│   └── EngineException.java         Stockfish absent ou planté
│
├── infrastructure/openings/         ── ADAPTATEUR vers la base d'ouvertures
│   └── LichessOpeningBook.java      implémente OpeningBook à partir des fichiers .tsv
│
└── web/                             ── ADAPTATEUR HTTP
    └── AnalysisController.java      POST /api/analysis + gestion des erreurs

src/main/resources/
├── application.properties           configuration
├── openings/a.tsv … e.tsv           base d'ouvertures Lichess (CC0)
└── static/index.html                interface web (servie sur http://localhost:8080/)
```

### Sens des dépendances

```mermaid
flowchart TB
    web --> application
    application --> domain
    infrastructure --> domain
    application -. "ChessEngine (interface)" .-> domain
    Spring["Spring (injection)"] -. "branche StockfishEngine<br/>dans GameAnalyzer" .-> infrastructure
```

`GameAnalyzer` ne connaît **que les interfaces `ChessEngine` et `OpeningBook`**, jamais
`StockfishEngine` ni `LichessOpeningBook`. C'est Spring qui injecte les implémentations.
Avantages :
- dans les tests, on lui passe un **faux moteur** et une **base vide ou réelle** (pas besoin de Stockfish) ;
- on pourrait remplacer Stockfish par un autre moteur ou une API en ligne en écrivant une
  seule nouvelle classe, sans toucher au reste.

---

## 4. Déroulement d'une analyse

Exemple avec `1. e4 e5 2. Qh5 Nc6 3. Bc4 Nf6 4. Qxf7#` :

```mermaid
sequenceDiagram
    actor U as Utilisateur
    participant C as AnalysisController
    participant A as GameAnalyzer
    participant P as PgnParser
    participant L as chesslib
    participant B as LichessOpeningBook
    participant E as StockfishEngine

    U->>C: POST /api/analysis (PGN)
    C->>A: analyze(pgn)
    A->>P: extractSanMoves(pgn)
    P-->>A: [e4, e5, Qh5, Nc6, Bc4, Nf6, Qxf7#]
    A->>L: loadFromSan(...) → objets Move
    loop pour chaque position (départ + après chaque coup)
        A->>L: le coup est-il légal ? jouer le coup
        A->>B: position théorique ? nom de l'ouverture ?
        A->>A: Material (MaterialCounter) → GamePhase
        alt position de mat ou de pat
            A->>A: -1000 (maté) ou 0 (pat), sans appeler Stockfish
        else
            A->>E: evaluate(FEN)
            E-->>A: EngineScore (ex. cp 34)
        end
    end
    A->>A: calcul avant/après, perte, classement
    A-->>C: GameAnalysis (ouverture + coups)
    C-->>U: JSON
```

### Le calcul clé : avant / après / perte

Stockfish donne toujours son score **du point de vue du camp qui doit jouer**.
Pour le coup n° *i* :

- `cpBefore` = score de la position **avant** le coup (c'est au joueur de jouer) ;
- `cpAfter` = **moins** le score de la position **après** le coup (c'est à l'adversaire de
  jouer, donc on inverse le signe pour revenir au point de vue du joueur) ;
- `cpLoss` = `max(0, cpBefore − cpAfter)` : ce que le coup a fait perdre ;
- le classement découle de `cpLoss`.

Exemple réel : avant `Nf6??` les Noirs sont à **+20**, après ce coup les Blancs ont un mat
(**+1000** pour eux, donc **−1000** pour les Noirs) → perte 1020 → **BLUNDER**.

Exception : un coup **théorique** est classé **BOOK** quelle que soit sa perte, et il n'est pas
compté dans la perte moyenne affichée par la page web.

### La théorie

- Après chaque coup, on demande à la base si la nouvelle position est connue.
- Les coups sont **BOOK** tant que **toutes** les positions depuis le début sont dans la base.
  Au premier coup hors base, la partie **sort définitivement de la théorie**, même si elle
  retombe plus tard sur une position connue.
- L'**ouverture** affichée est la position **nommée la plus profonde** atteinte en théorie
  (ex. après `1. e4 c5 2. Nf3 d6 3. d4 cxd4 4. Nxd4 Nf6 5. Nc3 a6` : *B90 Sicilian Defense:
  Najdorf Variation*).
- Les positions sont comparées **sans** les compteurs de coups ni la case en passant : les
  **transpositions** sont reconnues (`1. Nf3 d5 2. d4` = `1. d4 d5 2. Nf3`).

### La phase de jeu

Calculée après chaque coup par `GamePhase.of(théorique ?, matériel)`. Par « pièces », on entend
les dames, tours, fous et cavaliers des deux camps (ni rois ni pions) :

| Ordre | Condition | Phase |
|---|---|---|
| 1 | la position est encore théorique | OPENING |
| 2 | 6 pièces ou moins | ENDGAME |
| 3 | 10 pièces ou moins, **ou** un camp a moins de 4 pièces sur sa rangée du fond (développement) | MIDDLEGAME |
| 4 | sinon | OPENING |

La phase **ne recule jamais** (`atLeast`) : si un camp regarnit sa rangée du fond, la partie
reste en milieu de jeu.

Exemple réel (partie de l'Opéra) : ouverture jusqu'au coup 8, milieu de jeu dès `9. Bg5`
(il ne reste que Ra1, Ke1 et Rh1 sur la 1re rangée blanche), finale à partir de `16… Nxb8`.

---

## 5. Les classes une par une

### Point d'entrée

**`ChessalizerApplication`** — la classe `main`. `@SpringBootApplication` démarre Spring et
Tomcat ; `@ConfigurationPropertiesScan` active la lecture de `StockfishProperties`.

**`PingController` / `GreetingsService`** — `GET /ping` renvoie `"chessalizer is up"`.
Utile pour vérifier que le serveur tourne. Sans lien avec l'analyse.

### `domain.model` — le vocabulaire métier

**`Color`** — enum `WHITE` / `BLACK`.

**`Material`** (record) — le matériel d'une position : nombre de pièces (dames, tours, fous,
cavaliers) de chaque camp, entre 0 et 15 avec les promotions, et nombre de pièces de chaque camp
sur sa rangée du fond, entre 0 et 8. `majorsAndMinors()` donne le total, et `backRankSparse()`
est vrai si un camp a moins de 4 pièces sur sa rangée du fond. `Material.START` correspond à la
position initiale (7, 7, 8, 8).

**`GamePhase`** — enum `OPENING` / `MIDDLEGAME` / `ENDGAME`.
`GamePhase.of(inBook, material)` applique la règle de la [section 4](#la-phase-de-jeu) ;
`atLeast(other)` renvoie la plus avancée des deux phases. Les seuils sont des constantes :
`ENDGAME_MAX_PIECES = 6`, `MIDDLEGAME_MAX_PIECES = 10`.

**`MoveClassification`** — enum du classement d'un coup. `BOOK` est attribué aux coups
théoriques par `AnalyzedMove`. Pour les autres, `fromLoss(cpLoss)` renvoie la première
catégorie dont le seuil n'est pas dépassé :

| Perte (centipions) | Classement | Affichage |
|---|---|---|
| — (coup théorique) | BOOK | Théorique |
| 0 – 10 | BEST | Meilleur |
| 11 – 50 | GOOD | Bon |
| 51 – 100 | INACCURACY | Imprécision |
| 101 – 250 | MISTAKE | Erreur |
| > 250 | BLUNDER | Gaffe |

**`MoveEvaluation`** (record) — un coup évalué : `ply`, `san` (le coup en notation
algébrique, ex. `Nf3`), `cpBefore`, `cpAfter`. Méthodes `cpLoss()` (jamais négative : un coup
qui améliore la position a une perte de 0) et `classification()`. Refuse `ply < 1` et
`san == null`.

**`AnalyzedMove`** (record) — un `MoveEvaluation` enrichi de sa `Color`, de sa `GamePhase`
et d'un booléen `book`. `AnalyzedMove.of(evaluation, phase, book)` déduit le camp du demi-coup
(impair = Blancs, pair = Noirs). `classification()` renvoie `BOOK` si le coup est théorique,
sinon le classement tiré de la perte.

**`Opening`** (record) — une ouverture nommée : `eco` (code A00 à E99, vérifié) et `name`.

**`GameAnalysis`** (record) — le résultat complet : `opening` (null si aucune ouverture nommée
n'est reconnue, ou `findOpening()` pour un `Optional`) et la liste immuable des `moves`.
`bookMoves()` compte les coups théoriques du début de partie.

**`EngineScore`** (record) — la réponse brute d'un moteur : soit `CP` (centipions, 100 = un
pion d'avance), soit `MATE` (mat en N coups ; N négatif = on se fait mater ; 0 = déjà maté).
- `toCentipawns()` convertit en nombre **borné à ±1000** (`CP_CAP`) ; un mat vaut ±1000.
  Pourquoi borner ? Passer de 25 à 12 pions d'avance dans une partie déjà gagnée n'est pas une
  gaffe : sans plafond, ce serait compté comme une perte de 1300 centipions.
- `negate()` donne le même score vu par l'adversaire.

### `domain.port`

**`ChessEngine`** (interface) — une seule méthode : `EngineScore evaluate(String fen)`.
C'est le « contrat » que doit respecter n'importe quel moteur. Le domaine et l'application ne
dépendent que de lui.

**`OpeningBook`** (interface) — `contains(fen)` (la position est-elle théorique ?) et
`name(fen)` (cette position porte-t-elle un nom d'ouverture ?). On pourrait la réimplémenter
avec un livre Polyglot ou l'API Lichess sans toucher au reste.

### `application` — les cas d'usage

**`PgnParser`** — classe utilitaire. `extractSanMoves(pgn)` transforme un PGN brut en liste de
coups, en retirant :
- les en-têtes `[Event "…"]`,
- les commentaires `{…}` et `; …`,
- les variantes `( … )`, même imbriquées (erreur si une parenthèse n'est pas fermée),
- les NAG `$1`, les annotations `!`, `?`, `!?`…,
- les numéros de coups `1.` et `1...`,
- le résultat `1-0`, `0-1`, `1/2-1/2`, `*`.

**`MaterialCounter`** — classe utilitaire qui parcourt les 64 cases d'un échiquier chesslib et
construit le `Material` du domaine. Le domaine reste ainsi indépendant de chesslib.

**`GameAnalyzer`** (`@Service`) — le cœur de l'analyse, voir la [section 4](#4-déroulement-dune-analyse).
Il reçoit un `ChessEngine` et un `OpeningBook` et renvoie un `GameAnalysis`.
Détails importants :
- **Vérification des coups illégaux** : chesslib « devine » parfois un coup impossible
  (`1. e5` devient `e2e5`) ; on vérifie donc chaque coup contre la liste des coups légaux.
- **Mat et pat** sont détectés par chesslib, sans appeler Stockfish (−1000 pour le camp maté,
  0 pour un pat ou une nulle).
- **Messages d'erreur clairs** : `firstUnreadableMove` retrouve le premier coup illisible pour
  dire « Coup illégal ou invalide au demi-coup 3 : Ke3 ».
- Pour *N* coups, le moteur est appelé au plus *N + 1* fois (position de départ + une par coup).

**`InvalidGameException`** — levée si le PGN est vide ou contient un coup illégal ou illisible.
Elle est transformée en **HTTP 400** par le contrôleur.

### `infrastructure.stockfish` — l'adaptateur Stockfish

**`StockfishEngine`** (`@Component`, implémente `ChessEngine`) — pilote `stockfish.exe` :
- `ensureStarted()` lance le processus au premier appel, envoie `uci`, règle `Threads` et
  `Hash`, attend `readyok` ;
- `evaluate(fen)` envoie `position fen …` puis `go depth N`, lit les lignes jusqu'à
  `bestmove` et garde le **dernier** score, celui de la profondeur maximale ;
- `synchronized` : une seule analyse à la fois, car un processus Stockfish ne fait qu'une
  recherche à la fois ;
- si Stockfish est introuvable ou meurt, le processus est nettoyé et une `EngineException`
  est levée. L'appel suivant tentera un redémarrage ;
- `close()` / `@PreDestroy` envoie `quit` à l'arrêt de l'application.

**`UciParser`** — classe utilitaire qui lit les lignes texte de Stockfish :
- `parseScore("info depth 18 … score cp 34 …")` → `EngineScore.cp(34)` ;
- ignore les scores partiels (`lowerbound` / `upperbound`) et les lignes sans score ;
- `isBestMove(line)` détecte la fin d'une recherche.

**`StockfishProperties`** (record `@ConfigurationProperties`) — lit
`chessalizer.stockfish.*` dans `application.properties`. Valeurs par défaut : `path=stockfish`,
`depth=16`, `threads=2`, `hashMb=128`. Refuse un chemin vide et les nombres ≤ 0.

**`EngineException`** — Stockfish introuvable, planté ou sans réponse. Transformée en
**HTTP 503** par le contrôleur.

### `infrastructure.openings` — l'adaptateur base d'ouvertures

**`LichessOpeningBook`** (`@Component`, implémente `OpeningBook`) — au démarrage, lit les
5 fichiers `openings/*.tsv` (format `eco<TAB>name<TAB>pgn`) et **rejoue chaque ligne** avec
chesslib :
- chaque position traversée est ajoutée à l'ensemble des positions théoriques ;
- la position finale de la ligne reçoit son nom (en cas de doublon, le premier est conservé) ;
- une ligne illisible est ignorée avec un avertissement dans les logs, et un fichier manquant
  fait échouer le démarrage ;
- `key(fen)` ne garde que les pièces, le trait et les roques. Les compteurs de coups et la case en
  passant sont ignorés, car chesslib écrit la case en passant après chaque poussée de deux cases,
  ce qui casserait les transpositions.

Le chargement prend une fraction de seconde (7 981 positions). Les données restent en mémoire
(deux `HashMap`/`HashSet`).

### `web` — l'API HTTP

**`AnalysisController`** (`@RestController`) :
- `POST /api/analysis`, corps en `text/plain` (le PGN), réponse JSON :
  ```json
  {
    "opening": {"eco": "C41", "name": "Philidor Defense"},
    "bookMoves": 6,
    "moves": [
      {"ply":1,"color":"WHITE","phase":"OPENING","san":"e4","book":true,
       "cpBefore":38,"cpAfter":31,"cpLoss":7,"classification":"BOOK"},
      ...
    ]
  }
  ```
  `opening` vaut `null` si aucune ouverture n'est reconnue ;
- `AnalysisResponse` et `MoveResponse` (records internes) : le format JSON renvoyé. Ils
  recopient les valeurs calculées (`cpLoss`, `classification`, `bookMoves`), car Jackson ne
  sérialise pas les méthodes d'un record ;
- gestion des erreurs au format standard `ProblemDetail` : **400** (PGN invalide),
  **503** (moteur indisponible).

### Interface web

**`static/index.html`** — page autonome servie par Spring sur `/` : HTML, CSS et JavaScript
dans un seul fichier, sans aucune librairie externe. Elle appelle `POST /api/analysis` et
affiche l'ouverture reconnue, un résumé par camp (perte moyenne **hors coups théoriques**),
une courbe d'évaluation et le tableau des coups. Elle propose
3 exemples (mat du Berger, partie de l'Opéra, coup illégal).

---

## 6. Configuration

`src/main/resources/application.properties` :

```properties
chessalizer.stockfish.path=${STOCKFISH_PATH:stockfish}   # chemin de l'exécutable
chessalizer.stockfish.depth=16                           # profondeur d'analyse (plus = plus précis et plus lent)
chessalizer.stockfish.threads=2
chessalizer.stockfish.hash-mb=128
```

Le chemin est lu dans la variable d'environnement **`STOCKFISH_PATH`**. Si elle n'existe pas,
l'application cherche un programme `stockfish` dans le PATH.

---

## 7. Tests

| Classe de test | Ce qu'elle vérifie | Besoin de Stockfish ? |
|---|---|---|
| `GamePhaseTest`, `MaterialTest`, `MoveClassificationTest`, `OpeningTest`, `AnalyzedMoveTest`, `EngineScoreTest` | Règles du domaine, bornes (6/7 et 10/11 pièces, rangée du fond 3/4, pertes 10/11, 50/51…, ±1000), phase qui ne recule pas | Non |
| `PgnParserTest` | En-têtes, commentaires, variantes imbriquées, NAG, résultats, PGN vides ou mal formés | Non |
| `MaterialCounterTest` | Comptage du matériel sur des FEN (rois seuls, promotions, pièces développées) | Non |
| `LichessOpeningBookTest` | Chargement de la base, noms (Défense française, Najdorf), transpositions, positions hors théorie | Non |
| `GameAnalyzerTest` | Inversion de point de vue, gaffes, mat, pat, coups illégaux, promotion, roque, coups théoriques, sortie définitive de la théorie, phases… avec un **faux moteur** | Non |
| `UciParserTest` | Lecture des lignes UCI (cp, mate, bornes, lignes invalides) | Non |
| `StockfishPropertiesTest` | Validation de la configuration | Non |
| `StockfishEngineTest` | Erreur claire si l'exécutable est absent ; **avec le vrai moteur** : mat en 1 trouvé, position de départ équilibrée | Seulement 2 tests (ignorés si `STOCKFISH_PATH` n'est pas défini) |
| `ChessalizerApplicationTests` | Le contexte Spring démarre | Non |

Lancement : `.\mvnw test`, après avoir défini `STOCKFISH_PATH` pour exécuter aussi les tests
du vrai moteur.

---

## 8. Limites connues

- **Analyse synchrone** : la requête HTTP attend la fin de l'analyse (environ 1 s pour
  7 coups, 5 s pour 33 demi-coups à profondeur 16).
- **Un seul Stockfish partagé** : deux analyses simultanées passent l'une après l'autre.
- **Pas de délai maximal** côté Stockfish : si le moteur se bloquait sans s'arrêter, la
  requête attendrait.
- **Seule la ligne principale** du PGN est analysée ; les variantes sont ignorées.
- **Une seule partie par requête** ; un PGN contenant plusieurs parties n'est pas découpé.
- **Théorie limitée aux lignes nommées** : la base Lichess s'arrête généralement après 10 à
  20 demi-coups, alors qu'un vrai livre d'ouvertures va beaucoup plus loin. Un coup joué par des
  maîtres mais absent de la base sera jugé normalement.
- **Phase de jeu simplifiée** : on n'utilise pas le critère d'« imbrication » des pièces de
  Lichess (mixedness), seulement le nombre de pièces et les rangées du fond.
- **Case en passant ignorée** pour reconnaître les positions théoriques : deux positions qui ne
  diffèrent que par un droit de prise en passant sont considérées identiques. Ce cas est sans
  effet en pratique.
