# late again

A live map of every Metro Transit bus and train in Minneapolis and Saint Paul.
See where your ride is right now, and whether it is running late.

![A Route 3 vehicle selected: its route is highlighted, vehicles carry delay tags such as +3, and the popup shows speed, schedule status and how many vehicles are live](docs/screenshots/route.png)

<img src="docs/screenshots/phone.jpg" alt="The map on a phone, with the route picker as a bottom sheet" width="300">

## What it does

- **Live vehicles.** Positions arrive over one Server-Sent Events stream every 5 seconds and glide to their new spot.
- **Late or on time.** Each vehicle shows the agency's delay estimate: "3 min late", "2 min early", "On time" or "No estimate".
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

Then open <http://localhost:8080>. The first start imports the Metro Transit schedule, so routes and lines can take a while to appear.

## How it is built

| Part | What |
| --- | --- |
| Backend | Spring Boot 4, Java 21, Postgres, Metro Transit GTFS and GTFS-realtime |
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

## API

All under `/api/v1`:

| Endpoint | Returns |
| --- | --- |
| `GET /routes` | Every route: `id` and `label` |
| `GET /routes/{id}/shapes` | The route's lines as lists of `[lat, lon]` points |
| `GET /stops?minLat&minLon&maxLat&maxLon` | Stops inside a box |
| `GET /vehicles` | A snapshot of all vehicles |
| `GET /heatmap?kind=stall\|bunch&days=7` | Heatmap cells as `[lat, lon, weight]`, `days` from 1 to 30 |
| `GET /vehicles/stream` | The same snapshot as an SSE `vehicles` event every 5 seconds |

Map data © OpenStreetMap contributors. Transit data from Metro Transit.
