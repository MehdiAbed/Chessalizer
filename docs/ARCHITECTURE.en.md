# Chessalizer architecture

*Version française : [ARCHITECTURE.md](ARCHITECTURE.md)*

Chessalizer is a **Spring Boot 4 / Java 25** application that takes a chess game in PGN format,
has the **Stockfish** engine analyse it move by move, and classifies each move (book, best move,
good, inaccuracy, mistake, blunder). It also recognises the opening played, using a bundled
opening database, and splits the game into phases (opening, middlegame, endgame) based on theory
and material.

It can also **import all of a player's games from Chess.com**, group them by opening and show
**which openings they lose the most with** (win/draw/loss record per opening family and per
colour).

- [1. Overview](#1-overview)
- [2. External connections](#2-external-connections)
- [3. Code organisation](#3-code-organisation)
- [4. How an analysis runs](#4-how-an-analysis-runs)
- [5. The classes one by one](#5-the-classes-one-by-one)
- [6. Configuration](#6-configuration)
- [7. Tests](#7-tests)
- [8. Known limitations](#8-known-limitations)
- [9. Android app (express analysis)](#9-android-app-express-analysis)

---

## 1. Overview

```mermaid
flowchart LR
    U["Browser<br/>(index.html page)<br/>or curl"] -- "HTTP POST /api/analysis<br/>PGN as text" --> APP

    subgraph APP["Chessalizer application (JVM, port 8080)"]
        WEB["web<br/>AnalysisController"] --> SVC["application<br/>GameAnalyzer + PgnParser"]
        SVC --> LIB["chesslib<br/>(bundled Java library)"]
        SVC --> PORT["domain.port<br/>ChessEngine"]
        SVC --> PORT2["domain.port<br/>OpeningBook"]
        PORT -. "implemented by" .-> SF["infrastructure<br/>StockfishEngine"]
        PORT2 -. "implemented by" .-> OB["infrastructure<br/>LichessOpeningBook"]
        OB --> TSV["resources/openings/*.tsv<br/>(Lichess database, CC0)"]
        WEB2["web<br/>LibraryController"] --> LIBR["application<br/>GameLibrary"]
        LIBR --> PORT3["domain.port<br/>GameSource / GameStore"]
        PORT3 -. "implemented by" .-> CC["infrastructure<br/>ChessComClient / FileGameStore"]
    end

    U -- "POST /api/players/{username}/import<br/>GET …/openings, …/games" --> WEB2
    CC -- "HTTPS GET (read-only)" --> API["api.chess.com<br/>(Internet)"]
    CC -- ".pgn files" --> DATA["data/games/{username}/YYYY-MM.pgn<br/>(local disk, not in Git)"]

    SF -- "stdin / stdout<br/>UCI protocol" --> EXE["stockfish.exe<br/>(separate process, same machine)"]
```

In one sentence: **the web page sends a PGN → Spring passes it to `GameAnalyzer` → chesslib
replays the game and produces each position → the opening database says whether the position is
book → Stockfish evaluates each position → the evaluations before and after each move are compared
to classify it, and the game phase is computed.**

---

## 2. External connections

### 2.1 At runtime (while the application is running)

| External element | How it is accessed | Network? | Required? |
|---|---|---|---|
| **Stockfish** (`stockfish-windows-x86-64-universal.exe`) | Process started by the application, text dialogue over **stdin/stdout** (UCI protocol) | **No**: everything is local | Yes, to analyse; the app starts without it, but `/api/analysis` returns **503** |
| **Lichess opening database** (`src/main/resources/openings/a.tsv` … `e.tsv`) | Text files **bundled in the application**, read once at startup | **No**: copied into the project | Yes (the app refuses to start if a file is missing) |
| **Chess.com public API** (`https://api.chess.com/pub`) | HTTPS GET requests sent by `ChessComClient`, **only when you click "Import"** | **Yes: the app's only outgoing Internet connection** | No (only for importing) |
| **`data/games/` folder** | Imported games, one PGN file per player and per month | No: local disk | No |
| **HTTP clients** (browser, curl, Postman…) | Call the REST API on port 8080 | Yes (incoming) | — |

**Important: Stockfish is neither a Java library nor an online service.**
It is a standalone C++ program, downloaded once from the official GitHub repository
(`official-stockfish/Stockfish`, version 19) and installed in a local tools folder
(`~\tools\stockfish\`). Chessalizer **calls no external API** and **makes no Internet
request** to analyse a game.

How it works in practice (`StockfishEngine`):

```mermaid
sequenceDiagram
    participant J as StockfishEngine (Java)
    participant S as stockfish.exe
    Note over J,S: First call only: startup
    J->>S: start the process (ProcessBuilder)
    J->>S: uci
    S-->>J: id name Stockfish 19 ... uciok
    J->>S: setoption name Threads value 2
    J->>S: setoption name Hash value 128
    J->>S: ucinewgame / isready
    S-->>J: readyok
    Note over J,S: For each position
    J->>S: position fen <FEN>
    J->>S: go depth 16
    S-->>J: info depth 1 ... score cp 20 ...
    S-->>J: info depth 16 ... score cp 34 ...
    S-->>J: bestmove e2e4
    Note over J: keep the last score read (cp 34)
    Note over J,S: When the app shuts down
    J->>S: quit
```

- The process is **started when first needed** and then **reused** for every analysis.
- It is stopped cleanly when Spring shuts down (`@PreDestroy`).
- Licence: Stockfish is under **GPLv3**. As long as it runs on your own machine or server without
  being redistributed, there is no obligation. If you ever distribute the binary with the app,
  you will have to provide its licence and a link to its source code. Chessalizer's code is not
  "contaminated", because it talks to Stockfish as a separate program.

**The opening database** comes from the `lichess-org/chess-openings` repository (**CC0** licence,
public domain: no obligations). It was downloaded once and copied into
`src/main/resources/openings/`. It contains 3,864 named lines (ECO code + name + moves), that is
7,981 book positions. To update it, just replace the 5 files.

**The Chess.com API** is public, read-only, and needs no account or key. Two endpoints are used:

| Endpoint | Response |
|---|---|
| `/player/{username}/games/archives` | JSON listing the months in which the player has games (404 if the player does not exist) |
| `/player/{username}/games/{YYYY}/{MM}/pgn` | All the games of the month in a single PGN text |

Rules followed: requests are sent **one at a time** (Chess.com blocks parallel bursts with HTTP
429); on a 429 or a server error, the request is retried after 2 s, then 4 s; the program
identifies itself with `User-Agent: chessalizer`, and no personal data (such as an email address)
is sent. Only the **username** entered is sent to Chess.com.

Downloaded games are stored in **`data/games/`**, a folder **excluded from Git** (`.gitignore`):
this is personal data, and it can get large (about 90 MB for 34,000 games).

### 2.2 At build time (compiling with Maven)

| Repository | What comes from it |
|---|---|
| **Maven Central** | Spring Boot, JUnit, commons-lang3, etc. |
| **JitPack** (`https://jitpack.io`, declared in `pom.xml`) | **chesslib 1.3.4** (`com.github.bhlangonijr:chesslib`, Apache 2.0 licence) |

chesslib is a **Java library bundled** in the application: it knows the rules of chess (legal
moves, checkmate, stalemate, SAN notation, FEN). It makes no network calls.

### 2.3 Development tooling

| Element | Role | External connection |
|---|---|---|
| Git hook `.githooks/post-commit` + `.githooks/claude-test-agent.sh` | After each commit that touches `src/main/java`, runs the `unit-test-writer` AI agent (`.claude/agents/`) to write tests | **Yes**: the `claude` CLI sends the changed code to the **Anthropic API** to generate the tests |
| Actuator endpoints (`spring-boot-starter-actuator`) | `/actuator/health` to check that the app is alive | None (exposed locally) |

---

## 3. Code organisation

The code follows a **hexagonal architecture**: the business core (`domain`) depends only on Java
and chesslib, and the technical details (Spring, Stockfish, HTTP, disk) live outside it. These
rules are **checked on every build** by `ArchitectureTest` (see below).

```
src/main/java/fr/mehdi/chessalizer/
├── ChessalizerApplication.java      Spring Boot entry point
├── PingController.java              GET /ping (simple health check)
├── GreetingsService.java            message returned by /ping
│
├── domain/                          ── BUSINESS CORE: Java + chesslib, no Spring, no adapters
│   ├── model/                       the vocabulary, and the rules carried by the objects
│   │   ├── Color, GamePhase, MoveClassification, GameOutcome, TimeClass     (enums)
│   │   ├── Material, MoveEvaluation, AnalyzedMove, GameAnalysis, EngineScore
│   │   ├── Opening, Username, ImportedGame, ScoreCard, OpeningStats
│   │   ├── Deviation, DeviationGroup, DeviationSummary, BrilliantMove
│   │   ├── EvaluatedPly, CriticalSequence, CriticalExercise, EngineResult
│   │   ├── CriticalSequenceRule     rule for a critical sequence
│   │   ├── WinProbability           centipawns → winning chances
│   │   ├── GameFacts, Termination, StatBucket, Insight   general statistics
│   │   ├── BrilliantRule            rule for a brilliant move
│   │   └── Uci                      validation of "e2e4" moves
│   ├── service/                     chess rules that involve several objects
│   │   ├── PgnParser                PGN → list of moves
│   │   ├── OpeningClassifier        recognises the opening of a game
│   │   ├── DeviationFinder          finds where you left theory, and the book moves
│   │   ├── SacrificeDetector        measures a sacrifice (exchanges on the target square)
│   │   ├── MaterialCounter          board → Material (for GamePhase)
│   │   ├── OpeningStatsCalculator   results per opening
│   │   ├── CriticalSequenceFinder   finds your critical sequences in an evaluated game
│   │   ├── GameStatistics           results by hour, day, session, streak… and notable gaps
│   │   ├── KMeans, GameClusterer    unsupervised classification of games
│   │   └── Moves                    move conversions (SAN, UCI)
│   └── port/                        what the business needs from the outside world
│       ├── ChessEngine, OpeningBook, GameSource, GameStore, EvaluationCache   (interfaces)
│       └── PlayerNotFoundException, EngineUnavailableException, GameSourceUnavailableException
│
├── application/                     ── USE CASES: orchestrate the domain and the ports
│   ├── GameAnalyzer                 analyse a game
│   ├── GameLibrary                  import and read a player's games
│   ├── DeviationAnalyzer            departures from theory, per opening
│   ├── BrilliantScanner             background search for brilliant moves
│   ├── CriticalSequenceScanner      background search for critical sequences
│   ├── GameFactsExtractor           PGN headers → GameFacts, time zone, sessions
│   ├── PlayerStatistics             general statistics (no engine)
│   ├── PositionEvaluator            Stockfish evaluation with a cache
│   ├── PgnGame, PgnSplitter         splits a multi-game PGN file
│   └── InvalidGameException         empty PGN / illegal move
│
├── infrastructure/                  ── OUTBOUND ADAPTERS: implement the ports
│   ├── stockfish/                   StockfishEngine (→ ChessEngine), UciParser, StockfishProperties, EngineException
│   ├── openings/                    LichessOpeningBook (→ OpeningBook)
│   ├── chesscom/                    ChessComClient (→ GameSource), ChessComProperties, ChessComException
│   ├── storage/                     FileGameStore (→ GameStore), FileEvaluationCache and
│   │                                InMemoryEvaluationCache (→ EvaluationCache), GameStorageProperties
│   └── config/                      DomainServicesConfiguration: creates the domain services for Spring
│
└── web/                             ── INBOUND ADAPTERS: call the use cases
    ├── AnalysisController           POST /api/analysis
    ├── StatsController              GET /api/players/{username}/stats
    └── LibraryController            /api/players/{username}/…

src/main/resources/
├── application.properties           configuration
├── openings/a.tsv … e.tsv           Lichess opening database (CC0)
└── static/index.html                web interface (served at http://localhost:8080/)
```

### Direction of dependencies

```mermaid
flowchart LR
    web --> application
    application --> domain
    infrastructure -- "implements the ports" --> domain
    web -. "domain exceptions" .-> domain
    Spring["Spring (injection)"] -. "wires the adapters<br/>and DomainServicesConfiguration" .-> infrastructure
```

`GameAnalyzer` knows **only the `ChessEngine` and `OpeningBook` interfaces**, never
`StockfishEngine` or `LichessOpeningBook`. Spring injects the implementations. Benefits:
- in tests, it is given a **fake engine** and an **empty or real database** (no Stockfish needed);
- Stockfish could be replaced by another engine or an online API by writing a single new class,
  without touching the rest.

### Decision: chesslib is allowed in the domain

The rules of chess (legal moves, checkmate, notation) come from chesslib. Rather than hiding them
behind a port, **chesslib is allowed in the domain**, just like `java.time`: it is a **pure
computation** library, with no network, no disk and no global state. This keeps the real business
rules (`DeviationFinder`, `SacrificeDetector`…) in the domain without writing a costly adaptation
layer. If chesslib ever had to be replaced, only the `domain.service` package would be affected.

The domain services have **no Spring annotations**: they are created by
`infrastructure/config/DomainServicesConfiguration`.

### Rules checked by `ArchitectureTest` (ArchUnit)

| Rule | Why |
|---|---|
| The **domain** depends only on itself, Java and chesslib | It is the business core |
| The **application** depends neither on infrastructure nor on web | Use cases go through the ports |
| The **infrastructure** depends neither on application nor on web | An adapter implements a port, nothing more |
| The **web** layer does not depend on infrastructure | It catches domain exceptions (`EngineUnavailableException`…), not adapter exceptions |
| **Ports** are interfaces (except exceptions) | A port describes a need; the implementation lives elsewhere |
| **Domain services** have no `@Component` / `@Service` annotation | The domain does not know about Spring |

If a change breaks a rule, `./mvnw test` fails with a message naming the offending class. When it
was introduced, ArchUnit actually found an implementation hidden in the `EvaluationCache` port
(`inMemory()`), which has since been moved to `InMemoryEvaluationCache`.

---

## 4. How an analysis runs

Example with `1. e4 e5 2. Qh5 Nc6 3. Bc4 Nf6 4. Qxf7#`:

```mermaid
sequenceDiagram
    actor U as User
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
    A->>L: loadFromSan(...) → Move objects
    loop for each position (start + after each move)
        A->>L: is the move legal? play the move
        A->>B: book position? opening name?
        A->>A: Material (MaterialCounter) → GamePhase
        alt checkmate or stalemate position
            A->>A: -1000 (mated) or 0 (stalemate), without calling Stockfish
        else
            A->>E: evaluate(FEN)
            E-->>A: EngineScore (e.g. cp 34)
        end
    end
    A->>A: before/after, loss, classification
    A-->>C: GameAnalysis (opening + moves)
    C-->>U: JSON
```

### The key calculation: before / after / loss

Stockfish always gives its score **from the point of view of the side to move**.
For move number *i*:

- `cpBefore` = score of the position **before** the move (the player is to move);
- `cpAfter` = **minus** the score of the position **after** the move (the opponent is to move,
  so the sign is flipped to get back to the player's point of view);
- `cpLoss` = `max(0, cpBefore − cpAfter)`: what the move cost;
- the classification follows from `cpLoss`.

Real example: before `Nf6??` Black is at **+20**; after this move White has a forced mate
(**+1000** for White, so **−1000** for Black) → loss of 1020 → **BLUNDER**.

Exception: a **book** move is classified **BOOK** whatever its loss, and it is not counted in the
average loss shown on the web page.

### Opening theory

- After each move, the database is asked whether the new position is known.
- Moves are **BOOK** as long as **every** position since the start is in the database. At the
  first move outside the database, the game **leaves theory for good**, even if it later reaches
  a known position again.
- The **opening** shown is the **deepest named position** reached while in theory (e.g. after
  `1. e4 c5 2. Nf3 d6 3. d4 cxd4 4. Nxd4 Nf6 5. Nc3 a6`: *B90 Sicilian Defense: Najdorf
  Variation*).
- Positions are compared **without** the move counters or the en passant square, so
  **transpositions** are recognised (`1. Nf3 d5 2. d4` = `1. d4 d5 2. Nf3`).

### Game phase

Computed after each move by `GamePhase.of(inBook, material)`. "Pieces" here means the queens,
rooks, bishops and knights of both sides (no kings, no pawns):

| Order | Condition | Phase |
|---|---|---|
| 1 | the position is still in theory | OPENING |
| 2 | 6 pieces or fewer | ENDGAME |
| 3 | 10 pieces or fewer, **or** one side has fewer than 4 pieces on its back rank (development) | MIDDLEGAME |
| 4 | otherwise | OPENING |

The phase **never goes backwards** (`atLeast`): if a side fills its back rank again, the game
stays in the middlegame.

Real example (the Opera Game): opening until move 8, middlegame from `9. Bg5` (only Ra1, Ke1 and
Rh1 remain on White's first rank), endgame from `16… Nxb8`.

---

### Chess.com import and opening results

```mermaid
sequenceDiagram
    actor U as User
    participant C as LibraryController
    participant G as GameLibrary
    participant S as ChessComClient
    participant F as FileGameStore
    participant O as OpeningClassifier

    U->>C: POST /api/players/hikaru/import?last=200
    C->>G: importGames(hikaru, 200)
    G->>S: months(hikaru)
    S-->>G: [2021-03, …, 2026-11]
    G->>F: months(hikaru) already stored
    loop newest to oldest, up to 200 games (without last: all)
        G->>S: monthPgn(hikaru, month) if missing, last stored or newer
        G->>F: save(hikaru, month, pgn)
    end
    G->>F: saveImportLimit(hikaru, 200)
    loop games from the stored months, newest to the 200th
        G->>G: PgnSplitter → colour, result, time control
        G->>O: classify(moves) → opening + book plies
    end
    G-->>C: report (months, games, skipped)
    U->>C: GET /api/players/hikaru/openings?timeClass=BLITZ
    C->>G: openingStats → OpeningStatsCalculator
    C-->>U: opening families, worst to best
```

Key points:
- **Last N games** (`last`, from 50 to 1,000 on the page): the import walks the months from
  newest to oldest and stops as soon as it has `last` usable games, so only the months needed are
  downloaded. The choice is saved (`import-limit.txt`) and applies to everything that reads the
  library: opening results, departures from theory, brilliant moves, critical sequences,
  statistics. Older months already stored stay on disk but are ignored; switching back to "Whole
  history" downloads only the missing months.
- **No Stockfish**: the opening is recognised with the database, and the result is read from the
  `[Result]` header. Classifying tens of thousands of games takes a few seconds.
- **Player's colour**: their username is compared, ignoring case, with the `[White]` and
  `[Black]` headers.
- **Skipped games**: Chess960 and other variants, custom starting positions (`[SetUp "1"]`), games
  with no result or no moves, games in which the player does not appear.
- **Families**: the part of the name before ":"
  (*Sicilian Defense: Najdorf Variation* → *Sicilian Defense*).
- **Sorting**: openings played at least 5 times, from worst to best, then those played too rarely
  to be judged.
- **Cache**: games that have been read are kept in memory until the next import.
- **Incremental import**: the 2nd import only re-downloads the last stored month (it may have been
  incomplete) and the newer months.

### Departures from theory: which openings to learn

For each imported game, we look for **the first move outside the opening database**. It is kept
only if it was played **by the player**: if the opponent leaves theory, that is not a gap in the
player's knowledge.

| Step | Class | Engine? | Duration (5,000 games) |
|---|---|---|---|
| Find the departing move, the line played before it, and the moves that would have stayed in theory | `DeviationFinder` | No | about 7 s, once after each import |
| Summary per (family, colour): number of departures, average move number, score afterwards | `DeviationAnalyzer.summaries` | No | instant |
| Detail of one opening: moves grouped by (position, move), judged by Stockfish | `DeviationAnalyzer.detail` + `PositionEvaluator` | Yes, for the **20 most frequent** | about 15 s the first time, then instant (cache) |

A departing move is judged the same way as in a game analysis: `cpBefore` = evaluation before the
move, `cpAfter` = −evaluation after the move (back to the player's point of view), and the loss
gives the classification (best move, good, inaccuracy, mistake, blunder). If Stockfish is
unavailable, the detail is still shown, without a judgement, along with a message.

Real example: *Italian Game with Black, after 1. e4 e5 2. Nf3 Nc6 3. Bc4, the player plays
3…Bb4 (39 times) → mistake, −147 cp; theory suggests Bc5, Be7, Nd4, Nf6, d6, f5, h6.*

### Brilliant moves

A move is **brilliant** (`BrilliantRule`, inspired by Chess.com) if all these conditions hold,
from the player's point of view:

| Condition | Threshold |
|---|---|
| It is a **sacrifice**: on the target square, the opponent can win material | at least 200 cp net (a minor piece for a pawn) |
| It is the best move **or nearly** | loss ≤ 20 cp |
| The position was **not already winning** | evaluation before ≤ +3 |
| The position **is not bad** afterwards | evaluation after ≥ −1 |
| The move is not a book move | — |

The sacrifice is measured without an engine by `SacrificeDetector` (*static exchange
evaluation*): the successive captures on the target square are simulated, each side capturing
with its cheapest piece and being free to stop. Captures are chosen among legal moves, so pins
and X-rays are taken into account. Many of the brilliant moves found are **tactical moves**: the
piece seems lost, but taking it would cost the opponent more (e.g. `12…Nxd4`: recapturing drops
the queen).

Two uses:
- **analysing a game**: `GameAnalyzer` computes the sacrifice of every move (instant) and
  classifies as `BRILLIANT` those that meet the rule;
- **summary over all games**: `BrilliantScanner` runs **in the background** (a single thread).
  It first finds the player's sacrifices outside theory, without an engine (2,442 out of 174,512
  moves, in about 7 s), then has Stockfish judge them, from the most recent games to the oldest.
  The page shows the progress and the brilliant moves as they are found.

**Duration**: about 0.5 sacrifices per second at depth 16 on a laptop processor, i.e. **about
1 h 20** for 2,400 sacrifices the first time. Evaluations are saved in
`data/evaluations-depth16.tsv`: after a restart, a new search picks up what has already been
computed. During the search, Stockfish is shared: analysing a game is still possible but slower.

### Critical sequences

A **critical sequence** groups the few moves (at most 4 of yours) that take you from an **equal
or favourable** position to a **real advantage for the opponent**. It can be replayed as an
exercise. The rule is defined by `CriticalSequenceRule`:

| Condition | Threshold |
|---|---|
| Your **faulty move** (end of the sequence) | loses ≥ 10 points of winning chances **and** leaves an evaluation ≤ −1 |
| The **start** of the sequence | one of your moves (outside theory), at most 4 moves earlier, played from a position ≥ −0.5 |
| The **total loss** | ≥ 25 points of winning chances |
| Several sequences per game | a new sequence can only start after getting back to ≥ −0.5 |

Losses are measured in **winning chances** (`WinProbability`, Lichess formula), not in
centipawns: going from 0 to −2.5 costs 21 points (50 % → 28 %), whereas going from −4 to −6 in
an already lost game costs only 9, so it is not flagged.

Stockfish's best move, shown in the exercise, comes from **the same search** as the evaluation:
`ChessEngine.analyse(fen)` returns the score and the UCI `bestmove`.

Two uses:
- **analysing a game**: `GameAnalyzer` already evaluates every position; it extracts the
  sequences of **both sides** (`CriticalSequenceFinder`) without any extra Stockfish search;
- **your recent games**: `CriticalSequenceScanner` analyses your last N games in the background
  (10 to 100, your choice). **Every position** has to be evaluated, i.e. **about 40 s per game**
  the first time (10 games ≈ 7 min on the development PC). The evaluations go into the disk
  cache, so running it again is fast afterwards; the best moves are kept in memory only.

Real example (the player's last 10 games): 7 sequences, including one from move 38 to move 41 in
which the player goes from +6.5 (92 % winning chances) to −5.4 (12 %).

### General statistics and game types

Everything is computed **without Stockfish**, from the headers and clock comments of the
Chess.com PGN: about 7 s the first time for 5,000 games (reading), 1 s afterwards.

**The facts of a game** (`GameFacts`, extracted by `GameFactsExtractor`): start time converted
from UTC to the player's time zone (`chessalizer.timezone`, `Europe/Paris` by default), both
players' Elo, time control, how the game ended (`[Termination]`), number of plies, time left on
the player's clock at the end (last `[%clk]`), and **sessions**: two games less than 30 minutes
apart belong to the same session. From this we derive the game's rank in the session, the result
of the previous game and the losing streak just before it (tilt).

**Compare with Elo, not with the raw score.** Each group is judged on its **gap from the
expected result**: result (1, ½, 0) minus the expected score from both Elo ratings
(`1 / (1 + 10^((opponent Elo − Elo) / 400))`). Without this, "you win more on Sundays" might
simply mean "you play weaker opponents on Sundays". The t statistic of the mean gap measures
whether it could be explained by chance.

**Notable gaps** (`GameStatistics.insights`): groups of at least 30 games with |t| ≥ 2.5. The
threshold is stricter than the usual 2 because dozens of groups are tested at once: with
|t| ≥ 2, some "findings" would be due to chance alone. Hours are judged in slots (night, morning,
afternoon, evening, late), and the Elo gap is excluded, since it is already in the expected score.

**Unsupervised classification** (`GameClusterer`, `KMeans`): a k-means (k-means++
initialisation, 5 runs, fixed seed for reproducible results) groups the games according to 11
standardised coordinates: hour (as sine and cosine, so that 11 pm is close to midnight), weekend,
log of the base time, length, rank in the session, Elo gap, colour, theory played, time left,
losses just before. **The result is never used**: it is only looked at afterwards, group by group
(a test checks that flipping every result gives the same groups). The number of groups, from 3 to
6, is the one that maximises the **silhouette score** (computed on a sample of 1,500 games). Each
group is described by its most distinctive features (|z| ≥ 0.5).

Accepted limitations: the time left and the length are only known at the end of the game, so they
are partly linked to the result; and a low silhouette (< 0.25) means overlapping groups, which the
page presents as tendencies rather than clear-cut categories.

**Charts.** The colours follow the visualisation rules used throughout the project:
- **donuts** for a whole split into a few parts (6 at most, the smallest grouped into "other");
  a **fixed colour per category** ("on time" has the same colour everywhere), legend with
  percentage and count, details on hover;
- a 6-colour categorical palette **checked by the validation script** (readable by colour-blind
  people, in light and dark mode); the three light colours below the 3:1 contrast ratio are
  compensated by the legend labels;
- **blue / red** (not green / red, which colour-blind people confuse) for "better / worse than
  expected" and for wins / losses, grey for draws and non-significant gaps;
- **dashed** bars for groups of fewer than 30 games, excluded from the scale.

Real example (5,135 games): notable gaps **with White** (+3.3 points), **with Black** (−3.0) and
**at night** (+6.6); losses 56 % by resignation, 23 % by checkmate, 16 % on time; 5 game types
(silhouette 0.15), including "right after losses, late in the session" (−1.6 points) and "daily
games against much weaker opponents".

## 5. The classes one by one

### Entry point

**`ChessalizerApplication`**: the `main` class. `@SpringBootApplication` starts Spring and
Tomcat; `@ConfigurationPropertiesScan` enables reading `StockfishProperties`.

**`PingController` / `GreetingsService`**: `GET /ping` returns `"chessalizer is up"`. Useful to
check that the server is running. Unrelated to the analysis.

### `domain.model`: the business vocabulary

**`Color`**: enum `WHITE` / `BLACK`.

**`Material`** (record): the material in a position: number of pieces (queens, rooks, bishops,
knights) on each side, between 0 and 15 with promotions, and number of pieces on each side's back
rank, between 0 and 8. `majorsAndMinors()` gives the total, and `backRankSparse()` is true if a
side has fewer than 4 pieces on its back rank. `Material.START` matches the initial position
(7, 7, 8, 8).

**`GamePhase`**: enum `OPENING` / `MIDDLEGAME` / `ENDGAME`.
`GamePhase.of(inBook, material)` applies the rule from [section 4](#game-phase);
`atLeast(other)` returns the more advanced of the two phases. The thresholds are constants:
`ENDGAME_MAX_PIECES = 6`, `MIDDLEGAME_MAX_PIECES = 10`.

**`MoveClassification`**: enum for a move's classification. `BOOK` is assigned to book moves by
`AnalyzedMove`. For the others, `fromLoss(cpLoss)` returns the first category whose threshold is
not exceeded:

| Loss (centipawns) | Classification | Label shown |
|---|---|---|
| — (book move) | BOOK | Book |
| — (sound sacrifice, see `BrilliantRule`) | BRILLIANT | Brilliant !! |
| 0 – 10 | BEST | Best |
| 11 – 50 | GOOD | Good |
| 51 – 100 | INACCURACY | Inaccuracy |
| 101 – 250 | MISTAKE | Mistake |
| > 250 | BLUNDER | Blunder |

(The web interface shows these labels in French.)

**`MoveEvaluation`** (record): an evaluated move: `ply`, `san` (the move in algebraic notation,
e.g. `Nf3`), `cpBefore`, `cpAfter`. Methods `cpLoss()` (never negative: a move that improves the
position has a loss of 0) and `classification()`. Rejects `ply < 1` and `san == null`.

**`AnalyzedMove`** (record): a `MoveEvaluation` plus its `Color`, its `GamePhase` and a `book`
boolean. `AnalyzedMove.of(evaluation, phase, book)` derives the side from the ply (odd = White,
even = Black). `classification()` returns `BOOK` if the move is a book move, otherwise the
classification derived from the loss.

**`Opening`** (record): a named opening: `eco` (code A00 to E99, validated) and `name`.

**`GameAnalysis`** (record): the complete result: `opening` (null if no named opening is
recognised, or `findOpening()` for an `Optional`) and the immutable list of `moves`.
`bookMoves()` counts the book moves at the start of the game. For the move-by-move review, it also
carries the `criticalSequences`, the `reviews` (one `PlyReview` per move, same count as `moves`,
otherwise an empty list), `finalFen`, the final position, and `theoryAtExit`: the book moves
(`TheoryMove`: `san`, `uci`) that were still available instead of the first move out of theory
(computed by `DeviationFinder.theoryMoves`, empty if the game never leaves theory); the API
returns them in the `theory` field, for the opening lesson.

**`PlyReview`** (record): what is needed to replay a move on the board: `ply`, `fenBefore`
(position before the move), `uci` (move played, e.g. `e2e4`), `bestUci` / `bestSan` (Stockfish's
best move; null in a checkmate or stalemate position). `playedBest()` tells whether the move
played was the best one.

**`EngineScore`** (record): an engine's raw answer: either `CP` (centipawns, 100 = one pawn
ahead) or `MATE` (mate in N moves; negative N = you are getting mated; 0 = already mated).
- `toCentipawns()` converts to a number **capped at ±1000** (`CP_CAP`); a mate is worth ±1000.
  Why cap it? Going from 25 to 12 pawns ahead in a game that is already won is not a blunder:
  without a cap, it would count as a loss of 1,300 centipawns.
- `negate()` gives the same score from the opponent's point of view.

**`Username`** (record): Chess.com username: 3 to 25 characters (letters, digits, `-`, `_`),
lower-cased. This strict validation also protects storage, because the username is used as a
folder name (`../` is rejected). `matches(name)` compares it with a PGN header, ignoring case.

**`GameOutcome`**: enum `WIN` / `DRAW` / `LOSS`. `of(result, color)` translates `1-0`, `0-1` or
`1/2-1/2` from the player's point of view; `*` and unknown values give an empty result.

**`TimeClass`**: time control computed from the `TimeControl` header, using Chess.com's rule:
estimated duration = base time + 40 × increment; **bullet** under 3 min, **blitz** under 10 min,
**rapid** above that; **daily** if the value contains "/" (e.g. `1/86400`).

**`ImportedGame`** (record): a game as seen by the player: link, date, colour, opponent, result,
time control, opening (or null), number of book plies and full PGN. `openingFamily()` returns the
family, or "Unknown opening".

**`ScoreCard`** (record): win / draw / loss record; `score()` is
(wins + ½ draws) / games, between 0 and 1.

**`OpeningStats`** (record): the record of a family for one colour, with the details per
variation. `reliable()` is true from 5 games upwards (`MIN_RELIABLE_GAMES`).

**`Deviation`** (record): the move with which the player left theory in a game: family and
opening, colour, ply (which must match the colour), line played before, positions before and
after, move played and the moves that would have stayed in theory (each in algebraic notation
**and** in UCI notation, for the board), result, time control, link and date.

**`Uci`**: checks the format of a UCI move (`e2e4`, `e1g1` for castling, `e7e8q` for a
promotion) and that a UCI list has the same size as the matching algebraic list.

**`DeviationGroup`** (record): the same move played in the same position, grouped across several
games: record, a few example links, and an optional Stockfish `Evaluation` (`cpBefore`,
`cpAfter`, `cpLoss()`, `classification()`).

**`BrilliantRule`**: the thresholds for a brilliant move (`MIN_SACRIFICE`, `MAX_LOSS`,
`MAX_ADVANTAGE_BEFORE`, `MIN_EVAL_AFTER`). `isCandidate(sacrifice)` is the engine-free filter;
`isBrilliant(sacrifice, before, after)` applies the full rule.

**`BrilliantMove`** (record): a brilliant move found in an imported game: the move (in algebraic
and UCI notation), the capture offered to the opponent (`captureUci`, or null), material
sacrificed, evaluations before and after, opening, opponent, result, date, link and PGN.

**`WinProbability`**: `of(cp)` gives the winning chances (0 to 100, 50 when equal) using the
Lichess formula; `drop(before, after)` gives the points lost by a move.

**`EvaluatedPly`** (record): a ply with its position (FEN), its move (SAN and UCI), its
evaluations before and after (from the moving side's point of view) and its book status.
`winDrop()` and `classification()` are derived from them.

**`CriticalSequenceRule`**: the thresholds for a critical sequence (see section 4).

**`CriticalSequence`** (record): the player's colour and its `Step`s: consecutive plies that start
and end with a move by the player, each with the engine's best move (`bestSan`, `bestUci`, null if
unknown). Provides `startFen()`, `error()` (the faulty move), `cpStart()`, `cpEnd()`, `winDrop()`
and `playerMoves()`.

**`CriticalExercise`** (record): a sequence found in an imported game, with the game's context:
opening, opponent, result, time control, date, link and PGN.

**`EngineResult`** (record): the score and the best move (UCI, or null) from the same search.

**`GameFacts`** (record): the facts of a game, used for the general statistics (see section 4);
`expectedScore()` (Elo formula), `residual()` (result − expected), `eloGap()`, `hour()`,
`dayOfWeek()`.

**`Termination`**: checkmate, resignation, time, abandonment, agreement, repetition, stalemate,
insufficient material, 50-move rule, other.

**`StatBucket`** (record): the record of a group: `ScoreCard`, average expected score, average gap
from the expected score (`residual`) and its t statistic. **`Insight`** (record): a group whose gap
is notable.

**`DeviationSummary`** (record): for one family and one colour: number of games, number of times
the player left theory, number of different departing moves, score of the games concerned,
average move number of the departure, and `deviationRate()`.

### `domain.port`

**`ChessEngine`** (interface): `EngineScore evaluate(String fen)`, and `analyse(fen)`, which also
returns the best move (`EngineResult`). `analyse` has a default implementation without a best
move, so a fake test engine can stay a simple lambda; `StockfishEngine` overrides it. It is the
"contract" any engine must honour. The domain and the application depend only on it.

**`OpeningBook`** (interface): `contains(fen)` (is the position in theory?) and `name(fen)` (does
this position have an opening name?). It could be reimplemented with a Polyglot book or the
Lichess API without touching the rest. `maxPlies()` gives the length of the longest line: there is
no point replaying a game beyond it to find its opening.

**`GameSource`** (interface): `months(player)` and `monthPgn(player, month)`. Implemented by
`ChessComClient`; Lichess could be added the same way.

**`GameStore`** (interface): `months`, `save`, `read` per player and per month, plus
`importLimit` / `saveImportLimit` (the "last N games" choice; empty = whole history). Implemented
by `FileGameStore`; it could move to a database without touching the rest.

**`EvaluationCache`** (interface): evaluations already computed, per position. Implemented by
`FileEvaluationCache` (on disk, used by the application) and `InMemoryEvaluationCache` (in
memory, for tests).

**Domain exceptions**: what the web layer needs to know, without knowing the adapters:

| Exception | Meaning | Thrown by (subclass) | HTTP |
|---|---|---|---|
| `PlayerNotFoundException` | The player does not exist at the source | `ChessComClient` | 404 |
| `EngineUnavailableException` | The engine cannot be found or has crashed | `EngineException` (Stockfish) | 503 |
| `GameSourceUnavailableException` | The game source cannot be reached | `ChessComException` | 502 |

### `domain.service`: the rules of chess

**Stateless** classes **with no Spring annotations**, which use chesslib. `OpeningClassifier` and
`DeviationFinder` need the `OpeningBook`: they are created by `DomainServicesConfiguration`. The
others contain only static methods.

**`PgnParser`**: `extractSanMoves(pgn)` turns a raw PGN into a list of moves, removing:
- the headers `[Event "…"]`,
- the comments `{…}` and `; …`,
- the variations `( … )`, even nested ones (error if a parenthesis is not closed),
- the NAGs `$1` and the annotations `!`, `?`, `!?`…,
- the move numbers `1.` and `1...`,
- the result `1-0`, `0-1`, `1/2-1/2`, `*`.

**`OpeningClassifier`**: recognises a game's opening without an engine: it replays the first
moves (at most `maxPlies() + 1`) as long as the position stays in the database, and keeps the
deepest named position. If an unreadable move appears after the opening, the opening is still
recognised.

**`DeviationFinder`**: starting from an `ImportedGame` (which already knows its number of book
plies), replays the game up to the first move out of theory. Returns nothing if the game ends in
theory, if the opponent is the one who leaves it, or if the PGN cannot be read. It also computes
the moves that would have stayed in theory: each legal move is tried and kept if the resulting
position is in the database.

**`SacrificeDetector`**: the material lost by a move if the opponent answers as well as possible
on the target square (see "Brilliant moves"). Handles en passant and promotion; does not see
sacrifices that leave **another** piece hanging. `captureReplyUci` gives the capture the opponent
can make right after (with their cheapest piece), so it can be drawn on the board.

**`MaterialCounter`**: walks the 64 squares of a chesslib board and builds the `Material` used by
`GamePhase`.

**`OpeningStatsCalculator`**: groups games by (colour, family), computes the record of each group
and each variation, then sorts them (see [section 4](#chesscom-import-and-opening-results)).

**`Moves`**: conversions of a chesslib move: `uci(move)` (`e2e4`, `e1g1` for castling),
`san(fen, move)` (`Nf3`, `exd5`, `O-O`) and `sanOfUci(fen, uci)`, which turns the engine's best
move into algebraic notation (null if it is not legal).

**`GameStatistics`**: `compute(facts)` returns the records by hour, time of day, day, weekend, rank
in the session, previous game (tilt), Elo gap, length, time control and colour, the ways of winning
and losing, and the notable gaps (≥ 30 games, |t| ≥ 2.5, 10 at most).

**`KMeans`**: k-means with k-means++ initialisation, several runs, fixed seed; plus a silhouette
score on a sample. Hand-written (about a hundred lines), with no library.

**`GameClusterer`**: describes each game with 9 features plus the hour, standardises them, tries
k = 3 to 6 and keeps the best silhouette; each group gets its record, its average hour (circular
mean) and its features sorted by |z|. Fewer than 100 games: no clustering.

**`CriticalSequenceFinder`**: pure computation over a list of `EvaluatedPly`: for each move by the
player that meets the "faulty move" condition, it looks, among the player's 4 previous moves, for
the first one played outside theory from a position ≥ −0.5, then checks the total loss. It calls
no engine: the best moves are added afterwards by the application.

### `application`: the use cases

They orchestrate the domain's services and ports. They have **no chess rules of their own** and
know no adapters.

**`GameAnalyzer`** (`@Service`): the core of the analysis, see
[section 4](#4-how-an-analysis-runs). It receives a `ChessEngine` and an `OpeningBook` and returns
a `GameAnalysis`. Important details:
- **Illegal move check**: chesslib sometimes "guesses" an impossible move (`1. e5` becomes
  `e2e5`), so each move is checked against the list of legal moves.
- **Checkmate and stalemate** are detected by chesslib, without calling Stockfish (−1000 for the
  mated side, 0 for stalemate or a draw).
- **Clear error messages**: `firstUnreadableMove` finds the first unreadable move to report
  "Illegal or invalid move at ply 3: Ke3".
- For *N* moves, the engine is called at most *N + 1* times (starting position + one per move).
  The same search (`ChessEngine.analyse`) gives the evaluation **and** the best move.
- **Cache of the last 20 analyses** (`CACHE_SIZE`, in memory, LRU), keyed by the sequence of SAN
  moves: the same game sent again with other headers or comments is not re-analysed. Reopening a
  game in the express analysis is therefore instant.

**`InvalidGameException`**: thrown if the PGN is empty or contains an illegal or unreadable move.
The controller turns it into **HTTP 400**.

**`PgnSplitter` / `PgnGame`**: splits a PGN file containing several games: a new game starts at
each `[Tag "value"]` header line that follows moves. Each `PgnGame` keeps its headers, its moves
and its full text. (They stay in the application layer: this is file reading, not a chess rule.)

**`GameLibrary`** (`@Service`): orchestrates the import (`importGames`, with or without a "last N
games" limit), reading the stored games (`games`, with a cache), the opening records
(`openingStats`) and the filters (`filter` by time control, family and colour, newest to oldest).
PGN dates are parsed strictly: `2024.02.30` is rejected instead of being turned into 29 February.
**Game order**: Chess.com lists a month from newest to oldest; we do not rely on the file order,
`chronological` sorts by `UTCDate` + `UTCTime`, so that for the same date the most recent game
correctly comes first in `filter`. `latestGame(username, refresh)` refreshes the import (only the
latest months are downloaded again) and returns the latest game; without a network, it falls back
on the stored games.

**`RecentGames`** (`@Service`): the last *N* games (1 to 10) of **any username**, read directly
from Chess.com **without importing or storing them**: most recent month first, at most 3 months
back, games sorted by date and time. It reuses `GameLibrary`'s conversion (colour, result,
opening; Chess960 and games without a result are discarded). It is the basis of the express
analysis and of the Android app.

**`DeviationAnalyzer`** (`@Service`): computes the departures from theory of all games once (the
result is recomputed after each import), then provides the summary per opening (`summaries`) and
the detail of one opening (`detail`). Moves are grouped by (pieces + side to move + castling
rights, move), so transpositions are merged.

**`PositionEvaluator`** (`@Component`): evaluates a position with Stockfish (from the point of
view of the side to move, capped at ±1000), handling checkmate, stalemate and insufficient material
without calling the engine. Results go through the `EvaluationCache` (a file on disk in the
application): a position is evaluated only once, even after a restart. Engine failures are not
cached. `bestMove(fen)` gives the best move from the same search; it is kept in memory only.
After a restart, it is recomputed on demand.

**`GameFactsExtractor`**: reads `UTCDate`/`UTCTime`, `EndDate`/`EndTime`, the Elo ratings,
`TimeControl`, `Termination` and the `[%clk]` comments of each game, converts the time to the
player's time zone, sorts chronologically and rebuilds the sessions (gap ≤ 30 min). Games without
a UTC time are ignored.

**`PlayerStatistics`** (`@Service`): keeps the facts in memory until the next import and produces
the report (records, notable gaps, game types), optionally filtered by time control. Sessions are
computed over all games before the filter is applied.

**`CriticalSequenceScanner`** (`@Service`): background search for critical sequences in the N most
recent games (1 to 500): replays each game, evaluates all its positions through
`PositionEvaluator`, calls `CriticalSequenceFinder` for the player's colour, then adds the best
moves (`PositionEvaluator.bestMove`). Same principle as `BrilliantScanner`: `start` (does not
restart an identical search that is already done), `status` (games processed, sequences found,
`stale`), `results` (filterable by time control).

**`BrilliantScanner`** (`@Service`): background search for brilliant moves: `start` (does not
restart a search that is running or already done on the same games), `status` (state, progress,
`stale` if new games have been imported since), `results` (filterable by time control, newest to
oldest). Results are kept in memory; after a restart, the search has to be run again, which is
fast thanks to the evaluation cache.

### `infrastructure.stockfish`: the Stockfish adapter

**`StockfishEngine`** (`@Component`, implements `ChessEngine`): drives `stockfish.exe`:
- `ensureStarted()` starts the process on the first call, sends `uci`, sets `Threads` and `Hash`,
  and waits for `readyok`;
- `evaluate(fen)` sends `position fen …` then `go depth N`, reads lines until `bestmove` and keeps
  the **last** score, the one at maximum depth;
- `synchronized`: one analysis at a time, because a Stockfish process can only run one search at a
  time;
- if Stockfish cannot be found or dies, the process is cleaned up and an `EngineException` is
  thrown. The next call will try to restart it;
- `close()` / `@PreDestroy` sends `quit` when the application shuts down.

**`UciParser`**: utility class that reads Stockfish's text lines:
- `parseScore("info depth 18 … score cp 34 …")` → `EngineScore.cp(34)`;
- ignores partial scores (`lowerbound` / `upperbound`) and lines without a score;
- `isBestMove(line)` detects the end of a search.

**`StockfishProperties`** (`@ConfigurationProperties` record): reads `chessalizer.stockfish.*` from
`application.properties`. Defaults: `path=stockfish`, `depth=16`, `threads=2`, `hashMb=128`.
Rejects an empty path and numbers ≤ 0.

**`EngineException`**: Stockfish not found, crashed or not responding. Extends
`EngineUnavailableException` (domain), which the controller turns into **HTTP 503**.

### `infrastructure.openings`: the opening database adapter

**`LichessOpeningBook`** (`@Component`, implements `OpeningBook`): at startup, reads the 5
`openings/*.tsv` files (format `eco<TAB>name<TAB>pgn`) and **replays each line** with chesslib:
- each position along the way is added to the set of book positions;
- the final position of the line gets its name (for duplicates, the first one is kept);
- an unreadable line is skipped with a warning in the logs, and a missing file makes startup fail;
- `key(fen)` keeps only the pieces, the side to move and the castling rights. The move counters
  and the en passant square are ignored, because chesslib writes the en passant square after every
  two-square pawn push, which would break transpositions.

Loading takes a fraction of a second (7,981 positions). The data stays in memory (one `HashMap`
and one `HashSet`).

### `infrastructure.chesscom`: the Chess.com adapter

**`ChessComClient`** (`@Component`, implements `GameSource`): uses the JDK's `HttpClient` (no added
library):
- `months` queries `/games/archives` and extracts the months from the returned URLs (404 →
  `PlayerNotFoundException`);
- `monthPgn` downloads `/games/YYYY/MM/pgn` (404 → empty text);
- on a 429, a 5xx error or a network error, it retries (3 attempts by default, doubling the wait
  each time). Other errors are thrown immediately as a `ChessComException`, which extends
  `GameSourceUnavailableException` (domain) and becomes **HTTP 502**.

**`ChessComProperties`**: `chessalizer.chesscom.*`: `base-url`, `user-agent`, `max-attempts`,
`retry-delay-ms`, `timeout-seconds`.

### `infrastructure.storage`: the disk adapter

**`FileGameStore`** (`@Component`, implements `GameStore`): one `<dir>/<username>/<YYYY-MM>.pgn`
file per month. The "last N games" choice is in `<dir>/<username>/import-limit.txt` (missing or
unreadable = whole history). Writing goes through a temporary file followed by a rename, so a file
is never half-written. Files that do not match the naming format are ignored.

**`GameStorageProperties`**: `chessalizer.games.dir` (`data/games` by default, relative to the
folder the app is started from).

**`FileEvaluationCache`** (`@Component`, implements `EvaluationCache`): a text file of
`position TAB centipawns` lines, read at startup and appended to line by line. It is configured by
`chessalizer.evaluations.file`, whose name includes the depth (`data/evaluations-depth16.tsv`):
changing the depth starts from a clean cache. Damaged lines are ignored.

**`InMemoryEvaluationCache`** (implements `EvaluationCache`): in-memory cache only, with no Spring
annotation: it is used by tests, while the application uses `FileEvaluationCache`.

### `infrastructure.config`: wiring

**`DomainServicesConfiguration`** (`@Configuration`): declares as Spring beans the domain services
that need a port (`OpeningClassifier`, `DeviationFinder`, with the `OpeningBook`). It is the only
place where the domain and Spring meet.

### `web`: the HTTP API

**`AnalysisController`** (`@RestController`):
- `POST /api/analysis`, body in `text/plain` (the PGN), JSON response:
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
  `opening` is `null` if no opening is recognised. Each move also carries `fen` (position before
  the move), `uci`, `bestUci` and `bestSan`; the response contains `finalFen`,
  `criticalSequences` and `headers` (players, Elo, result, date, time control, termination, link),
  read from the PGN;
- `AnalysisResponse` and `MoveResponse` (nested records): the JSON format returned. They copy the
  computed values (`cpLoss`, `classification`, `bookMoves`), because Jackson does not serialise a
  record's methods;
- errors are handled in the standard `ProblemDetail` format: **400** (invalid PGN), **503**
  (engine unavailable).

**`LibraryController`** (`@RestController`, prefix `/api/players/{username}`):

| Request | Role |
|---|---|
| `POST /import?last=200` | Imports the games (no `last` = whole history; the choice is saved): `{availableMonths, downloadedMonths, games, skipped, limit}` |
| `GET /recent?count=3` | The last `count` games (1 to 10), read from Chess.com without importing (about 2 s) |
| `POST /last-game?refresh=true` | Refreshes the import and returns the latest stored game |
| `GET /openings?timeClass=BLITZ` | Records per family and per colour, worst to best, with the variations; `limit` = the last import's choice |
| `GET /games?family=…&color=WHITE&timeClass=…` | Filtered games (date, opponent, result, opening, link, PGN) |
| `GET /stats?timeClass=…` | General statistics: records per dimension (`HOUR`, `DAYPART`, `WEEKDAY`, `WEEKEND`, `SESSION`, `STREAK`, `ELO_GAP`, `LENGTH`, `TIME_CLASS`, `COLOR`), notable gaps, ways of winning and losing, game types |
| `POST /critical/scan?games=20` | Starts the search for critical sequences in the N most recent games |
| `GET /critical?timeClass=…` | Search status (`requestedGames`, `gamesTotal`, `gamesDone`, `found`, `stale`) and the exercises found, each with its full sequence (positions, moves, evaluations, best moves) |
| `POST /brilliants/scan` | Starts the background search for brilliant moves (or returns its status if it is running / up to date) |
| `GET /brilliants?timeClass=…` | Search status (`state`, `candidates`, `evaluated`, `found`, `stale`) and the brilliant moves found, with the position (`fen`), the move (`san` + `uci`) and the capture offered (`captureUci`) |
| `GET /deviations?timeClass=…` | Departures from theory per family and colour, most to least frequent (no engine) |
| `GET /deviations/detail?family=…&color=…&timeClass=…&evaluate=true` | Departing moves for one opening: line, position (`fen`), move played (`san` + `uci`), book moves (`theoryMoves` + `theoryUci`), colour, record, Stockfish judgement, links |

Errors: invalid username or parameter → **400**, unknown player → **404**, Chess.com unavailable
→ **502**.

### Web interface

Two pages served by Spring, with no external library, sharing these files:

| File | Role |
|---|---|
| `static/style.css` | Shared styles (colours, tables, board, review), dark mode, phone layout |
| `static/board.js` | Shared code: labels, formats, static **SVG board** (`boardSvg`, arrows, badges), **animated board** (`animatedBoard`), evaluation graph (`reviewGraph`), accuracy |
| `static/review.js` | **Game review** (`gameReview`): express page and Android app |
| `static/lesson.js` | **Opening lesson** (`openingLesson`): line to remember, opening mistakes, exercise |
| `static/index.html` | The full application (`/`) |
| `static/express.html` + `static/express.js` | The lightweight **Express analysis** page (`/express.html`), also bundled as is in the Android app |

The interface is in French; the labels quoted below are translations.

**`static/index.html`** calls `POST /api/analysis` and shows the recognised opening, a summary per
side (average loss **excluding book moves**), an evaluation graph and the table of moves. At the
top, a link leads to the express analysis.

**`static/express.html`**: **"Express analysis: your last 3 games"**: a username (any username, no
import needed), a button, and the last 3 games arrive. They are analysed **one at a time** (about
30 to 40 s each on the server); the first one ready opens straight away and the others fill in
while you look at it. `express.js` goes through an `expressApi` object with two implementations:
**HTTP** in the browser (`GET /recent`, `POST /api/analysis`) and a **native bridge** in the
Android app (see [section 9](#9-android-app-express-analysis)), which also reports progress
position by position. On a phone, the games scroll along a single row.
The review (`gameReview`, in `review.js`) is designed for the phone first, in the style of
Chess.com:
- **animated board** (`animatedBoard`, in `board.js`): each piece is an element kept from one
  position to the next, and it **slides** to its new square (0.22 s CSS transition). The move
  played tells which piece moves, forwards and backwards; castling, en passant, promotion and
  multi-move jumps are matched by piece type, to the nearest piece. Captured pieces fade out, and
  reappear when you step back;
- **quality badge on the board** for **every** move, in the corner of the target square: book,
  `!!`, `★` (best), `✓` (good), `?!`, `?`, `??`, with the from and to squares tinted in the same
  colour;
- **the board takes up almost the full width** of the phone (narrow margins, thin evaluation bar)
  and opening a game scrolls it to the top of the screen; on a large screen, it is limited by the
  window height;
- **navigation**: swipe on the board (left = next move, right = previous; a mostly vertical gesture
  scrolls the page), two **big ◀ ▶ buttons** (no Start / End buttons next to them: they jumped to
  the end of the game by mistake), a strip of moves that scrolls and centres on the current move
  (phone), a list in columns (large screen), clickable graph, keyboard ← → Home End;
- **Android app** (`html.app`, also with `express.html?app` in a browser): **dark theme** enforced
  (`data-theme="dark"`; on the web, the theme follows the system) and **fixed screens** instead of
  a scrolling page: the list of games, then the game full screen (`#express-screen`) with a bar
  (back, opponent, tabs) and three tabs. **Board**: players, board, strip of moves, current move,
  ◀ ▶ at the bottom; nothing scrolls, the board is sized so that everything fits
  (`min(width, 100dvh − 350px)`), and swiping only changes moves. On the very first opening, an
  overlay on the board shows the gesture (animated finger, "left: next move, right: previous
  move"); it fades out on "OK" and never comes back (`chessalizer.swipeHintSeen` in
  `localStorage`). **Summary**: accuracy, moves by quality, graph (tapping it jumps to that move on
  the board), Chess.com link. Android's back button closes the game (`history.pushState`, then
  `OnBackInvokedCallback` in `MainActivity`, registered only when the WebView can go back).
  Android 15+ draws under the system bars: `MainActivity` offsets the page by their height;
- **opening lesson** (`lesson.js`, **Opening** tab in the app, below the review on the web), to
  remember the line and not repeat the same mistake: (1) **the line to remember**, replayed move by
  move on an animated board (your moves outlined), up to the departure from theory: the move played
  in red, the book moves (`theory`) in green, and who left theory; (2) **what you should have
  played**: your 5 most costly mistakes in the opening phase (inaccuracy, mistake, blunder), a mini
  board with both arrows, the loss in pawns, the best move, a "See in the game" button;
  (3) **practise**: for each of your book moves, the departure from theory and each mistake, tap
  the piece then the target square; two tries before the answer is shown (green arrow), progress
  bar, "first try" score and "Start again";
- evaluation bar, players and Elo, board oriented from the player's side, "Flip" button;
- "show the best move" checkbox: red arrow for the move played, green for Stockfish's (not for book
  moves);
- accuracy per side (Lichess formula) and number of moves per category.

The **"My Chess.com games"** section lets you enter your username (remembered in the browser),
import your games and filter by time control. If the username is already remembered and its games
already imported, the table is shown as soon as the page opens, with no call to Chess.com.

The openings table is **paginated (15 per page)** and can be sorted on the page: **most played**
first (default), or **worst scores** first (the order returned by the API). A bar shows the split
between wins, draws and losses. Clicking an opening shows its variations and games, with an
**Analyse** button that sends the game to Stockfish.

The **"Departures from theory"** tab lists, with the same pagination, the openings in which the
player most often leaves theory themselves. Clicking an opening shows each departing move with the
line played before it, the number of games, Stockfish's judgement (badge and loss in centipawns)
and the **"Should have played"** column, which gives the book moves to learn.

Above the table, a **board** shows the position of the selected departing move (the first one by
default; clicking a row changes it), seen from the player's side. A **red arrow** shows the move
played, **green arrows** show the book moves, with Stockfish's judgement next to them and "See the
game on Chess.com" buttons. You can judge the move before deciding whether to open the game. The
board is drawn in SVG on the page, with no library: the pieces are the Unicode characters ♚♛♜♝♞♟,
and the arrows use the `uci` / `theoryUci` fields (from and to squares, e.g. `f8b4`) sent by the
API.

The **"Statistics"** tab shows, from your games and without an engine: the notable gaps written as
sentences ("At night, you score 6.6 points more than your Elo predicted"), **donuts** (results,
ways of losing, ways of winning, time controls, game types), **diverging bars** of the gap from
Elo (by hour, day, rank in the session and previous game), tables (rank in the session, tilt,
opponent, length, time control, colour), and the k-means game types with their distinctive
features, their score and the quality of the clustering.

The **"Critical sequences"** tab lets you choose the number of recent games (10 to 100), starts the
search, shows its progress and then the paginated list of sequences (moves, evaluation and winning
chances before and after, faulty move, opening, opponent, result). Above it, an **exercise
player** replays the selected sequence ply by ply on the board: in **exercise mode**, your moves
stay hidden ("?") until you click **Reveal**; then your move appears as a red arrow and
Stockfish's as a green arrow; the opponent's replies are grey arrows. The same player appears in
the **analysis of a game** ("Critical sequences of the game" panel, for both sides). The response
of `POST /api/analysis` therefore also contains `criticalSequences`.

The **"Brilliant moves"** tab starts the search and shows a progress bar (updated every 2 s), a
summary (count per colour, share of games won afterwards, openings where they are most frequent)
and the paginated list, with an **Analyse** button to review the game. Above the list, the same
**board** as for departures from theory shows the position of the selected move (the first one by
default; the selection is kept while the list fills up): a **blue arrow** for the brilliant move
and a **dashed grey arrow** for the capture offered to the opponent, i.e. what is being
sacrificed. Next to it: the opening, the opponent, the result, the material sacrificed, the
evaluation before and after, a button to Chess.com and a button to analyse the game on the page.
In the analysis of a game, a brilliant move has its blue "Brilliant !!" badge and a dot on the
evaluation graph. The analysis section offers 3 examples (Scholar's Mate, the Opera Game, an
illegal move).

---

## 6. Configuration

`src/main/resources/application.properties`:

```properties
chessalizer.stockfish.path=${STOCKFISH_PATH:stockfish}   # path to the executable
chessalizer.stockfish.depth=16                           # search depth (higher = more accurate and slower)
chessalizer.stockfish.threads=2
chessalizer.stockfish.hash-mb=128
```

The path is read from the **`STOCKFISH_PATH`** environment variable. If it is not set, the
application looks for a `stockfish` program on the PATH.

```properties
chessalizer.chesscom.base-url=https://api.chess.com/pub
chessalizer.chesscom.user-agent=chessalizer
chessalizer.games.dir=data/games          # where imported games are stored
chessalizer.evaluations.file=data/evaluations-depth${chessalizer.stockfish.depth}.tsv
```

**Stockfish threads**: on the development laptop's processor (Core Ultra 7 155U, 2 performance
cores plus efficiency cores), going from 2 to 8 threads **slowed down** the analysis (0.8 → 0.33
sacrifices per second). The value therefore stays at 2. On a machine with more performance cores,
increasing it may help.

---

## 7. Tests

| Test class | What it checks | Needs Stockfish? |
|---|---|---|
| `GamePhaseTest`, `MaterialTest`, `MoveClassificationTest`, `OpeningTest`, `AnalyzedMoveTest`, `EngineScoreTest` | Domain rules, boundaries (6/7 and 10/11 pieces, back rank 3/4, losses 10/11, 50/51…, ±1000), phase never going backwards | No |
| `PgnParserTest` | Headers, comments, nested variations, NAGs, results, empty or malformed PGN | No |
| `MaterialCounterTest` | Counting material on FENs (kings only, promotions, developed pieces) | No |
| `LichessOpeningBookTest` | Loading the database, names (French Defense, Najdorf), transpositions, positions out of theory | No |
| `GameAnalyzerTest` | Point-of-view flip, blunders, checkmate, stalemate, illegal moves, promotion, castling, book moves, leaving theory for good, phases… with a **fake engine** | No |
| `UciParserTest` | Reading UCI lines (cp, mate, bounds, invalid lines) | No |
| `UsernameTest`, `GameOutcomeTest`, `TimeClassTest`, `ScoreCardTest`, `ImportedGameTest` | Valid and invalid usernames (`../`, accents, lengths 2/3 and 25/26), results, time control boundaries (179/180 s, 599/600 s), score | No |
| `PgnSplitterTest`, `OpeningClassifierTest`, `OpeningStatsCalculatorTest` | Splitting multi-game files, opening recognition, grouping and sorting | No |
| `GameLibraryTest` | Full import with a fake source: colour, skipped games, incremental import, filters, impossible dates, last N games (months downloaded, choice saved, back to whole history) | No |
| `RecentGamesTest` | Latest games without storage: Chess.com order (most recent first), time for the same date, previous months, 3-month limit, bounds 1 / 10, latest game with offline fallback | No |
| `GameReviewDataTest` | Review data: position before each move, UCI, best move, checkmate, analysis cache (same game, bounded size) | No (fake engine) |
| `ChessComClientTest` | Against a **local fake HTTP server**: 404, 429 retried, 5xx, network error, User-Agent | No (no Internet calls) |
| `FileGameStoreTest` | Writing and reading, replacement, foreign files, separation between players, import limit (missing, damaged file) | No |
| `SacrificeDetectorTest`, `BrilliantRuleTest` | Exchanges (defended piece, pin, en passant, promotion, checkmate), boundaries 199/200, 20/21 cp, +3, −1 | No |
| `BrilliantScannerTest`, `FileEvaluationCacheTest` | Background search (found, rejected, no duplicates, restart after an import, engine failure), disk cache after a restart, damaged lines | No (fake engine) |
| `DeviationModelTest`, `DeviationFinderTest`, `PositionEvaluatorTest`, `DeviationAnalyzerTest` | Departure by the player or by the opponent, the Bongcloud as theory, book moves suggested, grouping, cache, limit of 20 evaluations, Stockfish unavailable | No (fake engine) |
| `StockfishPropertiesTest` | Configuration validation | No |
| `StockfishEngineTest` | Clear error if the executable is missing; **with the real engine**: mate in 1 found, balanced starting position | Only 2 tests (skipped if `STOCKFISH_PATH` is not set) |
| `ChessalizerApplicationTests` | The Spring context starts | No |
| `WinProbabilityTest`, `CriticalSequenceTest`, `CriticalSequenceFinderTest` | Lichess formula, symmetry, rule boundaries (−0.5 / −1 / 25 points), slide over several moves, game already lost, several sequences, book moves, both sides | No |
| `CriticalSequenceScannerTest` | Background search: blunder found outside theory, most recent games only, cache, engine failure | No (fake engine) |
| `GameStatisticsTest`, `KMeansTest`, `GameClustererTest` | Elo formula, group boundaries (hours 5/6, 21/22; Elo ±50/150; 40/100 plies), notable gap detected, small groups ignored, k-means on obvious clusters, reproducibility, silhouette, clustering independent of the result | No |
| `GameFactsExtractorTest` | UTC → Paris conversion (summer/winter time, past midnight), sessions (exactly 30 min / 31 min), losing streaks, clocks, terminations | No |
| `ArchitectureTest` (ArchUnit) | The 6 rules of the hexagonal architecture (see [section 3](#rules-checked-by-architecturetest-archunit)) | No |

To run them: `.\mvnw test`, after setting `STOCKFISH_PATH` to also run the tests that use the
real engine.

---

## 8. Known limitations

- **Synchronous analysis**: the HTTP request waits for the analysis to finish (about 1 s for 7
  moves, 5 s for 33 plies at depth 16).
- **A single shared Stockfish**: two simultaneous analyses run one after the other.
- **No time limit** on the Stockfish side: if the engine hung without stopping, the request would
  wait.
- **Only the main line** of the PGN is analysed; variations are ignored.
- **One game per request**; a PGN containing several games is not split.
- **Theory limited to named lines**: the Lichess database usually stops after 10 to 20 plies,
  whereas a real opening book goes much further. A move played by masters but missing from the
  database is judged like any other.
- **Simplified game phase**: Lichess's piece "mixedness" criterion is not used, only the number of
  pieces and the back ranks.
- **Synchronous import**: the request waits for the import to finish. The first import of a large
  account is long (about 2 min 40 s for 115 months and 34,000 games), and the page shows no
  progress.
- **Full re-read after each import**: all stored games are read and classified again (about 30 s
  for 34,000 games, 1 to 3 s for a few thousand).
- **Records based on the result only**: a loss at move 60 counts against the opening played. A
  Stockfish evaluation at the point of leaving theory is the planned next step to correct this bias.
- **"Leaving theory" does not mean "making a mistake"**: the database only contains named lines.
  Many departing moves are judged "best move" by Stockfish: they are simply deeper than the
  database. The opening summary counts every departure; it is the "Judgement" column in the detail
  that separates real mistakes.
- **Only the 20 most frequent departing moves** of an opening are judged by Stockfish.
- **General statistics**: gaps are judged against the Elo at the time of the game; the time left
  and the length, used by the k-means, are known at the end of the game and therefore partly linked
  to the result. The time zone is the same for every game (no travel).
- **Critical sequences**: about 40 s per game on the first search, because every position is
  evaluated. Only the **first** faulty move of a collapse is kept; a slow slide made of small
  inaccuracies (under 10 points each) is not considered critical.
- **Brilliant moves**: the search over all games is long the first time (about 1 h 20 for 5,000
  games on a laptop). Sacrifices that leave **another** piece hanging are not detected. The list of
  brilliant moves found is kept in memory: after a restart, the search has to be run again, which
  is fast thanks to the evaluation cache.
- **Express analysis**: 3 games take 1 to 2 minutes in total the first time (shared Stockfish,
  games analysed one after the other). `GameAnalyzer` does not use the disk cache of evaluations:
  its cache of 20 analyses is in memory and is lost on restart.
- **En passant square ignored** when recognising book positions: two positions that differ only by
  an en passant right are considered identical. This has no effect in practice.
- **Android app**: **arm64** phones only (almost all phones since 2017), Android 8 or later.
  83 MB APK, 80 MB of which is Stockfish and its neural network. The analysis stops if the app is
  closed (no background service). Critical sequences are not returned (the express review does not
  show them).

---

## 9. Android app (express analysis)

A small app (**`android/`** folder, a Gradle project separate from the Maven project) that contains
only the express analysis, **with Stockfish bundled**: no connection to the server, only to the
Chess.com public API. It is installed by hand (APK, not on the Play Store).

```text
┌─────────────── phone ───────────────────────────────────────────────────┐
│  WebView: express.html + express.js + board.js + review.js + style.css  │
│      │  window.ChessalizerAndroid.call(id, "recent" | "analyse", arg)    │
│      ▼                                ▲ __chessalizerReply / __Progress  │
│  MainActivity.Bridge ── one thread ───┘                                  │
│      ▼                                                                   │
│  ExpressService ──► RecentGames ──► ChessComHttpSource ──► api.chess.com │
│      └──────────► GameAnalyzer ──► ProgressEngine ──► StockfishEngine    │
│                                                         └► libstockfish.so (UCI process) │
└─────────────────────────────────────────────────────────────────────────┘
```

**Nothing is duplicated**: at build time, Gradle copies into `app/build/generated/shared`:
- the server's **Java core**: all of `domain`, `GameAnalyzer`, `RecentGames`, `GameLibrary`,
  `PgnSplitter`, the opening database (`LichessOpeningBook` and `openings/*.tsv`) and the
  `StockfishEngine` driver;
- the 4 files of the express page;
- the **Stockfish 19 executable for Android arm64**, renamed `libstockfish.so`. Android only
  extracts native libraries into an executable folder (`nativeLibraryDir`, with
  `useLegacyPackaging`): this is how chess apps bundle an engine;
- Stockfish's licence (GPL v3), in `assets/web/stockfish-licence.txt`.

The shared code is compiled as Java 17 for Android 8+ (`minSdk 26`), with Java library
*desugaring*. **Android lint** (`./gradlew lintDebug`) blocks any call to a Java API that is too
recent for old phones: this is why the core avoids `List.getFirst()`, `List.reversed()`,
`Stream.takeWhile` and `StringBuilder.isEmpty()`. The Spring annotations in the shared code are
only used at compile time (`compileOnly`).

App-specific classes (`fr.mehdi.chessalizer.android`):

| Class | Role |
|---|---|
| `MainActivity` | WebView on `https://appassets.androidplatform.net/assets/web/express.html` (`WebViewAssetLoader`, so that `localStorage` keeps the username), JavaScript bridge, external links opened in the browser, Stockfish stopped when the app closes, reload if the renderer crashes. `ExpressService` (opening database: several seconds on first launch) is built on the worker thread, never on the main thread |
| `ExpressService` | The wiring (the equivalent of the Spring configuration): `RecentGames` + `GameAnalyzer` on the Android adapters, with no storage. Depth **14** (16 on the server), 2 threads, 64 MB of hash |
| `ChessComHttpSource` | `GameSource` adapter using `HttpURLConnection` (`java.net.http` does not exist on Android), 3 attempts on 429 / 5xx |
| `ProgressEngine` | Decorator around the engine that counts the positions analysed, for the progress bar |
| `ChessalizerApp`, `CrashReport` | Any uncaught exception is written to `crash.txt`; on the next launch, a dialog shows the error (with a "Copy" button), so it can be passed on without a USB cable |
| `ExpressJson` | Same JSON as the server's responses, so that `express.js` works identically |

**Building the APK** (Android SDK in `~/tools/android-sdk`, Stockfish for Android in
`~/tools/dl-stockfish-android`, paths configurable with `local.properties` and
`-PstockfishBinary=…`):

```bash
cd android && ./gradlew lintDebug testDebugUnitTest assembleDebug
```

The APK is output to `android/app/build/outputs/apk/debug/app-debug.apk`. To install it: copy it to
the phone and open it (allow installs from that source), or, with the phone plugged in over USB and
debugging enabled, `adb install -r app-debug.apk`.

Tests (JVM, no phone needed): `ExpressServiceTest` (JSON fields read by the page, game order,
progress, cache, errors, and the PC's real Stockfish if `STOCKFISH_PATH` is set) and
`ChessComHttpSourceTest` (against a local fake HTTP server: 404, 429 retried, 503, server down).
