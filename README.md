# CARF XML Parser Demo

A streaming XML parser + validator for **CARF** (Crypto-Asset Reporting
Framework) messages, sized to handle files up to **250 MB** with
constant memory. Built to demo a production-shaped pipeline: strong
types, accumulating errors, capped concurrency, streaming downloads.

The XSDs under `data/schemas/` are the official OECD CARF schemas and
are treated as the **sole source of truth** for validity — the code
adds no rules on top.

## What this demonstrates

- **Streaming SAX parsing** — reads XML as a stream of events; never
  loads the whole document into memory.
- **Schema validation against the OECD CARF XSD bundle** — happens in
  the same streaming pass as data extraction.
- **Accumulating errors with `ValidatedNec`** — the parser reports
  *every* problem in a file instead of failing on the first.
- **Strongly-typed error ADT** — callers can pattern-match on
  `SchemaViolation` / `BadDate` / `BadDateTime` / `FatalXmlError` /
  `IoFailure`.
- **Security hardening** — XXE, external entities, and doctypes are
  disabled.
- **Concurrent validation** — dedicated thread pool + semaphore, caps
  in-flight parses independently of pool size.
- **Streaming download** — the parser accepts any `InputStream`, so an
  HTTP response body streams straight into the SAX parser without ever
  hitting disk.
- **XML generator** — produces schema-valid CARF at 1 / 10 / 50 / 100 /
  250 MB using StAX so the generator itself never exceeds a small
  memory budget.
- **Perf harness** — measures throughput (files/s, MB/s), p50/p95/p99
  per-file latency, and memory delta across a concurrent batch.

## Why streaming matters

A 250 MB DOM parse (`scala-xml`) needs roughly 1 GB of RAM. SAX processes
the file as a stream of events — "element started", "text content",
"element ended" — so memory stays flat regardless of file size.

## File layout

```
xml-parser-demo/
├── build.sbt
├── project/
│   └── build.properties
├── data/
│   ├── schemas/                             -- CARF XSD bundle (see README there)
│   │   ├── CARFXML_v1.5.xsd                   - root schema
│   │   ├── oecdcarftypes_v5.0.xsd             - STF common types
│   │   ├── isocarftypes_v1.1.xsd              - ISO country/currency codes
│   │   └── README.md
│   ├── generated/                           -- populated by XmlGenerator
│   ├── scenarios/                           -- named behavioural fixtures (see its README)
│   ├── valid-carf.xml
│   └── invalid-carf.xml
└── src/main/scala/
    ├── models/
    │   ├── CarfMessage.scala                -- MessageSpec / CarfBody / ParsedCarfMessage
    │   └── ParseError.scala                 -- sealed error ADT
    ├── parsing/
    │   ├── SchemaLoader.scala               -- compiles XSDs once, thread-safe
    │   ├── CarfMessageHandler.scala         -- namespace-aware SAX handler
    │   └── CarfParser.scala                 -- wires SAX + schema + errors
    ├── http/
    │   └── StreamingDownloader.scala        -- JDK HttpClient, streaming body
    ├── concurrent/
    │   └── ParallelValidator.scala          -- pool + semaphore
    └── apps/
        ├── Demo.scala                       -- runnable walkthrough
        ├── XmlGenerator.scala               -- makes 1/10/50/100/250 MB CARF files
        ├── ScenarioGenerator.scala          -- regenerates the too-many-errors fixture
        ├── PerformanceTest.scala            -- parallel validation timings
        └── WorstCasePerformanceTest.scala   -- 250 MB all-deletions single-file timing

src/test/scala/                              -- ScalaTest suites, one per prod file
├── testkit/CarfFixtures.scala               -- shared inline XML samples
├── models/                                  -- ParseError render, model construction
├── parsing/                                 -- SchemaLoader, CarfParser, handler branches
├── concurrent/ParallelValidatorSpec.scala   -- pool + semaphore + shutdown
├── http/StreamingDownloaderSpec.scala       -- local HttpServer, 2xx / 4xx / 5xx
└── apps/                                    -- Demo, XmlGenerator, PerformanceTest
```

## Domain model

Only the fields useful for routing + summarising are extracted; the
XSD is what decides validity.

```scala
final case class ParsedCarfMessage(
  spec: MessageSpec,
  bodies: List[CarfBody],
)

final case class MessageSpec(
  sendingEntityIN: Option[String],
  transmittingCountry: String,   // ISO 3166-1 alpha-2
  receivingCountry: String,
  messageType: String,           // "CARF"
  messageRefId: String,
  messageTypeIndic: String,      // CARF701 / CARF702 / CARF703
  reportingPeriod: LocalDate,
  timestamp: Instant,
)

final case class CarfBody(
  rcaspDocRefId: String,
  rcaspName: String,             // Entity name OR "<FirstName> <LastName>"
  cryptoUsersCount: Int,
  transactionsCount: Long,       // sum of NumberofTransactions in the body
)

// File-level classification for the "confirm your submission" UX.
final case class FileClassification(
  isTestData: Boolean,                   // any DocTypeIndic in OECD10-13
  hasOtherNexus: Boolean,                // any RCASP.OtherNexus present
  hasCryptoUsers: Boolean,               // any <CryptoUsers> present
  rcaspDocTypeIndics: List[String],      // per-body RCASP.DocSpec.DocTypeIndic
  allCryptoUsersAreCorrections: Boolean, // every CryptoUsers = OECD2
  allCryptoUsersAreDeletions: Boolean,   // every CryptoUsers = OECD3
)
```

## Running

> **How to run these from IntelliJ**
>
> The project ships with checked-in **Run Configurations** under
> `.run/` — the top-right dropdown in IntelliJ shows one named entry
> per common task (`Demo`, `Generate XML files`, `Regenerate scenarios`,
> `Performance test`, `All tests`, `Coverage report`), each with a
> green ▶. They shell out to `sbt <alias>` behind the scenes.
>
> From a terminal, the same aliases work: `sbt demo`, `sbt gen`,
> `sbt scenarios`, `sbt perf`, `sbt test`, `sbt cov`. Defined in
> `build.sbt` via `addCommandAlias`.
>
> (The plain fenced blocks below are for copy-pasting — some IntelliJ
> versions render a gutter ▶ icon on `shell` blocks, some don't, and
> I'd rather have a reliable ▶ in the toolbar than depend on that.)

### Demo

```shell
sbt "runMain apps.Demo"
```

Parses `data/valid-carf.xml` (success — one CARFBody with one Entity
RCASP, one Individual crypto user, 2 relevant transactions totalling
8 transactions) and `data/invalid-carf.xml` (six accumulated errors:
five schema + one BadDate crash guard).

### Generate test files

Default (all five sizes into `data/generated/`):

```shell
sbt "runMain apps.XmlGenerator"
```

Custom sizes / output directory:

```shell
sbt "runMain apps.XmlGenerator sizes=1mb,10mb,50mb outDir=data/generated"
```

Single file to a specific path:

```shell
sbt "runMain apps.XmlGenerator 5mb /tmp/five.xml"
```

The generator emits a fixed prelude (MessageSpec + RCASP) then
streams CryptoUsers (each with 2 RelevantTransactions) until the
target file size is reached.

### Performance test

Validate every `*.xml` under `data/generated/` with default
concurrency (#CPU cores):

```shell
sbt "runMain apps.PerformanceTest"
```

Explicit pool / concurrency / repeat knobs:

```shell
sbt "runMain apps.PerformanceTest dir=data/generated pool=8 concurrency=4 repeat=3"
```

A specific set of files:

```shell
sbt "runMain apps.PerformanceTest files=data/generated/carf-1mb.xml,data/generated/carf-10mb.xml concurrency=2"
```

### Tests

Run the ScalaTest suites:

```shell
sbt test
```

Run tests under coverage instrumentation and generate an HTML report at
`target/scala-2.13/scoverage-report/index.html`:

```shell
sbt clean coverage test coverageReport
```

### Worst-case performance

The shape of file that puts the most weight on `FileClassification`
is a message where every `<CryptoUsers>` block is the same DocTypeIndic
(the handler has to track them all to decide `allCryptoUsersAreDeletions`
/ `allCryptoUsersAreCorrections`). `apps.WorstCasePerformanceTest`
generates exactly that: a schema-valid all-deletions message
(`MessageTypeIndic = CARF702`, every `CryptoUsers.DocSpec.DocTypeIndic
= OECD3`) at the target size and parses it end-to-end.

```shell
sbt worst           # 250 MB (default target ceiling)
sbt "worst 100"     # 100 MB
```

Also available as the **Worst case perf** run configuration in the
IntelliJ toolbar. The generated file is cached under `data/generated/`
so re-runs skip the ~5 s generation step. Delete the file to force a
regenerate.

Measured on the demo machine (JDK 21, cold JVM):

```
File:            250.0 MB
Wall clock:      3091 ms
Throughput:      80.9 MB/s
Heap used:       3.9 MB -> 79.5 MB
CryptoUsers parsed:              193200
allCryptoUsersAreDeletions:      true
```

That's the actual overhead ceiling of the classification design on
our target file size. The transient heap growth (~76 MB) includes
Xerces buffers and the SAX parse itself, not just our `ArrayBuffer`.

### Named scenario fixtures

`data/scenarios/` holds ten small CARF files, one per behaviour the
parser needs to demonstrate. Each file has a comment at the top
spelling out the expected `FileClassification`. Full index of what
each file tests: **[data/scenarios/README.md](data/scenarios/README.md)**.

The `ScenariosSpec` suite also has a performance smoke test that
generates a large file on the fly (default 10 MB, scale up via
`-Dscenario.large.mb=250`) to prove classification doesn't slow
parsing down on a big input.

Current baseline: **97.5% statement, 91.9% branch** across 49 tests.
`StreamingDownloader`, `SchemaLoader`, and the case-class models are
100%; the parser + handler are ≥94%. The uncovered remainder is either
dead code (Scala exhaustiveness fallthroughs), fallback branches that
would need a hostile Xerces mock (`SAXException` thrown with no
recorded errors), or would require impractical setup (default
`XmlGenerator` batch generates a 250 MB file; `ParallelValidator` only
hits `shutdownNow` after a 30-second hang). None of these paths are
worth refactoring the production code to reach.

Sample output on the demo machine (1 MB + 10 MB, 3 repeats each,
concurrency=2, pool=2, JDK 21):

```
Performance test
  schema:       data/schemas/CARFXML_v1.5.xsd
  files:        2 unique (6 runs total)
  total size:   33.1 MB across all runs
  pool size:    2
  concurrency:  2

Wall clock:      827 ms
Throughput:      7.25 files/s | 40.0 MB/s
Per-file (ms):   p50=272.8  p95=507.7  p99=507.7  max=507.7
Memory used:     3.6 MB -> 35.9 MB
Results:         6 valid, 0 invalid
```

## Public API sketch

```scala
// Default: uses data/schemas/CARFXML_v1.5.xsd, keeps up to 200
// schema errors per file (see below).
val parser = CarfParser.default()

// Override the error cap when you're happy to trade memory for detail:
val chatty = CarfParser.default(maxErrors = 2000)

parser.parse(new File("data/valid-carf.xml")) match {
  case Validated.Valid(msg) =>
    // msg.spec           — MessageSpec
    // msg.bodies         — List[CarfBody]
    // msg.classification — FileClassification (see the model above)
  case Validated.Invalid(errors) =>
    // NonEmptyChain[ParseError]
}

// Streaming HTTP → parser (network never hits disk):
StreamingDownloader.withStream("https://example.com/big.xml") { in =>
  parser.parse(in)
}

// Concurrent batch — dedicated pool, semaphore OFF by default:
val validator = new ParallelValidator(parser, poolSize = 8)
try validator.validateAllBlocking(files, 30.minutes)
finally validator.close()

// Same batch WITH the semaphore feature switch, capping in-flight
// parses at 4 regardless of pool size. Acquires on the caller thread
// BEFORE the Future is created, so a batch of a million files does
// not allocate a million Futures up front.
val throttled = new ParallelValidator(
  parser, poolSize = 8, useSemaphore = true, maxConcurrent = 4,
)
```

## Suggested walkthrough

1. `data/schemas/CARFXML_v1.5.xsd` — what "valid" means. `CARF_OECD` →
   `MessageSpec` + `CARFBody*`; each body has an `RCASP` and 0..∞
   `CryptoUsers`; each user has 1..∞ `RelevantTransactions`.
2. `data/valid-carf.xml` — a minimal but complete instance document.
3. `src/main/scala/models/CarfMessage.scala` — the target case classes.
4. `src/main/scala/models/ParseError.scala` — the failure ADT.
5. `src/main/scala/parsing/CarfMessageHandler.scala` — the SAX event
   handler; namespace-aware; walk through the path-stack trick used to
   disambiguate `<Name>`, `<DocRefId>`, `<NumberofTransactions>`.
6. `src/main/scala/parsing/CarfParser.scala` — how validation and
   extraction are wired together, plus XXE hardening.
7. `src/main/scala/concurrent/ParallelValidator.scala` — dedicated
   pool + semaphore.
8. `src/main/scala/http/StreamingDownloader.scala` — JDK `HttpClient`
   giving us a streaming body.
9. Run `Demo` → `XmlGenerator` → `PerformanceTest`.

## Scaling this up (all implemented)

- **Streaming download** — `http.StreamingDownloader` uses
  `java.net.http.HttpClient` (JDK 11+) to hand the parser an
  `InputStream` directly from the socket. In a Play application,
  substitute `WSClient.url(...).stream()` in the same shape.
- **Concurrency control** — `concurrent.ParallelValidator` runs on a
  dedicated named thread pool (never `ExecutionContext.global`) and
  uses a `Semaphore` to bound in-flight parses independently of pool
  size. Close it via `AutoCloseable`.
- **Real (multi-file) schemas** — the CARF bundle in `data/schemas/`
  is loaded via `parsing.SchemaLoader`; the JDK resolves the two
  `xs:import`s automatically.
- **Guarded date parsing** — `CarfMessageHandler` wraps
  `LocalDate.parse` / `Instant.parse` in `try/catch` and reports a
  `ParseError.BadDate` / `ParseError.BadDateTime` instead of throwing.
  This is a **crash guard, not extra validation**: the XSD's
  `xs:date` / `xs:dateTime` checks are still the source of truth.

## Resilience notes

The parser and concurrent validator are shaped for shared-CPU cloud
tenancy (containers with cgroup CPU limits, unowned neighbours).

- **`maxErrors` per file** — `CarfParser` accumulates schema errors
  in a `ListBuffer`, which is unbounded in principle. A hostile
  250 MB message crafted to trip validation on every element could
  generate millions of `SchemaViolation` entries and exhaust the
  heap. Defaults to **200**; when exceeded a single "Truncated: …"
  sentinel is appended and further errors are silently dropped.
- **`NonFatal` + `StackOverflowError` catch in `parse`** — anything
  Xerces throws that isn't `SAXException` / `IOException` (a runtime
  bug, deeply-nested XML) becomes an `IoFailure` for that one file
  instead of failing the whole batch. `OutOfMemoryError`,
  `InterruptedException`, `ThreadDeath` remain uncaught by design.
- **`useSemaphore` feature switch on `ParallelValidator`** — off by
  default. When on, the semaphore is acquired on the CALLER'S thread
  before `Future.apply` is invoked. This paces the whole submission
  loop, so `validateAll(seqOfAMillionFiles)` never allocates a
  million Futures at once. When off, the executor's own queue caps
  concurrency at `poolSize` and the loop runs to completion eagerly —
  simpler, but only appropriate for small batches.
- **Dedicated thread pool, never `ExecutionContext.global`** — a hung
  or heavy parse cannot starve Play handlers, cats-effect, or any
  other Future work in the same JVM.

See "Things to think about" below for known trade-offs the code
deliberately leaves alone.

## Things to think about

Small design points that are deliberate but worth revisiting if the
schema or requirements evolve.

- **`RelevantTransactions_Type` choice group.** The XSD wraps eight
  transaction kinds (`CryptoToCryptoIn`, `CryptoFiatOut`, ..., `RRPT`)
  in an `<xs:choice>` where every branch has `minOccurs="0"`. Xerces
  (the JDK validator) accepts a `<RelevantTransactions>` with only a
  `<CryptoAsset>` and no transaction branch at all. Semantically this
  is a report of transactions with no transaction category — the
  parser accepts it because the XSD accepts it. If we ever need
  stricter checks than the XSD provides, they should be layered *after*
  parsing, not baked into the SAX handler.
- **Belt-and-braces date parsing.** `CarfMessageHandler` calls
  `LocalDate.parse` and `Instant.parse` on the date/time fields and
  produces `BadDate` / `BadDateTime` on failure. This exists so that
  a downstream service which has (say) chosen to skip XSD validation
  during a repair scenario doesn't crash with an unhandled
  `DateTimeParseException`. When the XSD is active it will never fire
  independently of a schema violation.
- **Namespace matching.** The handler matches on `localName` only.
  This is safe today because the names we look at (`MessageSpec`,
  `Individual`, `Entity`, `DocRefId`, `NumberofTransactions`, ...) are
  unique across the three CARF namespaces. If a future schema
  revision reuses one of those local names in a different namespace,
  we would need to disambiguate on `uri` too.
- **Extraction surface.** Only `MessageSpec` + per-body summary is
  extracted. Adding full per-user / per-transaction extraction would
  break the constant-memory property; if downstream needs that data
  it should be streamed via a callback rather than accumulated in a
  case class.

## Implementation log

### v6 — current

- **`data/scenarios/` directory** — ten named CARF fixtures, one per
  parser behaviour worth checking (production baseline, RCASP vs user
  test-data flags, OtherNexus present, no CryptoUsers, all-corrections,
  all-deletions, mixed user DocTypeIndics, multi-body DocTypeIndics,
  too-many-errors). Each file has a comment at the top stating what
  it exercises and the expected classification. Full index in
  `data/scenarios/README.md`.
- **`ScenariosSpec`** — one assertion per fixture plus a truncation
  test on the too-many-errors file (confirmed 201 SchemaViolations
  captured — 200 real + 1 sentinel — out of 300+ actual errors).
- **`apps.ScenarioGenerator`** — new small Scala app that writes
  `data/scenarios/too-many-schema-errors.xml`. The other nine fixtures
  are hand-written for browsability; only the repetitive one is
  generated. Same "test data lives in Scala" theme as `XmlGenerator`.
- **Performance smoke** inside `ScenariosSpec` — generates a 10 MB
  CARF via `XmlGenerator`, parses it end-to-end, and asserts a
  throughput floor of 5 MB/s (measured ~27 MB/s on JDK 21). Scale
  it up on demand with `-Dscenario.large.mb=250`; that proves
  classification adds no measurable overhead on the target file size.
- Total: **76 tests passing** (was 65).

### v5

- **`FileClassification` on every parse.** New case class carried
  inside `ParsedCarfMessage.classification` with six flags for the
  "confirm what you're submitting" UX: `isTestData` (any DocTypeIndic
  in OECD10-13), `hasOtherNexus`, `hasCryptoUsers`,
  `rcaspDocTypeIndics` (one per body), `allCryptoUsersAreCorrections`
  (all users OECD2), `allCryptoUsersAreDeletions` (all users OECD3).
  The two "all users are …" flags are `false` when there are no
  users — vacuous-true would mislead the submitter.
- **`CarfParser(maxErrors: Int)` — default 200.** Bounds the schema-
  error accumulator so a pathological file cannot exhaust the heap.
  Threshold breach emits a single sentinel `SchemaViolation` and
  drops subsequent errors. `CarfParser.default(maxErrors = N)` and
  the other factories accept the override.
- **Broader exception coverage in `parse`.** Added
  `case _: StackOverflowError` and `case NonFatal(e)` branches; both
  become `IoFailure` for the single file. Prevents one hostile
  document from failing every other file's result in a batch.
- **`ParallelValidator` semaphore behind `useSemaphore` flag.**
  Default off. When on, the semaphore is acquired on the caller's
  thread *before* `Future.apply` — fixes the "N Futures allocated
  for N files" bookkeeping cost noted in the v4 review. Release
  runs via `andThen` regardless of task outcome.
- **`Demo` renders the classification section** below MessageSpec.
- **Tests added:** `FileClassificationSpec` (six flag variants +
  empty-list handling), `maxErrors` truncation, `NonFatal` catch,
  useSemaphore on / off round-trip. 65 tests total.
- Coverage: **97.2% statement / 91.7% branch**. Marginal drop vs v4
  reflects new code paths (feature switch, truncation) that add
  branches whose "path not taken" side isn't exercised.

### v4

- **Added ScalaTest 3.2.19** as a test-scope dependency and
  **sbt-scoverage 2.3.1** as a build plugin.
- **Bumped Scala** from 2.13.14 → 2.13.16. scoverage 2.3.1 pulls a
  newer `scala-library` transitively, and sbt refuses to compile with
  a library newer than the compiler (SIP-51). Fully compatible patch
  bump — no source changes needed.
- **Test layout mirrors `src/main/scala/`** under `src/test/scala/`;
  shared XML fixtures live in `testkit.CarfFixtures`.
- **`StreamingDownloader` tests** run against a locally-bound
  `com.sun.net.httpserver.HttpServer` on `127.0.0.1:0` — no external
  network involved.
- **`ParallelValidator` tests** use a temporary directory of
  generator-written XML files to exercise concurrent parsing.
- **`Test / fork := true` and `Test / parallelExecution := false`** in
  build.sbt so pooled/networked tests can't collide.
- **`coverageMinimumStmtTotal := 80`** with `coverageFailOnMinimum :=
  false` — advisory floor; the report is what to look at.
- **Coverage: 97.5% stmt / 91.9% branch across 49 tests.** Remaining
  uncovered code is documented in the Running → Tests section above
  and is not worth chasing further given the readability cost.

### v3

- **Domain retargeted to CARF.**
  - Models are `MessageSpec`, `CarfBody`, `ParsedCarfMessage`.
  - Parser + handler renamed to `CarfParser` / `CarfMessageHandler`.
  - `CarfParser.default()` reads `data/schemas/CARFXML_v1.5.xsd`; the
    other two XSDs are resolved automatically via `xs:import`.
- **Example files rewritten** — `valid-carf.xml` and `invalid-carf.xml`
  replace the old transfer XMLs. The invalid file breaks three things
  (missing `MessageRefId`, out-of-enum `MessageTypeIndic`, bad
  `xs:date`) so the ValidatedNec demo shows six accumulated errors.
- **`XmlGenerator` emits CARF** — fixed MessageSpec + Entity RCASP
  prelude, then N CryptoUsers each with 2 RelevantTransactions. Uses
  StAX with the proper `carf` (default) and `stf` namespaces.
- **New error variant `BadDateTime`** for the guarded `Instant.parse`
  on `<Timestamp>`.
- **Handler uses a path stack** to disambiguate elements whose local
  names appear in multiple contexts (e.g. `<Name>` under `Individual`
  vs `Entity`, `<DocRefId>` under RCASP vs a CryptoUser).
- **"Things to think about" section** added to this README covering
  the `RelevantTransactions` choice-group ambiguity (parser follows
  XSD, not stricter), the crash-guard rationale, namespace matching,
  and the deliberately shallow extraction surface.

### v2

- Sources moved into `src/main/scala/` with `models`, `parsing`,
  `http`, `concurrent`, `apps` subpackages.
- Introduced `ValidatedNec[ParseError, ParsedTransfer]` and the
  `ParseError` ADT (`SchemaViolation`, `FatalXmlError`, `BadDate`,
  `IoFailure`).
- Parser accepted any `InputStream` (files still worked via an
  overload), enabling the streaming HTTP path.
- Added `SchemaLoader`, `StreamingDownloader`, `ParallelValidator`,
  `XmlGenerator`, `PerformanceTest`.
- `build.sbt` picked up `cats-core` 2.12.0; JVM forked for `run`
  with `-Xmx1g -XX:+UseG1GC`.

### v1

- Flat repo: `Models.scala`, `TransferHandler.scala`,
  `TransferParser.scala`, `Demo.scala` at the root; single
  `data/transfer.xsd` for a hand-rolled demo schema.
- Parser returned a bespoke `sealed trait ParseResult`
  (`ParseSuccess` / `ParseFailure(List[String])`).
- No generator, no perf harness, no concurrency helpers.
- README enumerated the scaling steps as future work.
