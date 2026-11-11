# Architecture de Chessalizer

Chessalizer est une application **Spring Boot 4 / Java 25** qui reçoit une partie d'échecs au
format PGN, la fait analyser coup par coup par le moteur **Stockfish**, et classe chaque coup
(théorique, meilleur coup, bon, imprécision, erreur, gaffe). Elle reconnaît aussi l'ouverture
jouée grâce à une base de théorie embarquée, et découpe la partie en phases (ouverture, milieu
de jeu, finale) selon la théorie et le matériel.

Elle peut aussi **importer toutes les parties d'un joueur depuis Chess.com**, les classer par
ouverture et montrer **dans quelles ouvertures il perd le plus** (bilan gains/nulles/défaites par
famille d'ouverture et par couleur).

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
        WEB2["web<br/>LibraryController"] --> LIBR["application<br/>GameLibrary"]
        LIBR --> PORT3["domain.port<br/>GameSource / GameStore"]
        PORT3 -. "implémentés par" .-> CC["infrastructure<br/>ChessComClient / FileGameStore"]
    end

    U -- "POST /api/players/{pseudo}/import<br/>GET …/openings, …/games" --> WEB2
    CC -- "HTTPS GET (lecture seule)" --> API["api.chess.com<br/>(Internet)"]
    CC -- "fichiers .pgn" --> DATA["data/games/{pseudo}/AAAA-MM.pgn<br/>(disque local, hors Git)"]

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
| **API publique Chess.com** (`https://api.chess.com/pub`) | Requêtes HTTPS GET envoyées par `ChessComClient`, **uniquement quand on clique sur « Importer »** | **Oui — seule liaison Internet sortante de l'appli** | Non (seulement pour l'import) |
| **Dossier `data/games/`** | Parties importées, un fichier PGN par joueur et par mois | Non — disque local | Non |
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

**L'API Chess.com** est publique, en lecture seule et sans compte ni clé. Deux adresses sont
utilisées :

| Adresse | Réponse |
|---|---|
| `/player/{pseudo}/games/archives` | JSON listant les mois où le joueur a des parties (404 si le joueur n'existe pas) |
| `/player/{pseudo}/games/{AAAA}/{MM}/pgn` | Toutes les parties du mois en un seul texte PGN |

Règles respectées : requêtes **une par une** (Chess.com bloque les rafales parallèles avec
HTTP 429) ; en cas de 429 ou d'erreur serveur, nouvelle tentative après 2 s puis 4 s ; le
programme s'identifie avec `User-Agent: chessalizer`, et aucune donnée personnelle (comme une
adresse e-mail) n'est envoyée. Seul le **pseudo** saisi est transmis à Chess.com.

Les parties téléchargées sont stockées dans **`data/games/`**, un dossier **exclu de Git**
(`.gitignore`) : ce sont des données personnelles, qui peuvent peser lourd (environ 90 Mo pour
34 000 parties).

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
│   │   ├── EngineScore.java         score brut d'un moteur (centipions ou mat)
│   │   ├── Username.java            pseudo Chess.com validé et normalisé
│   │   ├── GameOutcome.java         WIN / DRAW / LOSS du point de vue du joueur
│   │   ├── TimeClass.java           BULLET / BLITZ / RAPID / DAILY / UNKNOWN
│   │   ├── ImportedGame.java        une partie importée (couleur, adversaire, résultat, ouverture…)
│   │   ├── ScoreCard.java           bilan gains / nulles / défaites + score
│   │   └── OpeningStats.java        bilan d'une famille d'ouverture et de ses variantes
│   └── port/
│       ├── ChessEngine.java         interface « un moteur sait évaluer une position »
│       ├── OpeningBook.java         interface « une base sait si une position est théorique »
│       ├── GameSource.java          interface « une source fournit les parties d'un joueur par mois »
│       ├── GameStore.java           interface « un stockage garde ces parties »
│       └── PlayerNotFoundException.java
│
├── application/                     ── CAS D'USAGE : orchestration
│   ├── GameAnalyzer.java            analyse une partie complète
│   ├── PgnParser.java               nettoie un PGN → liste de coups
│   ├── MaterialCounter.java         échiquier chesslib → Material
│   ├── InvalidGameException.java    PGN vide / coup illégal
│   ├── PgnGame.java / PgnSplitter.java   découpe un PGN de plusieurs parties (en-têtes + coups)
│   ├── OpeningClassifier.java       reconnaît l'ouverture d'une partie sans moteur
│   ├── OpeningStatsCalculator.java  regroupe les parties et calcule les bilans
│   └── GameLibrary.java             import, stockage, bilans par ouverture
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
├── infrastructure/chesscom/         ── ADAPTATEUR vers l'API Chess.com
│   ├── ChessComClient.java          implémente GameSource (HTTP, nouvelles tentatives)
│   ├── ChessComProperties.java      configuration (URL, User-Agent, tentatives…)
│   └── ChessComException.java       Chess.com injoignable / réponse inattendue
│
├── infrastructure/storage/          ── ADAPTATEUR disque
│   ├── FileGameStore.java           implémente GameStore : data/games/{pseudo}/AAAA-MM.pgn
│   └── GameStorageProperties.java   dossier de stockage
│
└── web/                             ── ADAPTATEUR HTTP
    ├── AnalysisController.java      POST /api/analysis + gestion des erreurs
    └── LibraryController.java       /api/players/{pseudo}/import, /openings, /games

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

### Import Chess.com et bilan par ouverture

```mermaid
sequenceDiagram
    actor U as Utilisateur
    participant C as LibraryController
    participant G as GameLibrary
    participant S as ChessComClient
    participant F as FileGameStore
    participant O as OpeningClassifier

    U->>C: POST /api/players/hikaru/import
    C->>G: importGames(hikaru)
    G->>S: months(hikaru)
    S-->>G: [2021-03, …, 2026-11]
    G->>F: months(hikaru) déjà stockés
    loop mois absents + dernier mois stocké + plus récents
        G->>S: monthPgn(hikaru, mois)
        G->>F: save(hikaru, mois, pgn)
    end
    loop chaque partie de chaque mois stocké
        G->>G: PgnSplitter → couleur, résultat, cadence
        G->>O: classify(coups) → ouverture + demi-coups théoriques
    end
    G-->>C: rapport (mois, parties, ignorées)
    U->>C: GET /api/players/hikaru/openings?timeClass=BLITZ
    C->>G: openingStats → OpeningStatsCalculator
    C-->>U: familles d'ouvertures, de la pire à la meilleure
```

Points clés :
- **Pas de Stockfish** : l'ouverture se reconnaît avec la base, et le résultat se lit dans
  l'en-tête `[Result]`. Le classement de dizaines de milliers de parties prend quelques secondes.
- **Couleur du joueur** : son pseudo est comparé, sans tenir compte de la casse, aux en-têtes
  `[White]` et `[Black]`.
- **Parties ignorées** : Chess960 et autres variantes, positions de départ personnalisées
  (`[SetUp "1"]`), parties sans résultat ou sans coup, parties où le joueur n'apparaît pas.
- **Familles** : la partie du nom avant « : »
  (*Sicilian Defense: Najdorf Variation* → *Sicilian Defense*).
- **Tri** : les ouvertures jouées au moins 5 fois, de la pire à la meilleure, puis celles qui
  sont trop peu jouées pour être jugées.
- **Cache** : les parties lues sont gardées en mémoire jusqu'au prochain import.
- **Import incrémental** : le 2e import ne retélécharge que le dernier mois stocké (il pouvait
  être incomplet) et les mois plus récents.

### Sorties de théorie : quelles ouvertures apprendre

Pour chaque partie importée, on cherche **le premier coup hors de la base d'ouvertures**. On ne le
garde que s'il a été joué **par le joueur** : si c'est l'adversaire qui sort de la théorie, ce
n'est pas une lacune du joueur.

| Étape | Classe | Moteur ? | Durée (5 000 parties) |
|---|---|---|---|
| Trouver le coup de sortie, la ligne jouée avant et les coups qui seraient restés théoriques | `DeviationFinder` | Non | environ 7 s, une fois après chaque import |
| Bilan par (famille, couleur) : nombre de sorties, coup moyen, score ensuite | `DeviationAnalyzer.summaries` | Non | instantané |
| Détail d'une ouverture : coups regroupés par (position, coup), jugés par Stockfish | `DeviationAnalyzer.detail` + `PositionEvaluator` | Oui, pour les **20 plus fréquents** | environ 15 s la 1re fois, ensuite instantané (cache) |

Le jugement d'un coup de sortie se fait comme dans l'analyse d'une partie :
`cpBefore` = évaluation avant le coup, `cpAfter` = −évaluation après le coup (on revient au point
de vue du joueur), et la perte donne le classement (meilleur coup, bon, imprécision, erreur, gaffe).
Si Stockfish est indisponible, le détail s'affiche quand même, sans jugement, avec un message.

Exemple réel : *Partie italienne avec les Noirs, après 1. e4 e5 2. Cf3 Cc6 3. Fc4,
le joueur joue 3…Fb4 (39 fois) → erreur, −147 cp ; la théorie propose Fc5, Fe7, Cd4, Cf6, d6,
f5, h6.*

### Coups brillants

Un coup est **brillant** (`BrilliantRule`, inspirée de Chess.com) si toutes ces conditions sont
réunies, du point de vue du joueur :

| Condition | Seuil |
|---|---|
| C'est un **sacrifice** : sur la case d'arrivée, l'adversaire peut gagner du matériel | au moins 200 cp net (une pièce mineure contre un pion) |
| C'est le meilleur coup **ou presque** | perte ≤ 20 cp |
| La position n'était **pas déjà gagnée** | évaluation avant ≤ +3 |
| La position **n'est pas mauvaise** après | évaluation après ≥ −1 |
| Le coup n'est pas théorique | — |

Le sacrifice est mesuré sans moteur par `SacrificeDetector` (*static exchange evaluation*) : on
simule les prises successives sur la case d'arrivée, chaque camp prenant avec sa pièce la moins
chère et pouvant s'arrêter. Les prises sont choisies parmi les coups légaux, donc clouages et
rayons X sont pris en compte. Beaucoup de brillants trouvés sont des **coups tactiques** : la
pièce semble perdue, mais la reprendre coûterait plus cher à l'adversaire (ex. `12…Cxd4` : reprendre
lâche la dame).

Deux usages :
- **analyse d'une partie** : `GameAnalyzer` calcule le sacrifice de chaque coup (instantané) et
  classe `BRILLIANT` ceux qui respectent la règle ;
- **bilan sur toutes les parties** : `BrilliantScanner` tourne **en arrière-plan** (un seul fil).
  Il repère d'abord les sacrifices du joueur hors théorie, sans moteur (2 442 sur 174 512 coups,
  en environ 7 s), puis les fait juger par Stockfish, des parties les plus récentes aux plus
  anciennes. La page affiche la progression et les brillants trouvés au fur et à mesure.

**Durée** : environ 0,5 sacrifice par seconde à profondeur 16 sur un processeur portable, soit
**environ 1 h 20** pour 2 400 sacrifices la première fois. Les évaluations sont enregistrées dans
`data/evaluations-depth16.tsv` : après un redémarrage, une nouvelle recherche reprend ce qui a déjà
été calculé. Pendant la recherche, Stockfish est partagé : l'analyse d'une partie reste possible
mais plus lente.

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
| — (sacrifice correct, voir `BrilliantRule`) | BRILLIANT | Brillant !! |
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

**`Username`** (record) — pseudo Chess.com : 3 à 25 caractères (lettres, chiffres, `-`, `_`),
mis en minuscules. Cette validation stricte protège aussi le stockage, car le pseudo sert de nom
de dossier (`../` est refusé). `matches(name)` compare avec un en-tête PGN sans tenir compte de
la casse.

**`GameOutcome`** — enum `WIN` / `DRAW` / `LOSS`. `of(result, color)` traduit `1-0`, `0-1`
ou `1/2-1/2` du point de vue du joueur ; `*` et les valeurs inconnues donnent un résultat vide.

**`TimeClass`** — cadence calculée depuis l'en-tête `TimeControl`, avec la règle de Chess.com :
durée estimée = temps de base + 40 × incrément ; **bullet** si moins de 3 min, **blitz** si
moins de 10 min, **rapide** au-delà ; **daily** si la valeur contient « / » (ex. `1/86400`).

**`ImportedGame`** (record) — une partie vue par le joueur : lien, date, couleur, adversaire,
résultat, cadence, ouverture (ou null), nombre de demi-coups théoriques et PGN complet.
`openingFamily()` renvoie la famille, ou « Unknown opening ».

**`ScoreCard`** (record) — bilan gains / nulles / défaites ; `score()` vaut
(gains + ½ nulles) / parties, entre 0 et 1.

**`OpeningStats`** (record) — bilan d'une famille pour une couleur, avec le détail par variante.
`reliable()` est vrai à partir de 5 parties (`MIN_RELIABLE_GAMES`).

**`Deviation`** (record) — le coup par lequel le joueur est sorti de la théorie dans une partie :
famille et ouverture, couleur, demi-coup (qui doit correspondre à la couleur), ligne jouée avant,
positions avant et après, coup joué et coups qui seraient restés théoriques (chacun en notation
algébrique **et** en notation UCI, pour l'échiquier), résultat, cadence, lien et date.

**`Uci`** — vérifie le format d'un coup UCI (`e2e4`, `e1g1` pour le roque, `e7e8q` pour une
promotion) et qu'une liste UCI a la même taille que la liste algébrique correspondante.

**`DeviationGroup`** (record) — le même coup joué dans la même position, regroupé sur plusieurs
parties : bilan, quelques liens d'exemple, et une `Evaluation` Stockfish facultative
(`cpBefore`, `cpAfter`, `cpLoss()`, `classification()`).

**`BrilliantRule`** — les seuils du coup brillant (`MIN_SACRIFICE`, `MAX_LOSS`,
`MAX_ADVANTAGE_BEFORE`, `MIN_EVAL_AFTER`). `isCandidate(sacrifice)` sert de filtre sans moteur ;
`isBrilliant(sacrifice, avant, après)` applique la règle complète.

**`BrilliantMove`** (record) — un coup brillant trouvé dans une partie importée : coup (en notation
algébrique et UCI), prise offerte à l'adversaire (`captureUci`, ou null), matériel sacrifié,
évaluations avant et après, ouverture, adversaire, résultat, date, lien et PGN.

**`DeviationSummary`** (record) — pour une famille et une couleur : nombre de parties, nombre de
sorties de théorie du joueur, nombre de coups de sortie différents, score des parties concernées,
numéro de coup moyen de la sortie et `deviationRate()`.

### `domain.port`

**`ChessEngine`** (interface) — une seule méthode : `EngineScore evaluate(String fen)`.
C'est le « contrat » que doit respecter n'importe quel moteur. Le domaine et l'application ne
dépendent que de lui.

**`OpeningBook`** (interface) — `contains(fen)` (la position est-elle théorique ?) et
`name(fen)` (cette position porte-t-elle un nom d'ouverture ?). On pourrait la réimplémenter
avec un livre Polyglot ou l'API Lichess sans toucher au reste. `maxPlies()` donne la longueur
de la plus longue ligne : inutile de rejouer une partie au-delà pour trouver son ouverture.

**`GameSource`** (interface) — `months(joueur)` et `monthPgn(joueur, mois)`. Implémentée par
`ChessComClient` ; on pourrait ajouter Lichess de la même façon.

**`GameStore`** (interface) — `months`, `save`, `read` par joueur et par mois. Implémentée par
`FileGameStore` ; on pourrait passer à une base de données sans toucher au reste.

**`PlayerNotFoundException`** — le joueur n'existe pas chez la source (**HTTP 404**).

**`EvaluationCache`** (interface) — évaluations déjà calculées, par position. `inMemory()` donne
un cache volatil ; `FileEvaluationCache` le recopie sur disque.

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

**`PgnSplitter` / `PgnGame`** — découpe un fichier PGN de plusieurs parties : une nouvelle
partie commence à chaque ligne d'en-tête `[Tag "valeur"]` qui suit des coups. Chaque `PgnGame`
garde ses en-têtes, ses coups et son texte complet.

**`OpeningClassifier`** (`@Component`) — reconnaît l'ouverture d'une partie sans moteur : il
rejoue les premiers coups (au plus `maxPlies() + 1`) tant que la position reste dans la base, et
garde la position nommée la plus profonde. Si un coup illisible apparaît après l'ouverture,
l'ouverture est quand même reconnue.

**`OpeningStatsCalculator`** — regroupe les parties par (couleur, famille), calcule le bilan de
chaque groupe et de chaque variante, puis trie (voir la [section 4](#import-chesscom-et-bilan-par-ouverture)).

**`DeviationFinder`** (`@Component`) — à partir d'une `ImportedGame` (qui connaît déjà son nombre
de demi-coups théoriques), rejoue la partie jusqu'au premier coup hors théorie. Ne renvoie rien si
la partie finit dans la théorie, si c'est l'adversaire qui en sort, ou si le PGN est illisible.
Calcule aussi les coups qui seraient restés théoriques : chaque coup légal est essayé et gardé si
la position obtenue est dans la base.

**`PositionEvaluator`** (`@Component`) — évalue une position avec Stockfish (point de vue du camp
au trait, borné à ±1000) en gérant mat, pat et matériel insuffisant sans appeler le moteur. Les
résultats passent par l'`EvaluationCache` (fichier sur disque dans l'application) : une position
n'est évaluée qu'une fois, même après un redémarrage. Les échecs du moteur ne sont pas mis en cache.

**`SacrificeDetector`** — matériel perdu par un coup si l'adversaire répond au mieux sur la case
d'arrivée (voir « Coups brillants »). Gère la prise en passant et la promotion ; ne voit pas les
sacrifices qui laissent une **autre** pièce en prise. `captureReplyUci` donne la prise que
l'adversaire peut faire juste après (sa pièce la moins chère), pour la dessiner sur l'échiquier.

**`BrilliantScanner`** (`@Service`) — recherche des coups brillants en arrière-plan : `start`
(ne relance pas une recherche en cours ou déjà faite sur les mêmes parties), `status` (état,
progression, `stale` si de nouvelles parties ont été importées depuis), `results` (filtrables par
cadence, du plus récent au plus ancien). Les résultats sont en mémoire ; après un redémarrage, il
faut relancer la recherche, qui va vite grâce au cache des évaluations.

**`DeviationAnalyzer`** (`@Service`) — calcule une fois les sorties de théorie de toutes les
parties (le résultat est recalculé après chaque import), puis fournit le bilan par ouverture
(`summaries`) et le détail d'une ouverture (`detail`). Les coups sont regroupés par
(pièces + trait + roques, coup), donc les transpositions sont fusionnées.

**`GameLibrary`** (`@Service`) — orchestre l'import (`importGames`), la lecture des parties
stockées (`games`, avec cache), les bilans (`openingStats`) et les filtres (`filter` par cadence,
famille et couleur, du plus récent au plus ancien). Les dates PGN sont lues strictement :
`2024.02.30` est refusée au lieu d'être transformée en 29 février.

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

### `infrastructure.chesscom` — l'adaptateur Chess.com

**`ChessComClient`** (`@Component`, implémente `GameSource`) — utilise le `HttpClient` du JDK
(aucune librairie ajoutée) :
- `months` interroge `/games/archives` et extrait les mois des URL renvoyées (404 →
  `PlayerNotFoundException`) ;
- `monthPgn` télécharge `/games/AAAA/MM/pgn` (404 → texte vide) ;
- en cas de 429, d'erreur 5xx ou d'erreur réseau, il retente (3 tentatives par défaut, attente
  doublée à chaque fois). Les autres erreurs sont levées tout de suite en `ChessComException`,
  transformée en **HTTP 502**.

**`ChessComProperties`** — `chessalizer.chesscom.*` : `base-url`, `user-agent`,
`max-attempts`, `retry-delay-ms`, `timeout-seconds`.

### `infrastructure.storage` — l'adaptateur disque

**`FileGameStore`** (`@Component`, implémente `GameStore`) — un fichier
`<dir>/<pseudo>/<AAAA-MM>.pgn` par mois. L'écriture passe par un fichier temporaire puis un
renommage : un fichier n'est jamais à moitié écrit. Les fichiers étrangers au format sont
ignorés.

**`GameStorageProperties`** — `chessalizer.games.dir` (par défaut `data/games`, relatif au
dossier de lancement).

**`FileEvaluationCache`** (`@Component`, implémente `EvaluationCache`) — fichier texte
`position TAB centipions`, relu au démarrage et complété ligne par ligne. Il est configuré par
`chessalizer.evaluations.file`, qui contient la profondeur dans son nom
(`data/evaluations-depth16.tsv`) : changer de profondeur repart sur un cache propre. Les lignes
abîmées sont ignorées.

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

**`LibraryController`** (`@RestController`, préfixe `/api/players/{pseudo}`) :

| Requête | Rôle |
|---|---|
| `POST /import` | Importe les parties : `{availableMonths, downloadedMonths, games, skipped}` |
| `GET /openings?timeClass=BLITZ` | Bilans par famille et par couleur, de la pire à la meilleure, avec les variantes |
| `GET /games?family=…&color=WHITE&timeClass=…` | Parties filtrées (date, adversaire, résultat, ouverture, lien, PGN) |
| `POST /brilliants/scan` | Lance la recherche des coups brillants en arrière-plan (ou renvoie son état si elle tourne / est à jour) |
| `GET /brilliants?timeClass=…` | État de la recherche (`state`, `candidates`, `evaluated`, `found`, `stale`) et coups brillants trouvés, avec position (`fen`), coup (`san` + `uci`) et prise offerte (`captureUci`) |
| `GET /deviations?timeClass=…` | Sorties de théorie par famille et couleur, de la plus fréquente à la moins fréquente (sans moteur) |
| `GET /deviations/detail?family=…&color=…&timeClass=…&evaluate=true` | Coups de sortie d'une ouverture : ligne, position (`fen`), coup joué (`san` + `uci`), coups théoriques (`theoryMoves` + `theoryUci`), couleur, bilan, jugement Stockfish, liens |

Erreurs : pseudo ou paramètre invalide → **400**, joueur inconnu → **404**, Chess.com
indisponible → **502**.

### Interface web

**`static/index.html`** — page autonome servie par Spring sur `/` : HTML, CSS et JavaScript
dans un seul fichier, sans aucune librairie externe. Elle appelle `POST /api/analysis` et
affiche l'ouverture reconnue, un résumé par camp (perte moyenne **hors coups théoriques**),
une courbe d'évaluation et le tableau des coups.

La section **« Mes parties Chess.com »** permet de saisir son pseudo (mémorisé dans le
navigateur), d'importer ses parties et de filtrer par cadence. Si le pseudo est déjà mémorisé et
ses parties déjà importées, le tableau s'affiche dès l'ouverture de la page, sans appel à
Chess.com.

Le tableau des ouvertures est **paginé (15 par page)** et triable dans la page : **les plus
jouées** d'abord (par défaut), ou **les pires scores** d'abord (l'ordre renvoyé par l'API). Une
barre montre la répartition gains / nulles / défaites. Un clic sur une ouverture montre ses
variantes et ses parties, avec un bouton **Analyser** qui envoie la partie à Stockfish.

L'onglet **« Sorties de théorie »** liste, avec la même pagination, les ouvertures où le joueur
sort lui-même le plus souvent de la théorie. Un clic sur une ouverture affiche chaque coup de
sortie avec la ligne jouée avant, le nombre de parties, le jugement de Stockfish (badge et perte
en centipions) et la colonne **« Il fallait jouer »**, qui donne les coups théoriques à apprendre.

Au-dessus du tableau, un **échiquier** montre la position du coup de sortie sélectionné (le
premier par défaut ; un clic sur une ligne en change), vu du côté du joueur. Une **flèche rouge**
indique le coup joué, des **flèches vertes** indiquent les coups théoriques, avec à côté le
jugement de Stockfish et des boutons « Voir la partie sur Chess.com ». On peut ainsi juger le
coup avant de décider d'ouvrir la partie. L'échiquier est dessiné en SVG dans la page, sans
librairie : les pièces sont les caractères Unicode ♚♛♜♝♞♟, et les flèches s'appuient sur les champs
`uci` / `theoryUci` (cases de départ et d'arrivée, ex. `f8b4`) envoyés par l'API.

L'onglet **« Coups brillants »** lance la recherche, affiche une barre de progression (mise à
jour toutes les 2 s), un résumé (nombre par couleur, part des parties gagnées ensuite, ouvertures
où ils sont les plus fréquents) et la liste paginée, avec un bouton **Analyser** pour revoir la
partie. Au-dessus de la liste, le même **échiquier** que pour les sorties de théorie montre la
position du coup sélectionné (le premier par défaut ; la sélection est conservée pendant que la
liste se remplit) : une **flèche bleue** pour le coup brillant et une **flèche grise en
pointillés** pour la prise offerte à l'adversaire, c'est-à-dire ce qui est sacrifié. À côté :
l'ouverture, l'adversaire, le résultat, le matériel sacrifié, l'évaluation avant et après, un
bouton vers Chess.com et un bouton pour analyser la partie dans la page. Dans l'analyse d'une partie, un coup brillant a son badge bleu « Brillant !! » et un
point sur la courbe d'évaluation. Elle propose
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

```properties
chessalizer.chesscom.base-url=https://api.chess.com/pub
chessalizer.chesscom.user-agent=chessalizer
chessalizer.games.dir=data/games          # où sont stockées les parties importées
chessalizer.evaluations.file=data/evaluations-depth${chessalizer.stockfish.depth}.tsv
```

**Threads de Stockfish** : sur le processeur portable de développement (Core Ultra 7 155U,
2 cœurs performants et des cœurs économes), passer de 2 à 8 threads a **ralenti** l'analyse
(0,8 → 0,33 sacrifice par seconde). La valeur reste donc à 2. Sur une machine avec plus de cœurs
performants, l'augmenter peut aider.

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
| `UsernameTest`, `GameOutcomeTest`, `TimeClassTest`, `ScoreCardTest`, `ImportedGameTest` | Pseudos valides et invalides (`../`, accents, longueurs 2/3 et 25/26), résultats, bornes de cadence (179/180 s, 599/600 s), score | Non |
| `PgnSplitterTest`, `OpeningClassifierTest`, `OpeningStatsCalculatorTest` | Découpage multi-parties, reconnaissance d'ouverture, regroupements et tri | Non |
| `GameLibraryTest` | Import complet avec une fausse source : couleur, parties ignorées, import incrémental, filtres, dates impossibles | Non |
| `ChessComClientTest` | Contre un **faux serveur HTTP local** : 404, 429 retenté, 5xx, erreur réseau, User-Agent | Non (aucun appel Internet) |
| `FileGameStoreTest` | Écriture et lecture, remplacement, fichiers étrangers, séparation des joueurs | Non |
| `SacrificeDetectorTest`, `BrilliantRuleTest` | Échanges (pièce défendue, clouage, prise en passant, promotion, mat), bornes 199/200, 20/21 cp, +3, −1 | Non |
| `BrilliantScannerTest`, `FileEvaluationCacheTest` | Recherche en arrière-plan (trouvée, refusée, pas de doublon, relance après import, échec du moteur), cache sur disque après redémarrage, lignes abîmées | Non (faux moteur) |
| `DeviationModelTest`, `DeviationFinderTest`, `PositionEvaluatorTest`, `DeviationAnalyzerTest` | Sortie par le joueur ou par l'adversaire, Bongcloud théorique, coups théoriques proposés, regroupement, cache, limite de 20 évaluations, Stockfish indisponible | Non (faux moteur) |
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
- **Import synchrone** : la requête attend la fin de l'import. Le premier import d'un gros
  compte est long (environ 2 min 40 s pour 115 mois et 34 000 parties), et la page n'affiche pas
  de progression.
- **Relecture complète après chaque import** : toutes les parties stockées sont relues et
  reclassées (environ 30 s pour 34 000 parties, 1 à 3 s pour quelques milliers).
- **Bilans basés sur le résultat seulement** : une défaite au coup 60 compte contre l'ouverture
  jouée. L'évaluation Stockfish à la sortie de théorie est l'étape prévue pour corriger ce biais.
- **« Sortir de la théorie » ne veut pas dire « se tromper »** : la base ne contient que les
  lignes nommées. Beaucoup de coups de sortie sont jugés « meilleur coup » par Stockfish : ils
  sont simplement plus profonds que la base. Le bilan par ouverture compte toutes les sorties ;
  c'est la colonne « Jugement » du détail qui distingue les vraies erreurs.
- **Seuls les 20 coups de sortie les plus fréquents** d'une ouverture sont jugés par Stockfish.
- **Coups brillants** : la recherche sur toutes les parties est longue la première fois (environ
  1 h 20 pour 5 000 parties sur un portable). Les sacrifices qui laissent une **autre** pièce en
  prise ne sont pas détectés. La liste des brillants trouvés est en mémoire : après un
  redémarrage, il faut relancer la recherche, qui va vite grâce au cache des évaluations.
- **Case en passant ignorée** pour reconnaître les positions théoriques : deux positions qui ne
  diffèrent que par un droit de prise en passant sont considérées identiques. Ce cas est sans
  effet en pratique.
