# late again

[![CI](https://github.com/lowvisjacket/late-again/actions/workflows/CI.yaml/badge.svg)](https://github.com/lowvisjacket/late-again/actions/workflows/CI.yaml)
[![Release](https://img.shields.io/github/v/release/lowvisjacket/late-again)](https://github.com/lowvisjacket/late-again/releases/latest)
[![Java 21](https://img.shields.io/badge/Java-21-007396?logo=openjdk&logoColor=white)](https://openjdk.org/projects/jdk/21/)
[![Spring Boot 4](https://img.shields.io/badge/Spring%20Boot-4.1-6DB33F?logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)

A live map of every bus and train in two Minnesota cities:

- **Twin Cities:** every Metro Transit bus and train in Minneapolis and Saint Paul.
- **Rochester:** every Rochester Public Transit bus.

See where your ride is right now, and whether it is running late.

![Rochester in dark mode: routes 25, 26 and 203 ticked and drawn across the city, and a Route 203 popup heading to Downtown Transit Center B at 18 mph, on time](docs/screenshots/rochester.png)
<p align="center"><em>Rochester: three routes ticked, and the details of a Route 203 bus</em></p>

![The Twin Cities in dark mode: six routes ticked and drawn across Minneapolis and Saint Paul with their live vehicles, and the route list showing how many vehicles are live on each](docs/screenshots/twin-cities.png)
<p align="center"><em>Twin Cities: six routes ticked across Minneapolis and Saint Paul</em></p>

<table align="center">
  <tr>
    <td><img src="docs/screenshots/phone.jpg" alt="The Twin Cities map on a phone, with the route picker as a bottom sheet" width="250"></td>
    <td><img src="docs/screenshots/phone-rochester.png" alt="Rochester on a phone in dark mode: routes 25, 26 and 550 drawn with delay tags such as +6, and the city switch in the bottom sheet" width="250"></td>
    <td><img src="docs/screenshots/phone-rochester-routes.png" alt="The Rochester route list on a phone: routes 21 to 120 with their colour badges and how many vehicles are live on each" width="250"></td>
  </tr>
  <tr>
    <td align="center"><em>Twin Cities on a phone</em></td>
    <td align="center"><em>Rochester map</em></td>
    <td align="center"><em>Rochester route list</em></td>
  </tr>
</table>

## What it does

- **Two cities.** A switch at the top of the panel flips between the Twin Cities and Rochester. The map flies to the city you pick, and routes, vehicles, rankings and the heatmap all reload for it. Your choice is remembered.
- **Live vehicles.** Positions arrive over one Server-Sent Events stream every 5 seconds and glide to their new spot.
- **Late or on time.** Each vehicle shows how late it is: "3 min late", "2 min early", "On time" or "No estimate". Metro Transit's feed says this directly. Rochester's feed only gives predicted arrival times, so the delay is worked out against the timetable.
- **On-time rankings.** Which routes run most reliably over the last week, by time of day.
- **Routes.** Search and tick routes to draw their lines and show only their vehicles.
- **Click anything.** Click a vehicle to see its whole route, fitted to the screen. Click a route line for its live vehicles.
- **Stops.** Zoom in to street level and the stops appear.
- **Trouble spots.** A heatmap layer shows where vehicles tend to get stuck or bunch up.
- **Works everywhere.** Phone bottom sheet, dark mode, keyboard access to vehicles, reduced-motion support.

## Run it

You need Java 21 and Docker (the database runs in a container).

```bash
./mvnw spring-boot:test-run
```

Then open <http://localhost:8080>. The first start imports both cities' schedules (Metro Transit first, then Rochester), so routes and lines can take a while to appear.

## How it is built

| Part | What |
| --- | --- |
| Backend | Spring Boot 4, Java 21, Postgres, GTFS and GTFS-realtime from Metro Transit and Rochester Public Transit |
| Page | One Thymeleaf template: `src/main/resources/templates/map.html` |
| Styles | Plain CSS with custom properties: `src/main/resources/static/css/map.css` |
| Scripts | Vanilla JavaScript modules, no build step: `src/main/resources/static/js/` |
| Map | Leaflet 1.9.4 with OpenStreetMap tiles |

The scripts are small and commented, one job each:

- `map.js` creates the map and connects the other modules.
- `vehicles.js` handles the live stream, markers, popups and the status pill.
- `routes.js` handles the route picker, lines and route details.
- `stops.js` loads stops for the visible area.
- `heatmap.js` is the trouble spots layer and its controls.
- `sheet.js` is the panel and the phone bottom sheet.
- `util.js` holds shared helpers such as route colours and delay wording.

## Adding a city

Each city is one entry under `late-again.agencies` in `src/main/resources/application.yaml`: its static GTFS zip, its realtime feed URLs, and where the map centres. Its ids get a short prefix (Rochester's is `rpt:`) so they never clash with another city's.

## API

All under `/api/v1`. Endpoints that return a city's data take `?agency=metro` or `?agency=rpt`, and default to `metro`.

| Endpoint | Returns |
| --- | --- |
| `GET /agencies` | The cities: `id`, `name`, operator, and where the map centres |
| `GET /routes` | Every route: `id` and `label` |
| `GET /routes/{id}/shapes` | The route's lines as lists of `[lat, lon]` points |
| `GET /stops?minLat&minLon&maxLat&maxLon` | Stops inside a box |
| `GET /vehicles` | A snapshot of all vehicles |
| `GET /routes/stats/leaderboard` | On-time numbers per route for the rankings |
| `GET /heatmap?kind=stall\|bunch&days=7` | Heatmap cells as `[lat, lon, weight]`, `days` from 1 to 30 |
| `GET /vehicles/stream` | The same snapshot as an SSE `vehicles` event every 5 seconds |

Map data © OpenStreetMap contributors. Transit data from Metro Transit and Rochester Public Transit. Not affiliated with either.
