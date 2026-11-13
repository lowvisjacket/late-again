# late-again roadmap

A live Twin Cities transit map, plus a page that ranks routes by how late they actually run, by hour of day.

**Legend.** `[R]` routine, you know the pattern, it just takes typing. `[H]` hard, expect to read, get stuck and debug. Each step is about one commit. Each day is 2-4 commits at 1-2 hours (your ceiling is 5; the plan stays under it so there is slack for a bug-fix commit).

**Pacing rule.** If you finish a day early, stop. Starting the next day's steps in the same sitting gives you the 25-commits-in-an-hour pattern you want to avoid. Two exceptions are fine: reading ahead, and letting the app run to collect data (stage 4 needs days of real data anyway).

**Estimate.** 24 working days of 1-2 hours, about 55-60 commits. That is about 5 calendar weeks at 5 days/week. Realistically plan for 28-32 working days: the `[H]` steps will overrun, and stage 4 needs the app running for a few days before the rankings mean anything. The budget is bigger than it looks because you have to be able to explain every line.

## What I found in the project (before this plan)

- `pom.xml` has three dependencies you didn't list: `spring-boot-starter-websocket` (and its test starter), `lombok`, and `spring-boot-devtools`. SSE does not need WebSocket (see stage 3), so that starter is dead weight. Step 1.3 has you decide on each.
- `compose.yaml` and `TestcontainersConfiguration` both use `postgres:latest`. That is a moving target and the two should match. Pin a specific major version.
- Docker is **not installed** on this machine (`docker: command not found`). Docker Compose support and Testcontainers both need it, so day 1 starts there.
- JDK 21 is installed (Microsoft build, 21.0.13). Maven is not installed globally, which is fine: use `./mvnw`.
- `application.yaml` only has the app name, and `pom.xml` still has the empty `<name/>`, `<licenses>`, `<developers>`, `<scm>` blocks from the generator.
- `git` shows one commit and a clean tree.

---

## Stage 1 - Ingest (5 days)

**Design decisions to make early (write them in the README later):**
- Vehicle positions are stored **append-only** (one row per vehicle per feed snapshot). That is what makes history and lateness analysis possible. "Current position" is a query, not a table.
- Delay data is **not** in the vehicle-positions feed. It lives in the trip-updates feed, so stage 4 adds a second ingest. Keep the feed client generic enough to reuse.

### Day 1 - Get the toolchain working
- **1.1 [R] Install Docker, run the app.** Install Docker Desktop (or a compatible engine), then `./mvnw spring-boot:run`. Spring Boot's Docker Compose support should start the Postgres container for you. *Read first:* the "Docker Compose Support" section of the Spring Boot reference docs. *Works when:* `http://localhost:8080/actuator/health` returns `UP` (you may need to expose the health endpoint; find out how). Probably no commit.
- **1.2 [R] Commit this ROADMAP.md.** *Works when:* it is in `git log`.
- **1.3 [R] Clean up the pom and pin versions.** Fill in `<name>` and `<description>`, delete the empty metadata blocks. Remove `websocket` (SSE doesn't need it), keep `devtools` (fine locally), and **keep Lombok** (decided): it is normal in industry. Rule for this project: `@Getter`/`@Setter`/`@NoArgsConstructor` on JPA entities, never `@Data` there; use records for DTOs. Pin Postgres to one major version in both `compose.yaml` and `TestcontainersConfiguration`. *Watch out:* Lombok `@Data` on JPA entities is a classic interview trap (`equals`/`hashCode` and lazy loading). You can skip Lombok entirely, since records and plain getters are easier to defend. *Works when:* `./mvnw verify` passes (this also proves Testcontainers works with your Docker).

### Day 2 - The table
- **1.4 [H] Flyway migration `V1__vehicle_position.sql`.** Columns to think about: vehicle id, trip id, route id, latitude, longitude, bearing, feed timestamp (when the vehicle reported) and ingested-at (when you stored it). *Learn first:* Flyway naming rules; `timestamptz` vs `timestamp` in Postgres. *Watch out:* store timestamps as `timestamptz` (UTC). Add the index you will need for "latest per vehicle" and "delete older than X" (you will meet both later). Set `spring.jpa.hibernate.ddl-auto` to `validate` or `none` so Flyway, not Hibernate, owns the schema. *Works when:* the app starts and the table exists.
- **1.5 [H] Entity, repository, and a repository test.** `@Entity`, `JpaRepository`, and a `@DataJpaTest` against the Testcontainers Postgres. *Learn first:* how Spring Boot 4 splits test starters (`spring-boot-starter-data-jpa-test` is already in your pom), and how `@ServiceConnection` wires the container. Confirm the current import paths in the Boot 4.1 docs, because several test annotations moved packages from 3.x. *Works when:* you save and read back a row in a test.

### Day 3 - Read the feed
- **1.6 [H] Add `org.mobilitydata:gtfs-realtime-bindings` and parse a saved feed.** Download one `vehiclepositions.pb` into `src/test/resources`, write a test that parses it with `FeedMessage.parseFrom(bytes)` and asserts it has entities. *Learn first:* GTFS-realtime message structure (`FeedMessage` > `FeedEntity` > `VehiclePosition`), and protobuf's "has" methods: unset fields return defaults like `0`, so check `hasPosition()` and friends rather than trusting zero. *Works when:* the test passes offline.
- **1.7 [R] `FeedClient` using `RestClient`.** Fetch bytes from the URL (from a `@ConfigurationProperties` class, not hard-coded). Send `If-Modified-Since` using the `Last-Modified` the server gave you; Metro Transit documents that it returns 304 for unchanged files. *Works when:* the second call within a refresh interval returns "not modified" (log it).

### Day 4 - Store it
- **1.8 [R] Mapper from `FeedEntity` to your entity.** Pure function, easy to unit test with the saved fixture. Skip entities without a position. *Works when:* unit test on the fixture.
- **1.9 [H] Ingest service plus `@Scheduled`.** Poll every 15 s (`fixedDelay`, and be able to say why not `fixedRate`). Needs `@EnableScheduling`. Make the interval a property. *Watch out:* `@Transactional` on a method called from within the same class does not start a transaction (proxy self-invocation). Keep the `@Scheduled` method in a separate bean from the transactional save. *Works when:* rows accumulate while the app runs.

### Day 5 - Make it survive
- **1.10 [H] Failure handling and de-duplication.** What happens when the feed is down, returns garbage, or returns the same snapshot twice? A scheduled method that throws is not cancelled in Spring, but you should still log clearly and not store duplicates (compare the feed header timestamp to the last one stored). *Works when:* you stop your network or point at a bad URL and the app keeps running and recovers.
- **1.11 [R] Batch inserts and a measurement.** Save the list in one batch; add a Micrometer counter for rows ingested (Actuator is already there). Then **measure**: rows per snapshot x 5,760 snapshots/day (every 15 s) = rows per day. Write the number down: it drives stage 5 and your interview answer on retention. *Works when:* you can state rows/day from data, not a guess.

**Checkpoint 1.** `psql` (or the IDE database view) shows vehicle positions growing every 15 seconds, and you can say what the daily row count is. Demo: a terminal and a SQL query.

---

## Stage 2 - Map (3 days)

### Day 6 - Current positions API
- **2.1 [H] Query: latest position per vehicle.** Two options: Postgres `DISTINCT ON (vehicle_id) ... ORDER BY vehicle_id, feed_ts DESC`, or "rows with `feed_ts` within the last N minutes, then max per vehicle". Pick one, put it in the repository as a native or JPQL query, and look at `EXPLAIN` to see if your index is used. *Works when:* returns one row per vehicle and is fast with a day of data.
- **2.2 [R] `GET /api/vehicles` and `@WebMvcTest`.** Return a small DTO record (not the entity): id, route, lat, lon, bearing, timestamp. *Learn first:* why not expose entities; Jackson 3 in Boot 4 (package `tools.jackson`; annotations still `com.fasterxml.jackson.annotation`) and `@MockitoBean` replacing `@MockBean`. Check the 4.1 docs if unsure. *Works when:* controller test passes.

### Day 7 - Browser map
- **2.3 [R] `src/main/resources/static/index.html` with Leaflet.** Use Leaflet **1.9.4** (the page's last stable release; 2.0 is still beta as of this writing). Tiles from `https://tile.openstreetmap.org/{z}/{x}/{y}.png` with visible OSM attribution (see the externals section for the tile rules). *Works when:* a map of Minneapolis-St. Paul shows.
- **2.4 [R] Fetch `/api/vehicles` every 15 s and draw markers.** This is a placeholder that stage 3 replaces. *Works when:* markers appear and move when you refresh.

### Day 8 - Make it usable
- **2.5 [H] Update markers by vehicle id instead of clearing and redrawing.** Keep a `Map<vehicleId, marker>` in JS and call `setLatLng`. *Works when:* markers glide instead of flickering.
- **2.6 [R] Route filter and stale-vehicle handling.** Hide vehicles whose last report is older than ~2 minutes. *Works when:* picking a route shows only its buses.

**Checkpoint 2.** Open `localhost:8080`, see real buses, filter by route. Demo: screen recording on your own machine.

---

## Stage 3 - Live push (3 days)

**SSE vs WebSocket: SSE is the right call.** Data flows one way, server to browser. SSE is plain HTTP, reconnects automatically, `EventSource` is built into browsers, and it works with ordinary load balancers and proxies. WebSocket gives you a bidirectional channel you will not use, plus a separate protocol to secure and deploy. You would reach for WebSocket if the browser needed to send frequent messages (chat, collaborative editing). Costs of SSE to know about: browsers limit HTTP/1.1 connections per host (about 6; HTTP/2 lifts this), proxies that buffer responses will stall your stream, and you must send periodic heartbeats. This is why `spring-boot-starter-websocket` is removable.

### Day 9 - Plumbing
- **3.1 [H] Publish an event after the ingest transaction commits.** `ApplicationEventPublisher` plus `@TransactionalEventListener(phase = AFTER_COMMIT)`. *Why:* otherwise a client could be told about data that later rolls back. *Works when:* a log line prints only after the rows are committed.
- **3.2 [H] Emitter registry.** Spring MVC's `SseEmitter`; hold them in a thread-safe collection; remove on `onCompletion`, `onTimeout`, `onError`. *Watch out:* leaks (dead clients never removed) and concurrent modification. This is the part most likely to be asked about. *Works when:* a unit test registers, completes and removes emitters.

### Day 10 - The endpoint
- **3.3 [H] `GET /api/stream` (`text/event-stream`).** On connect, send the current snapshot, then push each new batch. Decide the timeout and the event names. *Works when:* `curl -N localhost:8080/api/stream` prints events every ~15 s.
- **3.4 [R] Heartbeat.** Send an SSE comment line periodically so idle connections are not closed by intermediaries. *Works when:* the stream stays open for 10+ minutes.

### Day 11 - Browser side
- **3.5 [R] Replace polling with `EventSource`.** Handle reconnect (it is automatic; show a "reconnecting" state). *Works when:* killing and restarting the server makes the map resume.
- **3.6 [R] Test the registry/broadcast, remove the WebSocket dependency if still there.** *Works when:* `./mvnw verify` passes.

**Checkpoint 3.** Buses move on the map with no page refresh, and it recovers after a server restart. This is the demo-able version that goes in the GIF.

---

## Stage 4 - Lateness (6 days)

**Before you write code: check the data.** I could not confirm from any Metro Transit page whether the trip-updates feed fills in `delay` (see externals). Step 4.1 settles this. If the feed only gives predicted times, delay must be computed against the static schedule, which makes this stage bigger, and you should tell me before going on.

### Day 12 - Look before building
- **4.1 [H] Inspect `tripupdates.pb`.** Write a throwaway test or `main` that prints, for a sample of entities: route id, trip id, whether `StopTimeUpdate.arrival.delay` / `departure.delay` / `TripUpdate.delay` is set, and how many stop time updates a trip has. Save your findings in `docs/feed-notes.md`. *Works when:* you can state which field carries delay and at what level.
- **4.2 [H] `V2__trip_delay.sql`.** One row per trip per poll (not per stop: the feed is about 95 KB per snapshot, and one row per stop update would be enormous). Decide which stop's delay you record (for example the next upcoming stop). *Works when:* migration applies.

### Day 13 - Ingest delays (start collecting data now)
- **4.3 [R] Parse trip updates into rows; unit test with a saved fixture.**
- **4.4 [R] Scheduled ingest, reusing `FeedClient`.** Leave the app running over the next days: the ranking needs data. *Works when:* `trip_delay` fills up.

### Day 14 - Static schedule (route names)
- **4.5 [H] `V3__route.sql` and a loader for `routes.txt`.** Download `https://svc.metrotransit.org/mtgtfs/gtfs.zip` (about 29 MB), stream it with `ZipInputStream`, and read **only** `routes.txt`. Do not load the whole feed unless you need it. *Learn first:* what `routes.txt`, `trips.txt` and `stop_times.txt` contain. *Works when:* route ids map to names like "METRO Blue Line".
- **4.6 [R] Refresh daily with `If-Modified-Since`.** Metro Transit recommends checking daily. *Works when:* second run is a 304.

### Day 15 - Define "late", then query it
- **4.7 [H] Write down your metric definition** in `docs/lateness.md`: for example average delay, 90th percentile delay, and share of observations more than 5 minutes late. Say how you avoid counting the same trip many times (one observation per trip per hour, or per trip-stop). This is the interview content. *Works when:* a stranger could reproduce your numbers.
- **4.8 [H] SQL aggregate by route and hour of day.** Use `EXTRACT(HOUR FROM ts AT TIME ZONE 'America/Chicago')`. *Watch out:* "hour of day" must be local time, and daylight saving shifts it; UTC hours would be wrong. `percentile_cont` is the Postgres function for percentiles. *Works when:* a test with seeded rows gives hand-calculated answers.

### Day 16 - API
- **4.9 [R] `GET /api/lateness?hour=8` and tests** (including an empty result and a route with too few samples; set a minimum sample count so a single observation does not rank first).

### Day 17 - Page
- **4.10 [R] `lateness.html`:** a sortable table with an hour selector, route names, and the sample size beside each number.
- **4.11 [R] Limitations text on the page** (what is measured, how long the data window is).

**Checkpoint 4.** `lateness.html` ranks routes for a chosen hour and you can explain exactly how the number is computed and what it misses.

---

## Stage 5 - Retention (3 days)

Raw rows stay for about 48 hours. Older data becomes hourly summaries. Use your stage-1 measurement to size this.

### Day 18 - Summaries
- **5.1 [R] `V4__hourly_route_summary.sql`:** keyed by (route, hour start), with count, sum of delay, late count and whatever your percentile needs. *Watch out:* percentiles cannot be recomputed from averages, so decide now whether you keep p90 (store a few histogram buckets) or drop it.
- **5.2 [H] Idempotent rollup query:** `INSERT ... SELECT ... GROUP BY ... ON CONFLICT (route, hour) DO UPDATE`. Running it twice must not double count. *Works when:* a test runs it twice and gets the same numbers.

### Day 19 - Jobs
- **5.3 [R] Scheduled rollup** for completed hours only (never the current partial hour).
- **5.4 [H] Purge job:** delete raw rows older than 48 h, **only** for hours already rolled up, in batches (a single huge `DELETE` bloats the table and holds locks). *Learn first:* Postgres autovacuum and why deleting rows does not shrink the file immediately. *Works when:* the table size plateaus.

### Day 20 - Switch the page over
- **5.5 [R] Lateness endpoint reads from summaries** (plus the current hours from raw, if you need fresh data).
- **5.6 [H] Integration test:** seed old and new rows in Testcontainers, run rollup then purge, assert both the summary values and what is left. *Stretch (separate day, optional):* daily table partitioning so purge becomes `DROP PARTITION`. Only do it if you can explain the trade-off against batched deletes.

**Checkpoint 5.** Run it for 3+ days; the DB size is flat, and the lateness page still shows history older than 48 hours. Demo: a query showing raw row count capped and summary rows growing.

---

## Stage 6 - Ship (4 days)

### Day 21 - Container
- **6.1 [R] Dockerfile** (multi-stage, JRE 21, non-root user) or the Boot buildpack `./mvnw spring-boot:build-image`. Know which you chose and why.
- **6.2 [R] Production config:** env vars for datasource and feed URLs, no secrets in the repo, Flyway runs on start. A `compose.prod.yaml` with app plus Postgres.

### Day 22 - Deploy
- **6.3 [H] Deploy** to the host you choose (see hosting section). *Watch out:* a reverse proxy that buffers will break SSE; disable buffering for `/api/stream`.
- **6.4 [R] HTTPS and a stable URL.**

### Day 23 - Presentation
- **6.5 [R] README:** live link and GIF at the top, then architecture diagram, the decisions (why no broker, why SSE, why append-only plus rollups), and how to run locally.
- **6.6 [R] Record the GIF** (map moving, then the lateness page).

### Day 24 - Polish
- **6.7 [R] GitHub Actions** running `./mvnw verify` (runners have Docker, so Testcontainers works).
- **6.8 [R] Attribution and limits:** OSM attribution on the map, a "data from Metro Transit" note, a link to the feed page.

**Checkpoint 6.** A public link, a GIF in the README, and CI passing.

---

# External requirements

Each item says what was verified, where, and what was not. Checked on 2026-11-12.

## Metro Transit GTFS-realtime (Twin Cities)

Source: Metro Transit's "Schedule and Realtime Data Feeds" page at <https://svc.metrotransit.org/>, and <https://www.metrotransit.org/gtfs-extensions>.

| Feed | URL |
|---|---|
| Vehicle positions | `https://svc.metrotransit.org/mtgtfs/vehiclepositions.pb` |
| Trip updates | `https://svc.metrotransit.org/mtgtfs/tripupdates.pb` |
| Service alerts (not needed) | `https://svc.metrotransit.org/mtgtfs/alerts.pb` |

- **API key: not required in practice.** An unauthenticated request to both feed URLs returned HTTP 200 on 2026-11-12. The pages do not state a key policy either way, so "no key needed today" is what I observed, not a documented promise.
- **Update frequency:** the page says the realtime feeds "are refreshed every 5 seconds." A test host (`svc.metrotransittest.org`) I saw in a search snippet said 10 seconds; I could not load that host. Your 15 s poll is comfortably below the refresh rate. Do not poll faster than you need.
- **Caching:** the page documents `Last-Modified` / `If-Modified-Since` returning 304. The live responses include `Last-Modified` and a weak `ETag`.
- **Second search for terms (still nothing official).** I tried `/developers`, `/data`, `/terms-of-use` on metrotransit.org and the Metropolitan Council open-data page: all 404. `svc.metrotransit.org/index.html` has no license text. Transitland's third-party listing for the Twin Cities feed flags it as allowing use without attribution and derived products (its last fetch there was 2025-09-29); that is an aggregator's summary, not Metro Transit's own statement. Unread leads: `https://svc.metrotransit.org/swagger`, the Mobility Database entry's license field, and Metro Transit's contact page (<https://www.metrotransit.org/contact-us>, 612-373-3333). A short email asking "may I use the realtime feeds in a public hobby project, and how should I credit you?" is the only way to get an actual answer, and a reply is a nice thing to link in the README.
- **Terms of use, license, attribution, rate limits: NOT FOUND from the agency.** Neither page states any. The `/developer-resources` page I tried returned 404, and the footers link only to generic Metropolitan Council privacy and social media policies. I cannot tell you the license. Before the app goes public: look for a data-use statement (search Metro Transit's site and the Metropolitan Council's open data pages, or email Metro Transit), and until you know, show a plain "Data: Metro Transit" credit, keep your poll modest, and do not redistribute raw feed dumps.
- **Staleness warning:** the `svc.metrotransit.org` page footer says "2020", although the URLs work today. Re-check before you deploy.
- **Delay field: NOT CONFIRMED.** Nothing I read says whether `delay` is populated. Step 4.1 checks it directly in the feed.
- **Metro Transit extensions** (<https://www.metrotransit.org/gtfs-extensions>): extra static files and columns such as `direction` and `branch_letter` in `trips.txt` and a `vehicles.txt`. Optional.

## Static GTFS schedule

Needed in stage 4 for route names (and the timezone; the agency is in America/Chicago).

- Current: `https://svc.metrotransit.org/mtgtfs/gtfs.zip` (about 29 MB; `Last-Modified` 2026-11-05 when I checked).
- Next schedule: `https://svc.metrotransit.org/mtgtfs/next/gtfs.zip` ("typically available Thursday afternoons, effective the following Saturday").
- Archive: `https://svc.metrotransit.org/mtgtfs/archive/gtfs{yyyyMMdd}.zip`.
- Updated weekly, starting Saturdays, covers seven weeks; the page recommends checking daily.
- **How to load it:** you only need `routes.txt` for this project. Stream the zip and parse just that file (step 4.5). Loading `stop_times.txt` (millions of rows) is only needed if you have to compute delay yourself against the schedule.

## gtfs-realtime-bindings

- Coordinates: `org.mobilitydata:gtfs-realtime-bindings`
- **Latest on Maven Central: 0.2.0** (from `maven-metadata.xml` on repo1.maven.org, last updated 2026-07-29; earlier releases were 0.0.8 and 0.1.0). Many docs still show 0.0.8.
- It pulls in `com.google.protobuf:protobuf-java` (its POM lists 4.34.0). Check with `./mvnw dependency:tree` that there is no clash with another protobuf version.

## Local tools

| Tool | Status | Notes |
|---|---|---|
| JDK 21 | Installed (OpenJDK 21.0.13, Microsoft build) | Matches `java.version` |
| Maven | Not installed | Use `./mvnw`, already in the project |
| Docker | **Not installed** | Required for Compose support and Testcontainers. Install Docker Desktop (needs your approval to install) |
| Git | 2.50.1, installed | |
| `psql` | Not installed | Optional; the IDE's database tool or `docker exec` into the container works |
| IDE | IntelliJ (the `.idea` folder suggests it) | |
| `curl` | Installed | For `curl -N` on the SSE stream |
| GIF recorder | Not installed | Needed in stage 6 (for example Kap or LICEcap) |

## Map library and tiles

- **Leaflet 1.9.4.** The Leaflet install page calls 1.9.4 the last 1.x release; 2.0.0-beta.3 exists but is still beta, so use 1.9.4. CDN tags (with integrity hashes) are on <https://leafletjs.com/install.html>.
- **OpenStreetMap standard tiles** (<https://operations.osmfoundation.org/policies/tiles/>): the policy states
  - use `https://tile.openstreetmap.org/{z}/{x}/{y}.png` (HTTP is prohibited);
  - show visible attribution, "© OpenStreetMap contributors" linking to <https://www.openstreetmap.org/copyright>, not hidden behind toggles (Leaflet's attribution control does this);
  - browsers must send a valid `Referer`; do not set a restrictive `Referrer-Policy` that strips it;
  - no bulk downloading or prefetching, honour cache headers (cache at least 7 days if you cache);
  - there is no numeric limit, service is best-effort with no SLA, and access can be blocked without notice.
  - For a small hobby site, normal interactive map viewing fits the policy. If the project ever gets real traffic, switch to a commercial or free-tier tile provider (a list is linked from the policy).

## Hosting

I checked official pricing pages. None gives you a free 24/7 JVM plus Postgres that is written to every 15 seconds.

| Option | Limits that matter (as published) | Fit |
|---|---|---|
| **Small VPS running your Docker Compose** | No page checked for this; typical entry plans are a few dollars a month (**price not verified**) | Best fit, see below |
| **Fly.io** (<https://docs.fly.io/about/pricing>) | No free tier; credit card required. 512 MB machine $3.69/mo, 1 GB $6.70/mo. Volumes $0.15/GB/mo. Managed Postgres starts at $38/mo; unmanaged Fly Postgres is listed as "Unsupported" | App is cheap. Managed Postgres is not. Possible with Postgres run yourself on a volume |
| **Render free** (<https://render.com/docs/free>) | Free web service has 512 MB RAM and "spins down" after 15 minutes without inbound traffic; the internal scheduled job does not count as traffic, so it would sleep and stop polling. Free Postgres is 1 GB, **expires after 30 days**, then is deleted after a 14-day grace period | Poor fit for an always-polling app |
| Neon free Postgres (<https://neon.com/pricing>) | 1 GB storage, 100 compute-hours/month, scales to zero after 5 minutes idle. Writes every 15 s keep compute awake, and by my arithmetic that exhausts 100 hours in roughly two weeks | Only as a database, and only for a short time |
| Railway (<https://railway.com/pricing>) | Free: $1 monthly credit, up to 0.5 GB RAM per service. Hobby: $5/mo including $5 usage, memory billed at $10 per GB-month, so the credit covers about half a month of one 1 GB service by my arithmetic. Trial credit lasts 30 days | Not free in practice |
| Oracle Cloud Always Free | **Not verified**: the page returned 403 to my fetch | Check it yourself in a browser |

**My pick: one small VPS running `docker compose up` (app + Postgres on the same box), roughly $5/month.** Reasons: the app polls constantly, so anything that sleeps is out; both containers fit in 1-2 GB; no per-service pricing surprises; and you can fully explain the deployment. Your retention work keeps the database small, so a modest disk is enough. The cost is that you run backups, updates and HTTPS yourself. A caddy or nginx reverse proxy gives you HTTPS (with buffering off for SSE). Second choice: Fly.io for the app plus a self-run Postgres on a Fly volume. Ask me to check specific VPS prices when you get to day 22. I did not research them.

## Things you may have missed

- **Timezone:** hour-of-day must use `America/Chicago`, with DST (step 4.8).
- **Data-use terms are unconfirmed** (above). Settle this before a public link goes on a resume.
- **Metro Transit data caveats:** vehicles can report stale positions; trips may have no delay; MVTA and other agencies are separate feeds, not included.
- **Seeing the app run unattended:** the lateness page needs days of data, so deploy early or leave your laptop running through stage 4 to 5.
- **Backups:** only the summaries matter long term; decide whether you care about losing them.
- **CORS:** not needed while the page and API share one origin.
- **Health checks and logging:** Actuator is present; decide what you expose publicly (do not expose everything).
- **Spring Boot 4 specifics** I mentioned (Jackson 3 packages, `@MockitoBean`, modular test starters, `SseEmitter` in the webmvc starter) are from my own knowledge, not checked against 4.1 documentation in this session. Check each against the current reference docs when you reach it.
