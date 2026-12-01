# Chessalizer

Chessalizer analyses your chess games to show **why** you lose, not just how often.

It imports your games from Chess.com, has the **Stockfish** engine review them move by move, and
turns the results into practical feedback: the openings that cost you points, the moves where you
leave theory, the short sequences where a good position collapses, your brilliant moves, and when
and how you play best.

Built with **Java 25** and **Spring Boot 4**, following a hexagonal architecture that is checked
on every build.

## Features

| Feature | What it gives you |
|---|---|
| **Game analysis** | Paste a PGN and get each move classified (book, best, good, inaccuracy, mistake, blunder, brilliant), the opening name, the game phases and an evaluation graph. |
| **Chess.com import** | Imports your whole history or your last N games, incrementally, and keeps them on your disk. |
| **Opening results** | Win/draw/loss record for each opening family and colour, from worst to best. |
| **Departures from theory** | Where you leave opening theory, how it went, and the book moves you should learn instead, shown on a board. |
| **Critical sequences** | The few moves where an equal or better position turned into a real advantage for your opponent, replayable as exercises. |
| **Brilliant moves** | Finds your sound sacrifices across all your games, in the background. |
| **Statistics** | Your results by hour, day, session, losing streak, Elo gap and more, compared with what your Elo predicted; game types found by k-means clustering. |
| **Express analysis** | Your last 3 games reviewed move by move, with no import: a phone-first page, also available as an Android app with Stockfish built in. |

The web interface is in French.

## How it works

```
PGN → chesslib replays the game → Lichess opening database (book or not?)
    → Stockfish evaluates each position → loss per move → classification
```

- **Stockfish** runs as a separate local process, driven over the UCI protocol. Analysing a game
  needs no Internet connection.
- **Opening theory** comes from the Lichess opening database (CC0), bundled with the app.
- **Chess.com** is the only outgoing connection: its public, read-only API, used only when you
  import games. Only the username you enter is sent.
- **Evaluations are cached on disk**, so a position is only ever sent to Stockfish once.

The code follows a hexagonal (ports and adapters) architecture: the business core has no
dependency on Spring, Stockfish, HTTP or the disk. ArchUnit tests enforce these rules on every
build.

Full documentation: [architecture (English)](docs/ARCHITECTURE.en.md) ·
[architecture (français)](docs/ARCHITECTURE.md)

## Tech stack

- Java 25, Spring Boot 4.1 (Web MVC, Validation, Actuator)
- [chesslib](https://github.com/bhlangonijr/chesslib) for the rules of chess (Apache 2.0)
- [Stockfish](https://stockfishchess.org/) 19 as the engine (GPLv3, run as a separate program)
- [Lichess opening database](https://github.com/lichess-org/chess-openings) (CC0)
- JUnit 5 and ArchUnit for tests; Maven wrapper for the build
- Plain HTML, CSS and JavaScript for the web interface (no framework, SVG chessboard)
- Android (Gradle, WebView) for the express analysis app

## Getting started

### Prerequisites

- **JDK 25**
- **Stockfish**: download it from [stockfishchess.org](https://stockfishchess.org/download/).
  Maven is not needed: the project includes the Maven wrapper.

### Run

Tell the app where Stockfish is, unless `stockfish` is already on your `PATH`:

```powershell
$env:STOCKFISH_PATH = "C:\path\to\stockfish.exe"      # Windows PowerShell
```

```bash
export STOCKFISH_PATH=/path/to/stockfish              # macOS / Linux
```

Start the application:

```bash
./mvnw spring-boot:run        # on Windows: .\mvnw.cmd spring-boot:run
```

Then open:

- http://localhost:8080: the full application
- http://localhost:8080/express.html: the express analysis of your last 3 games

The app starts without Stockfish, but game analysis then returns HTTP 503.

### Test

```bash
./mvnw test
```

All tests run without Stockfish, using a fake engine. If `STOCKFISH_PATH` is set, two extra tests
also run against the real engine.

## Configuration

Settings live in [`src/main/resources/application.properties`](src/main/resources/application.properties):

| Property | Default | Meaning |
|---|---|---|
| `chessalizer.stockfish.path` | `${STOCKFISH_PATH:stockfish}` | Path to the Stockfish executable |
| `chessalizer.stockfish.depth` | `16` | Search depth: higher is more accurate and slower |
| `chessalizer.stockfish.threads` | `2` | Engine threads |
| `chessalizer.stockfish.hash-mb` | `256` | Engine hash table size, in MB |
| `chessalizer.games.dir` | `data/games` | Where imported games are stored |
| `chessalizer.timezone` | `Europe/Paris` | Time zone used for the time-of-day statistics |

## Main API endpoints

| Request | Description |
|---|---|
| `POST /api/analysis` | Analyse a game (body: PGN as `text/plain`) |
| `POST /api/players/{username}/import?last=200` | Import a player's games from Chess.com |
| `GET /api/players/{username}/openings` | Results per opening |
| `GET /api/players/{username}/deviations` | Departures from theory |
| `GET /api/players/{username}/stats` | General statistics |
| `GET /api/players/{username}/recent?count=3` | Latest games, without importing |

Errors use the standard `ProblemDetail` format. The full list of endpoints is in the
[architecture document](docs/ARCHITECTURE.en.md#web-the-http-api).

## Android app

The [`android/`](android) folder contains a small app for the express analysis, with Stockfish
bundled: it talks only to the Chess.com public API, not to the server. It reuses the server's Java
core. See [section 9 of the architecture document](docs/ARCHITECTURE.en.md#9-android-app-express-analysis)
for how to build and install it.

## Project layout

```
src/main/java/fr/mehdi/chessalizer/
├── domain/           business core: model, chess rules, ports (no Spring)
├── application/      use cases: analysis, import, background scanners
├── infrastructure/   adapters: Stockfish, Chess.com, opening database, disk storage
└── web/              REST controllers
src/main/resources/
├── openings/         Lichess opening database
└── static/           web interface
android/              Android express analysis app
docs/                 architecture documentation
```

## Data and privacy

Imported games and the evaluation cache are stored locally in `data/`, which is excluded from Git.
Nothing is sent anywhere except the username, to the Chess.com public API, when you import games.

## Licences of third-party components

- **Stockfish** is licensed under the GPLv3. Chessalizer runs it as a separate program and does
  not include it in this repository. The Android app bundles the Stockfish binary together with its
  licence: anyone distributing that APK must comply with the GPLv3.
- **chesslib** is licensed under Apache 2.0.
- **The Lichess opening database** is in the public domain (CC0).
