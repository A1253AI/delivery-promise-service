# Request flow: one scenario end to end

This document follows a single request through every class and method it touches, using the real mock data,
so you can read the code alongside it.

**Scenario:** a shopper in Dallas (zip `75201`) searches Google for "breakfast cereal". Google shows Supermart's
*Breakfast Cereal 18oz* (`I-300`, sold by `SUPERMART`) with a delivery date. It is **Thursday 10 Dec 2026, 9:00 am
Dallas time** (`2026-12-10T15:00:00Z`).

**Result:** two options. *Get it today* (same-day courier from the Dallas FC) and *Arrives Sat, Dec 12*
(2-day parcel). One `delivery-promise-shown` event goes to Kafka and is read back by the sample consumer.

---

## 0. Startup (once, before any request)

Everything the request needs is prepared when the app starts.

| Step | Class.method | What happens |
|---|---|---|
| 0.1 | [`DeliveryPromiseApplication.main`](../src/main/java/com/supermart/delivery/DeliveryPromiseApplication.java) | Calls `SpringApplication.run(...)`, which reads `application.yml` and starts Spring. |
| 0.2 | [`EmbeddedKraftBrokerInitializer.initialize`](../src/main/java/com/supermart/delivery/kafka/EmbeddedKraftBrokerInitializer.java) | Registered in `META-INF/spring.factories`, so it runs **before** any bean is created. Starts a single-node KRaft Kafka broker on `localhost:9092`, creates topic `delivery-promise-shown` (3 partitions), and sets `spring.kafka.bootstrap-servers` to the broker's address. |
| 0.3 | [`InMemoryReferenceDataCache` constructor](../src/main/java/com/supermart/delivery/cache/InMemoryReferenceDataCache.java) | Uses `SeedData.read` to load the 6 JSON files in `src/main/resources/data/`, then builds lookup maps: zips by zip, FCs by id, carriers by id, sellers by id, lanes by `fcId\|zip3\|serviceLevel`, inventory by `itemId\|sellerId\|fcId`. Logs `Reference cache loaded: 16 zips, 5 FCs, 3 carriers, 53 lanes, 3 sellers, 21 inventory rows`. |
| 0.4 | [`MockEligibilityClient` constructor](../src/main/java/com/supermart/delivery/eligibility/MockEligibilityClient.java) | Loads `eligibility.json` into a map of `ItemRule` by itemId. |
| 0.5 | [`KafkaTopicConfig.deliveryPromiseShownTopic`](../src/main/java/com/supermart/delivery/kafka/KafkaTopicConfig.java) | Declares the topic. Spring's `KafkaAdmin` would create it on a real cluster; on the embedded broker it already exists. |
| 0.6 | `DeliveryPromiseApplication.clock` | Provides a UTC `Clock` bean, used for "now" when a request has no `asOf`. |
| 0.7 | [`PromiseEventListener.onPromiseShown`](../src/main/java/com/supermart/delivery/events/PromiseEventListener.java) | Spring Kafka starts a consumer in group `promise-analytics`, subscribed to the topic. |
| 0.8 | Spring MVC / Tomcat | Starts listening on port 8080. |

---

## Sequence overview

```mermaid
sequenceDiagram
    autonumber
    participant G as Google / client
    participant C as DeliveryOptionsController
    participant S as DeliveryPromiseService
    participant RC as InMemoryReferenceDataCache
    participant E as MockEligibilityClient
    participant F as FcSelector
    participant D as DeliveryDateCalculator
    participant P as PromiseEventPublisher
    participant K as Kafka (embedded KRaft)
    participant L as PromiseEventListener
    participant R as RecentEventsStore

    G->>C: POST /v1/search-impressions
    C->>S: promise("I-300","SUPERMART","75201",1,asOf)
    S->>RC: zip("75201"), seller("SUPERMART")
    S->>E: check("I-300","SUPERMART",zipInfo)
    E-->>S: eligible, [SAME_DAY, STANDARD]
    S->>F: stockedCandidates(seller,"I-300",1,zipInfo)
    F->>RC: fulfillmentCenters(), availableQty(...)
    F-->>S: DFW1 16.0mi, HOU1 214.8mi, ORD1 795.2mi, EWR1 1361.4mi
    loop each ServiceLevel (SAME_DAY, STANDARD)
        S->>RC: lanes(fcId,"752",level), carrier(id)
        S->>D: quote(fc,carrier,lane,now)
        D-->>S: Quote(shipDate, deliverBy, orderBy)
    end
    S-->>C: DeliveryPromise (2 options)
    C->>P: publishShown(promise, ImpressionContext)
    P->>K: send("delivery-promise-shown", key "I-300", JSON)
    C-->>G: 200 SearchImpressionResponse
    K-->>L: onPromiseShown(record)
    L->>R: add(event)
```

The response to Google does not wait for Kafka: `publishShown` hands the event to the Kafka producer and returns.
The consumer side (steps after the 200) runs on a separate Kafka listener thread.

---

## 1. The HTTP request

```http
POST /v1/search-impressions
Content-Type: application/json

{
  "source": "GOOGLE_SEARCH",
  "query": "breakfast cereal",
  "sessionId": "sess-42",
  "zip": "75201",
  "asOf": "2026-12-10T15:00:00Z",
  "items": [ { "itemId": "I-300", "sellerId": "SUPERMART" } ]
}
```

`asOf` is a demo-only field: it makes the service evaluate as if it were that moment. Leave it out to use the real time.

---

## 2. Controller: `DeliveryOptionsController.searchImpression`

File: [`api/DeliveryOptionsController.java`](../src/main/java/com/supermart/delivery/api/DeliveryOptionsController.java)

1. Spring deserialises the body into a [`SearchImpressionRequest`](../src/main/java/com/supermart/delivery/api/SearchImpressionRequest.java)
   record and validates it because of `@Valid`: `source` is not blank, `zip` matches `\d{5}`, `items` has 1–50 entries,
   and each `Item` has `itemId` and `sellerId`, with `qty` between 1 and 99 if given. A failure returns **400** before any of our code runs.
2. Generates an `impressionId` (random UUID). All items shown on this one results page share it.
3. Builds an [`ImpressionContext`](../src/main/java/com/supermart/delivery/events/ImpressionContext.java)
   `("GOOGLE_SEARCH", impressionId, "breakfast cereal", "sess-42")`.
4. For each item: `qty` defaults to 1, then it calls
   **`DeliveryPromiseService.promise("I-300", "SUPERMART", "75201", 1, 2026-12-10T15:00:00Z)`** (section 3),
   then **`PromiseEventPublisher.publishShown(promise, ctx)`** (section 5).
5. Returns a [`SearchImpressionResponse`](../src/main/java/com/supermart/delivery/api/SearchImpressionResponse.java)
   `(impressionId, [promise])`, which Jackson writes as JSON.

> The single-item endpoint `GET /v1/delivery-options` (`DeliveryOptionsController.deliveryOptions`) follows the same
> path. It just takes query parameters, and the source defaults to `DIRECT`.

---

## 3. Orchestration: `DeliveryPromiseService.promise`

File: [`promise/DeliveryPromiseService.java`](../src/main/java/com/supermart/delivery/promise/DeliveryPromiseService.java)

### 3.1 Decide "now"
`asOf` is given, so `now = 2026-12-10T15:00:00Z`. Otherwise it would be `clock.instant()`.

### 3.2 Look up the customer zip: `ReferenceDataCache.zip("75201")`
[`InMemoryReferenceDataCache.zip`](../src/main/java/com/supermart/delivery/cache/InMemoryReferenceDataCache.java) returns

```
ZipInfo(zip=75201, city=Dallas, state=TX, lat=32.7876, lon=-96.7994, timezone=America/Chicago)
```

`ZipInfo.zip3()` → `"752"`. Carrier coverage is defined per zip3.
*If the zip were unknown:* it throws `UnknownZipException`, and `ApiExceptionHandler.unknownZip` turns it into **400**.

### 3.3 Look up the seller: `ReferenceDataCache.seller("SUPERMART")`
Returns `Seller(SUPERMART, "Supermart", firstParty=true, fcIds=[])`.
*If the seller were unknown:* the result is `DeliveryPromise.ineligible(..., ["UNKNOWN_SELLER"])`, returned immediately.

### 3.4 Check eligibility: `EligibilityClient.check("I-300", "SUPERMART", zipInfo)`
[`MockEligibilityClient.check`](../src/main/java/com/supermart/delivery/eligibility/MockEligibilityClient.java):

1. Finds `ItemRule` I-300: `eligible=true`, `allowedServiceLevels=[SAME_DAY, STANDARD]`, `restrictedStates=[]`.
2. TX is not restricted.
3. Returns `EligibilityResult(eligible=true, allowedServiceLevels=[SAME_DAY, STANDARD], notes=[])`.

Other outcomes: an unknown item gives `ITEM_NOT_FOUND`; I-600 gives `DISCONTINUED`; I-500 to California gives
`RESTRICTED_IN_STATE:CA`. In each case the service returns an ineligible promise with no options. If `check`
threw an exception (eligibility system down), the service returns `ELIGIBILITY_UNAVAILABLE` and shows no date,
because no promise is better than a wrong one.

### 3.5 Find fulfillment centers with stock: `FcSelector.stockedCandidates(seller, "I-300", 1, zipInfo)`
File: [`fulfillment/FcSelector.java`](../src/main/java/com/supermart/delivery/fulfillment/FcSelector.java)

For every FC from `ReferenceDataCache.fulfillmentCenters()`:

| FC | `active` | `Seller.canShipFrom` | `availableQty("I-300","SUPERMART",fc)` ≥ 1 | `Geo.miles` to 75201 | Kept? |
|---|---|---|---|---|---|
| DFW1 | ✓ | ✓ (first party) | 200 | 16.0 | ✓ |
| HOU1 | ✓ | ✓ | 100 | 214.8 | ✓ |
| ORD1 | ✓ | ✓ | 80 | 795.2 | ✓ |
| EWR1 | ✓ | ✓ | 150 | 1361.4 | ✓ |
| LAX1 | ✓ | ✓ | **0** | – | ✗ |

[`Geo.miles`](../src/main/java/com/supermart/delivery/fulfillment/Geo.java) is the haversine (straight-line) distance.
The result is sorted nearest first: `[CandidateFc(DFW1, 16.0), CandidateFc(HOU1, 214.8), CandidateFc(ORD1, 795.2), CandidateFc(EWR1, 1361.4)]`.

### 3.6 Evaluate each service level: `bestOption(level, stocked, zipInfo, now)`
The service loops over `ServiceLevel.values()` = `[SAME_DAY, STANDARD]`. Both are allowed by eligibility. A level that
eligibility doesn't allow would get `UnavailableOption(level, "NOT_ELIGIBLE_FOR_ITEM")`.

#### 3.6a SAME_DAY

1. **Radius filter:** keep candidates within `PromiseProperties.sameDayRadiusMiles` (50, from `application.yml`).
   Only **DFW1** (16.0 mi) remains.
2. **Lanes:** `ReferenceDataCache.lanes("DFW1", "752", SAME_DAY)` →
   `CarrierLane(METRODASH, DFW1, 752, SAME_DAY, transitDays=0, cost=7.99)`.
3. **Carrier:** `ReferenceDataCache.carrier("METRODASH")` → works 7 days a week; holidays Dec 25 and Jan 1.
4. **Dates:** `DeliveryDateCalculator.quote(DFW1, METRODASH, lane, now)` → `sameDay(...)` (see section 4).
   Returns `Quote(shipDate=2026-12-10, deliverBy=2026-12-10, orderBy=2026-12-10T12:00-06:00)`.
5. **`toOption(...)`** builds the `DeliveryOption`:
   - `orderWithinMinutes` = minutes from 09:00 to 12:00 CT = **180**
   - `message(today=2026-12-10, deliverBy=2026-12-10, 180)` → **"Get it today - order within 3 hrs"**
6. Only one candidate, so it is the best.

#### 3.6b STANDARD

1. No radius filter: all 4 stocked FCs are candidates.
2. For each FC, `lanes(fcId, "752", STANDARD)`, then `quote(...)` for each lane (see section 4):

| FC | Carrier (lane) | Release / ship | Transit counting | deliverBy | Cost | Distance |
|---|---|---|---|---|---|---|
| DFW1 | PARCELX (2 days, Mon–Sat) | Thu 10 | Fri 11 (1), Sat 12 (2) | **Sat 12** | 5.99 | 16.0 |
| DFW1 | GROUNDLINE (3 days, Mon–Fri) | Thu 10 | Fri 11 (1), Mon 14 (2), Tue 15 (3) | Tue 15 | 0.00 | 16.0 |
| HOU1 | PARCELX (2 days) | Thu 10 (cutoff 16:00) | Fri 11, Sat 12 | Sat 12 | 5.99 | 214.8 |
| ORD1 | – no lane to 752 – | | | | | |
| EWR1 | – no lane to 752 – | | | | | |

3. **Pick the best** using comparator `BEST`: earliest `deliverBy`, then lowest `shippingCost`, then shortest `fcDistanceMiles`.
   DFW1/PARCELX and HOU1/PARCELX tie on date (Sat 12) and cost (5.99), so the nearer **DFW1** wins.
4. `toOption`: `orderBy` = 17:00 CT, so `orderWithinMinutes` = **480**.
   `message` → 2 days away → **"Arrives Sat, Dec 12 - order within 8 hrs"**.

Ways a level can end up unavailable (`bestOption`'s return reasons):

| Reason | When |
|---|---|
| `NO_INVENTORY_WITHIN_SAME_DAY_RADIUS` | No stocked FC within 50 miles |
| `NO_INVENTORY` | No FC has enough stock for the seller (STANDARD) |
| `NO_CARRIER_COVERAGE` | Candidate FCs exist, but no carrier lane reaches this zip3 |
| `PAST_SAME_DAY_CUTOFF` | Lanes exist, but it is past the same-day cutoff, or the courier is off today |

### 3.7 Assemble the result
```java
new DeliveryPromise("I-300", "SUPERMART", "75201", 1, true, [], now, [sameDayOption, standardOption], [])
```

---

## 4. Date math: `DeliveryDateCalculator.quote`

File: [`promise/DeliveryDateCalculator.java`](../src/main/java/com/supermart/delivery/promise/DeliveryDateCalculator.java)

This class does no I/O, only date arithmetic, which is why it has its own unit test.

```
quote(fc, carrier, lane, now)
  local = now in fc.timezone            15:00Z -> Thu 2026-12-10 09:00 America/Chicago
  switch lane.serviceLevel
    SAME_DAY -> sameDay(fc, carrier, local)
    STANDARD -> standard(fc, carrier, lane, local)
```

**`sameDay`**
- 09:00 is before `fc.sameDayCutoff` (12:00), and `carrier.worksOn(Thu 10)` is true.
- Result: `Quote(ship=Thu 10, deliver=Thu 10, orderBy=Thu 10 12:00 CT)`. Otherwise it returns `Optional.empty()`.

**`standard`** (DFW1 + PARCELX, transit 2)
1. `release`: 09:00 is before `fc.standardCutoff` (17:00), so today (Thu 10). After the cutoff it would be tomorrow.
2. `onOrAfterWorkingDay(carrier, release)`: Thu 10 is a ParcelX working day, so it stays Thu 10.
   (An order on Sunday moves to Monday here.)
3. `ship = addWorkingDays(carrier, release, fc.processingDays=0)` → Thu 10. (LAX1 has `processingDays=1`.)
4. `deliver = addWorkingDays(carrier, ship, lane.transitDays=2)`: walks forward one day at a time, counting only days where
   [`Carrier.worksOn`](../src/main/java/com/supermart/delivery/domain/Carrier.java) is true (right weekday and not a holiday).
   Fri 11 → 1, Sat 12 → 2. Result: **Sat 12**.
5. `orderBy = release at standardCutoff` → Thu 10 17:00 CT.

---

## 5. Publishing the event: `PromiseEventPublisher.publishShown`

File: [`events/PromiseEventPublisher.java`](../src/main/java/com/supermart/delivery/events/PromiseEventPublisher.java)

1. `DeliveryPromiseShownEvent.of(promise, ctx, clock.instant())`
   ([`events/DeliveryPromiseShownEvent.java`](../src/main/java/com/supermart/delivery/events/DeliveryPromiseShownEvent.java))
   copies the impression context and a slim `ShownOption` per option, and adds a new `eventId`.
   `occurredAt` is the real clock time, not `asOf`.
2. Serialised to JSON with Spring's `ObjectMapper`.
3. `kafkaTemplate.send("delivery-promise-shown", key="I-300", json)`. The key decides the partition, so all events for
   one item stay in order on one partition (I-300 lands on partition 2).
4. `.whenComplete(...)` logs a warning on failure. The HTTP request never fails because of Kafka.

```json
{
  "eventId": "b795226f-…",
  "occurredAt": "2026-12-11T03:57:34.621Z",
  "source": "GOOGLE_SEARCH",
  "impressionId": "565b569d-…",
  "query": "breakfast cereal",
  "sessionId": "sess-42",
  "itemId": "I-300",
  "sellerId": "SUPERMART",
  "customerZip": "75201",
  "qty": 1,
  "eligible": true,
  "eligibilityNotes": [],
  "options": [
    { "serviceLevel": "SAME_DAY", "deliverBy": "2026-12-10", "fcId": "DFW1", "carrierId": "METRODASH", "shippingCost": 7.99 },
    { "serviceLevel": "STANDARD", "deliverBy": "2026-12-12", "fcId": "DFW1", "carrierId": "PARCELX",   "shippingCost": 5.99 }
  ]
}
```

---

## 6. The HTTP response

```json
{
  "impressionId": "565b569d-…",
  "results": [{
    "itemId": "I-300", "sellerId": "SUPERMART", "zip": "75201", "qty": 1,
    "eligible": true, "eligibilityNotes": [],
    "evaluatedAt": "2026-12-10T15:00:00Z",
    "options": [
      { "serviceLevel": "SAME_DAY", "deliverBy": "2026-12-10", "shipDate": "2026-12-10",
        "orderBy": "2026-12-10T12:00:00-06:00", "orderWithinMinutes": 180,
        "message": "Get it today - order within 3 hrs",
        "fcId": "DFW1", "fcDistanceMiles": 16.0, "carrierId": "METRODASH",
        "carrierName": "MetroDash Courier (same-day)", "transitDays": 0, "shippingCost": 7.99 },
      { "serviceLevel": "STANDARD", "deliverBy": "2026-12-12", "shipDate": "2026-12-10",
        "orderBy": "2026-12-10T17:00:00-06:00", "orderWithinMinutes": 480,
        "message": "Arrives Sat, Dec 12 - order within 8 hrs",
        "fcId": "DFW1", "fcDistanceMiles": 16.0, "carrierId": "PARCELX",
        "carrierName": "ParcelX", "transitDays": 2, "shippingCost": 5.99 }
    ],
    "unavailable": []
  }]
}
```

---

## 7. Consuming the event: `PromiseEventListener.onPromiseShown`

File: [`events/PromiseEventListener.java`](../src/main/java/com/supermart/delivery/events/PromiseEventListener.java)

This runs on the Kafka listener thread, a few milliseconds after the response.

1. Receives the `ConsumerRecord` (partition 2, key `I-300`, JSON value).
2. `ObjectMapper.readTree` parses the JSON.
3. [`RecentEventsStore.add`](../src/main/java/com/supermart/delivery/events/RecentEventsStore.java) puts it at the
   front of an in-memory list capped at 200.
4. Logs: `Consumed delivery-promise-shown p2@14 item=I-300 zip=75201 source=GOOGLE_SEARCH options=2`.

`GET /v1/events/recent` → `EventsController.recent(limit)` → `RecentEventsStore.recent(limit)` shows it, newest first.

In a real system this consumer would be analytics or promise-accuracy tracking (comparing the promised date with
the actual delivery).

---

## Try it

```bash
source env.sh && mvn spring-boot:run      # terminal 1

curl -s -X POST localhost:8080/v1/search-impressions -H 'Content-Type: application/json' -d '{
  "source":"GOOGLE_SEARCH","query":"breakfast cereal","sessionId":"sess-42","zip":"75201",
  "asOf":"2026-12-10T15:00:00Z","items":[{"itemId":"I-300","sellerId":"SUPERMART"}]}' | python3 -m json.tool

curl -s 'localhost:8080/v1/events/recent?limit=1' | python3 -m json.tool
```

Change one input to see a different branch of the flow:

| Change | Branch exercised |
|---|---|
| `asOf` → `2026-12-10T19:00:00Z` (1 pm CT) | `sameDay` returns empty → `PAST_SAME_DAY_CUTOFF` |
| `itemId` → `I-100` (TV) | eligibility excludes SAME_DAY → `NOT_ELIGIBLE_FOR_ITEM` |
| `zip` → `90012`, `itemId` → `I-500` | `MockEligibilityClient` → `RESTRICTED_IN_STATE:CA` |
| `sellerId` → `S-1001`, `itemId` → `I-200`, `zip` → `10001` | `FcSelector` finds no stock at EWR1 → same-day unavailable; standard ships from DFW1 |
| `zip` → `59001` | no lanes to zip3 `590` → `NO_CARRIER_COVERAGE` |
| `zip` → `99999` | `UnknownZipException` → `ApiExceptionHandler` → 400 |
