# Delivery Promise Service (prototype)

Answers: **for item X from seller Y going to zip Z, what are the delivery options and dates?**
When a promise is shown (for example a Google search results page listing Supermart products), the service
publishes a `delivery-promise-shown` event to Kafka.

This is a dev-only showcase. All data is mocked, and Kafka runs as an **embedded single-node KRaft broker**
(no ZooKeeper) inside the app.

## Run

```bash
source env.sh             # puts the project-local JDK 21 + Maven (in .tools/) on PATH
mvn test                  # 19 tests: date math + API + Kafka round trip
mvn spring-boot:run       # app on :8080, embedded Kafka on localhost:9092
```

## How a promise is built

```
request(itemId, sellerId, zip, qty)
  1. zip -> lat/lon, state, zip3                         (reference cache)
  2. eligibility system: eligible? allowed speeds?        (MockEligibilityClient)
  3. FCs open to the seller with stock >= qty, nearest first   (FcSelector)
  4. for each speed (SAME_DAY, STANDARD):
       candidate FCs (same-day: within 50 miles only)
       x carrier lanes FC -> customer zip3
       -> dates (DeliveryDateCalculator: cutoffs, processing, transit, carrier days off and holidays)
       -> best = earliest date, then cheapest, then nearest
  5. respond + publish DeliveryPromiseShown to Kafka (async; a failure never breaks the response)
```

Date rules (all cutoffs in the FC's local time):

- **SAME_DAY:** ordered before the FC's same-day cutoff and the courier works today means delivery today. Otherwise same-day is not offered.
- **STANDARD:** the order is released today if before the standard cutoff, otherwise the next carrier working day. Then add the FC processing days, then the lane's transit days, counting only carrier working days.

When a speed can't be offered, `unavailable[]` gives the reason:
`NOT_ELIGIBLE_FOR_ITEM`, `NO_INVENTORY_WITHIN_SAME_DAY_RADIUS`, `NO_INVENTORY`, `NO_CARRIER_COVERAGE`, `PAST_SAME_DAY_CUTOFF`.

## API

| Method | Path | Purpose |
|---|---|---|
| GET | `/v1/delivery-options?itemId&sellerId&zip[&qty][&source][&asOf]` | Promise for one item; publishes 1 event |
| POST | `/v1/search-impressions` | Simulates a search results page: promise per item, 1 event per item, shared `impressionId` |
| GET | `/v1/events/recent?limit=20` | Events the sample consumer read back from Kafka |

`asOf` (ISO instant) evaluates as if it were that moment. Use it to demo cutoffs.

```bash
# Thursday 9am Dallas: same-day + standard
curl 'localhost:8080/v1/delivery-options?itemId=I-300&sellerId=SUPERMART&zip=75201&asOf=2026-12-10T15:00:00Z'

# Same request at 1pm Dallas: same-day gone (PAST_SAME_DAY_CUTOFF)
curl 'localhost:8080/v1/delivery-options?itemId=I-300&sellerId=SUPERMART&zip=75201&asOf=2026-12-10T19:00:00Z'

# Google search showing two listings
curl -X POST localhost:8080/v1/search-impressions -H 'Content-Type: application/json' -d '{
  "source": "GOOGLE_SEARCH", "query": "wireless headphones", "zip": "10001",
  "items": [{"itemId": "I-200", "sellerId": "SUPERMART"}, {"itemId": "I-200", "sellerId": "S-1001"}]}'

curl 'localhost:8080/v1/events/recent?limit=5'
```

## Demo scenarios (mock data in `src/main/resources/data/`)

| Item | Seller | Zip | Shows |
|---|---|---|---|
| I-300 cereal | SUPERMART | 75201 / 75034 / 10001 / 60601 | Same-day + 2-day |
| I-100 55" TV | SUPERMART | 75201 | Oversized: standard only |
| I-400 power bank | SUPERMART | 10001 | Hazmat: standard only |
| I-500 spray paint | SUPERMART | 90012 | Restricted in CA: ineligible |
| I-600 toaster | SUPERMART | any | Discontinued: ineligible |
| I-200 headphones | S-1001 | 10001 | Marketplace seller out of stock at EWR1, ships from DFW1 in 3 days |
| I-300 cereal | SUPERMART | 59001 | Rural Montana: no carrier coverage |

FCs: DFW1, HOU1, EWR1, ORD1, LAX1 (LAX1 has 1 processing day).
Carriers: METRODASH (same-day, 7 days), PARCELX (Mon-Sat), GROUNDLINE (free, Mon-Fri).

## Kafka

- Topic `delivery-promise-shown`, 3 partitions, key = `itemId`, JSON value (`DeliveryPromiseShownEvent`).
- `EmbeddedKraftBrokerInitializer` starts the broker before the Spring context and sets `spring.kafka.bootstrap-servers`.
- To use a real cluster: set `delivery.kafka.embedded.enabled=false` and `spring.kafka.bootstrap-servers=...`.
- `PromiseEventListener` (group `promise-analytics`) is a sample consumer standing in for analytics.

## Code map

| Package | What |
|---|---|
| `api` | REST controllers, request/response DTOs, error handling |
| `cache` | `ReferenceDataCache` interface + in-memory impl loaded from JSON (Redis can replace it later) |
| `eligibility` | `EligibilityClient` port + mock |
| `fulfillment` | FC selection, distance |
| `promise` | Date calculator + orchestration service |
| `events` | Event payload, Kafka producer, sample consumer |
| `kafka` | Embedded KRaft broker + topic config |

## Next steps beyond the prototype

Real eligibility client (with timeout and circuit breaker), Redis-backed cache, a response cache keyed by
(item, seller, zip3, cutoff window), customer-timezone labels, promise-accuracy tracking against actual deliveries.
