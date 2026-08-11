# WeatherApp

A RESTful weather-monitoring web service built with Spring Boot, backed by the OpenWeatherMap API.

## Problem

Raw weather data is only useful if it can be queried, filtered and aggregated on demand. A single API call to a weather provider returns a snapshot for one location at one point in time — it doesn't let you ask "what was the average temperature in Milan last week?" or "give me every recorded pressure reading between 900 and 1000 hPa for a set of cities". Building that kind of query layer on top of a third-party weather API, while keeping the code maintainable and extensible to new filter types, was the core challenge this project set out to solve.

## Approach

WeatherApp periodically samples the OpenWeatherMap API for a configurable list of cities and persists the readings locally. On top of that data store, it exposes a small REST API that lets a client:

- look up the GPS coordinates of a city by name or substring,
- fetch the current weather for any valid coordinate pair,
- filter historical readings by city, coordinates, time period and temperature/pressure ranges,
- compute aggregate statistics (min, max, average, variance) over temperature and pressure, sliced into custom time buckets (hourly, daily, weekly, monthly, or arbitrary multiples).

The filtering engine is the architectural centerpiece: each filter type (by name, coordinates, period, frequency, temperature, pressure) is implemented as its own class built around `java.util.function.Predicate`, all sharing a common generic `Filter<T>` base that supports composing multiple filters together with AND/OR. This keeps every filter independently testable and makes adding a new filter type a matter of writing one small class rather than touching a central switch statement. A dedicated `FilterService<T>` applies any composed filter to a collection via the Stream API, and a `StatsCalculator` reuses the same filtering/bucketing logic to turn a filtered sample into aggregate statistics.

Scheduling is handled with Spring's `@Scheduled`, refreshing the stored dataset from the live API every hour without any manual intervention.

## Result

A working Spring Boot service exposing 9 REST routes (metadata, city lookup, raw/filtered data, live lookup, temperature and pressure statistics), with a filtering system flexible enough to express fairly complex queries (e.g. "all readings for Milan in the last 28 days, with current temperature between 0°C and 20°C, grouped by week") as a single JSON body. The generic `Filter`/`FilterService` design means the same predicate-composition machinery drives both the raw-data endpoints and the statistics endpoints, avoiding duplicated filtering logic. JUnit tests cover coordinate validation and data-loading correctness.

## Tech stack

- Java 15
- Spring Boot (Web, Scheduling)
- Maven
- org.json
- JUnit 5

## Getting started

**Prerequisites:** JDK 15+, Maven (or the bundled `mvnw` wrapper), a valid OpenWeatherMap API key in `config/configuration.json`.

```bash
git clone https://github.com/AlessandroMinutillo/minutillo-scaraggi-nunin
cd weather_app
./mvnw spring-boot:run
```

The application starts listening on port `8080`. Use any HTTP client (Postman, curl, ...) to call the routes below.

## Use case diagram

Through the application a client can:

1. look up the current temperature and pressure for a location via GPS coordinates,
2. compute temperature/pressure statistics over a customizable time range,
3. look up the GPS coordinates of a city by name or substring.

![Use case diagram](https://github.com/AlessandroMinutillo/minutillo-scaraggi-nunin/blob/master/img/use_case_diagram.jpg)

## Routes

| Route | Method | Description | Body fields |
|---|---|---|---|
| `/metadata` | GET | Returns every field alias used by the API | |
| `/data/city` | GET | Returns the full list of available cities | |
| `/data/sampled` | GET | Returns the list of cities used for periodic sampling | |
| `/data/meteo` | GET | Returns every weather reading stored by the application | |
| `/data/meteo/filtered` | POST | Returns stored readings filtered by the JSON body | `name`, `coord`, `period`, `freq`, `temp`, `press` |
| `/dictionary` | GET | Returns the coordinates of cities matching a name or substring | `string` |
| `/now` | GET | Returns the current weather for a pair of coordinates | `lat`, `lon` |
| `/stats/temp` | POST | Returns temperature statistics for filtered readings | `name`, `coord`, `period`, `freq`, `temp`, `press` |
| `/stats/press` | POST | Returns pressure statistics for filtered readings | `name`, `coord`, `period`, `freq`, `temp`, `press` |

## Filters

Filters are built on top of `java.util.function.Predicate`. `Filter<T>` (package `msn.weather_app.util.filter`) is a generic class wrapping a single `Predicate<T>`: `buildLogic()` sets it up, while `andCat()` / `orCat()` return the AND/OR composition of two filters. The type parameter `T` is the collection element type the filter applies to (`City` or `RecordMeteo`). Every other class in the `filter` package extends `Filter` and overrides `buildLogic()` with its own matching logic.

Applying a filter to a `City`/`RecordMeteo` collection is the job of the generic `FilterService<T>`, whose `applyFilter` method takes a list and a filter and returns the filtered list via `stream().filter(Predicate).collect(Collectors.toList())`.

Filters are used in the POST routes. The example below shows the structure of a generic filter object — every field (`name`, `coord`, `period`, `freq`, `temp`, `press`) is optional and fields are combined with AND by default.

Generic filter structure:

![Generic filter](https://github.com/AlessandroMinutillo/minutillo-scaraggi-nunin/blob/master/img/es_filter.JPG)

- `name`: name (or substring) of the city to search for; multiple cities can be separated with `;`.
- `coord`: latitude/longitude to match. Both `lat` and `lon` are required.
- `period`: the time window of interest — last hour/day/week/month, or a custom multiple of hours/days/weeks/months following the syntax shown above. If omitted, every stored reading is considered.
- `freq`: how the selected period should be bucketed (one or more hours/days/weeks/months). If omitted, the whole period is treated as a single bucket (`total`).
- `temp`: numeric range filters on current, minimum, maximum or perceived temperature. Multiple temperature filters are combined with AND by default.
- `press`: numeric range filter on pressure.

Example — route `data/meteo/filtered`

Request body:

![Filter example request](https://github.com/AlessandroMinutillo/minutillo-scaraggi-nunin/blob/master/img/json_data.JPG)

This filter selects every reading for the city of "Milan" in the last hour.

Response:

![Filter example response](https://github.com/AlessandroMinutillo/minutillo-scaraggi-nunin/blob/master/img/es_data.JPG)

The response shape is `HashMap<String, ArrayList<RecordMeteo>>`.

## Statistics

Temperature and pressure statistics are available separately via the POST routes `stats/temp` and `stats/press`. Both return a JSON object with statistics for the filtered readings, scoped to the selected `period` and split according to the requested `freq`. Each statistic block is a `HashMap<String, HashMap<String, Double>>` built by `StatsCalculator` (package `stats`).

Example — route `stats/temp`

Request body:

![Stats example request](https://github.com/AlessandroMinutillo/minutillo-scaraggi-nunin/blob/master/img/json_stat.JPG)

This filter selects every reading for "Milan" over the last 28 days, with current temperature between 0°C and 20°C, bucketed weekly.

Response:

![Stats example response](https://github.com/AlessandroMinutillo/minutillo-scaraggi-nunin/blob/master/img/es_stat.JPG)

The response shape is `HashMap<String, HashMap<String, Double>>`.

## Class diagrams

- `msn.weather_app`

![application](https://github.com/AlessandroMinutillo/minutillo-scaraggi-nunin/blob/master/img/packages.jpg)

- `msn.weather_app.database`

![database](https://github.com/AlessandroMinutillo/minutillo-scaraggi-nunin/blob/master/img/database.jpg)

- `msn.weather_app.exception`

![exception](https://github.com/AlessandroMinutillo/minutillo-scaraggi-nunin/blob/master/img/exception.jpg)

- `msn.weather_app.model`

![model](https://github.com/AlessandroMinutillo/minutillo-scaraggi-nunin/blob/master/img/model.jpg)

- `msn.weather_app.service`

![service](https://github.com/AlessandroMinutillo/minutillo-scaraggi-nunin/blob/master/img/service.jpg)

- `msn.weather_app.util.filter`

![filter](https://github.com/AlessandroMinutillo/minutillo-scaraggi-nunin/blob/master/img/filter.jpg)

- `msn.weather_app.util.parser`

![parser](https://github.com/AlessandroMinutillo/minutillo-scaraggi-nunin/blob/master/img/parser.jpg)

- `msn.weather_app.util.stats`

![stats](https://github.com/AlessandroMinutillo/minutillo-scaraggi-nunin/blob/master/img/stats.jpg)

## Sequence diagrams

- `/metadata`

![metadata](https://github.com/AlessandroMinutillo/minutillo-scaraggi-nunin/blob/master/img/metadata.jpg)

- `/data/city`

![data/city](https://github.com/AlessandroMinutillo/minutillo-scaraggi-nunin/blob/master/img/data_city.jpg)

- `/data/sampled`

![data/sampled](https://github.com/AlessandroMinutillo/minutillo-scaraggi-nunin/blob/master/img/data_sampled.jpg)

- `/data/meteo`

![data/meteo](https://github.com/AlessandroMinutillo/minutillo-scaraggi-nunin/blob/master/img/data_meteo.jpg)

- `/data/meteo/filtered`

![data/meteo/filtered](https://github.com/AlessandroMinutillo/minutillo-scaraggi-nunin/blob/master/img/data_meteo_filtered.jpg)

- `/dictionary`

![dictionary](https://github.com/AlessandroMinutillo/minutillo-scaraggi-nunin/blob/master/img/dictionary.jpg)

- `/now`

![now](https://github.com/AlessandroMinutillo/minutillo-scaraggi-nunin/blob/master/img/now.jpg)

- `/stats/temp`

![stats/temp](https://github.com/AlessandroMinutillo/minutillo-scaraggi-nunin/blob/master/img/stats_temp.jpg)

- `/stats/press`

![stats/press](https://github.com/AlessandroMinutillo/minutillo-scaraggi-nunin/blob/master/img/stats_press.jpg)

## Author

Alessandro Minutillo
