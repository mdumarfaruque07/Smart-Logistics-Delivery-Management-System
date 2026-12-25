# Parcelway | Smart Logistics & Delivery Management System

Parcelway lets a customer order from a warehouse, a delivery partner confirm pickup and an admin manage stock. The dispatcher picks a free rider by road distance. A small C++ engine calculates shortest paths on a sample road network, and the dashboard simulates movement along the route.

## Try the Docker demo

Install Docker with Compose v2. From the project root, copy [.env.example](.env.example) to `.env` if you do not already have one. Choose distinct values for `POSTGRES_PASSWORD` and `DEMO_PASSWORD` (12–128 characters for the demo password). Keep this file local.

```sh
docker compose up --build -d
docker compose logs -f app
```

Open [Parcelway](http://127.0.0.1:8081/) when [readiness](http://127.0.0.1:8081/actuator/health/readiness) returns `UP`. The app serves React and the API on the same port. Set `PARCELWAY_PORT` to change the host port. Use separate browser profiles for simultaneous sessions.

| Account | What to try |
| --- | --- |
| `customer@parcelway.test` | Order one notebook to Lake, then open tracking. |
| `partner@parcelway.test` | See the assignment from Market to Central to Lake. Confirm pickup and mark delivered. |
| `admin@parcelway.test` | Check the order chart and search for `PW-NOTE` to see the remaining stock. |

All three accounts use `DEMO_PASSWORD` in this **local demo**. The first run creates the schema in a separate PostgreSQL volume. The Spring `demo` profile seeds three users, two warehouses and four products only on an empty database. Existing local PostgreSQL data stays separate. Changing the environment later leaves existing account passwords unchanged. Stop with `docker compose down` to keep the volume. This setup is intended for local demonstrations.

## How it works

```mermaid
flowchart LR
    UI[React dashboard] --> API[Spring Boot API]
    API --> Orders[Checkout and inventory]
    Orders --> DB[(PostgreSQL)]
    API --> Tracking[Partner updates and tracking]
    Tracking --> DB
    Dispatch[Scheduled dispatch] <--> DB
    Dispatch --> Routes[Route engine adapter]
    Routes --> Redis[(Redis)]
    Routes --> CPP[C++ Dijkstra]
```

- **Checkout** locks stock rows in SKU order. One transaction reserves all items in the lowest-ID warehouse that can fill the whole cart. A per-customer request key protects retries.
- **Dispatch** processes express orders first, then creation time and ID. A transaction-scoped PostgreSQL advisory lock coordinates dispatchers. A partial unique index allows only one active trip per partner.
- **Tracking** polls every three seconds. The server interpolates a position between saved stops using pickup and arrival times. Coordinates and travel speed are simulated.
- **Cancellation** is available to the customer before pickup. `POST /api/orders/{id}/cancel` releases the partner and restores stock in one transaction. Repeated cancellations return 204 without adding stock twice. Pickup closes cancellation with 409. Unreachable orders remain pending until cancelled or a route becomes available.
- **Caching** uses Redis for successful route steps for one hour. Keys include the road file version and direction. Restart after changing map data. On cache failure the adapter uses C++ directly and pauses cache calls for 30 seconds. Checkout and inventory always use PostgreSQL.

Compose enables Redis internally. For a manual launch, set `ROUTING_REDIS_HOST` and optionally `ROUTING_REDIS_PORT` (default 6379) for a trusted local Redis instance. Leave the host unset to run without Redis. No external maps or AI service is required.

## Project layout

```text
frontend/                    Parcelway dashboard (React and Vite)
  public/
  src/
    assets/  components/  pages/  hooks/  services/  styles/
backend/                     Spring Boot API
  pom.xml
  src/main/java/logistics/   Application entry point and feature packages
  src/main/resources/db/     PostgreSQL schema migrations
  src/test/java/logistics/   Backend tests
route-engine/                C++ shortest-path engine used by Spring Boot
  data/                      Sample roads in metres and simulated coordinates
  src/                       Graph loader and Dijkstra algorithm
```

## Start locally on Windows

For PostgreSQL 18 on `127.0.0.1:5432`, build the [route engine](#find-the-shortest-route) and run `mvn -f backend/pom.xml package` once and after backend changes. From the project root, start the backend in PowerShell.

```powershell
.\start-backend.ps1
```

Enter your local `postgres` password at the masked prompt. The launcher checks the `logistics` database and prompts before creating a missing database or applying migrations. Keep the terminal open. Once [backend health](http://127.0.0.1:8080/actuator/health) shows `UP`, start the [React dashboard](#run-the-react-dashboard) in a second terminal. Vite proxies API requests to port 8080.

## Create the PostgreSQL schema manually

From the project root, run these commands once with a local PostgreSQL server running and its command-line tools on your PATH. Use a PostgreSQL account with permission to create a database.

```sh
createdb -U postgres logistics
psql -U postgres -d logistics -v ON_ERROR_STOP=1 --single-transaction -f backend/src/main/resources/db/migration/V1__initial_schema.sql
```

Apply the delivery migration once after V1. For an existing V1 database, start here.

```sh
psql -U postgres -d logistics -v ON_ERROR_STOP=1 --single-transaction -f backend/src/main/resources/db/migration/V2__delivery_dispatch.sql
```

Apply V3 once after V2 to enable safe checkout retries.

```sh
psql -U postgres -d logistics -v ON_ERROR_STOP=1 --single-transaction -f backend/src/main/resources/db/migration/V3__checkout_retries.sql
```

Each inventory row holds one product's available quantity at one warehouse. An order belongs to one customer and one warehouse and can contain several products.

## Run the backend

Build the [route engine](#find-the-shortest-route) from the project root before starting the API. Recompile older binaries to include the `--steps` option. The backend looks for `out/route.exe` and `route-engine/data/` relative to the project root. When running from another directory, set `ROUTING_ROOT` to the absolute project root.

With JDK 17 or newer and Maven 3.6.3 or newer installed, set `SPRING_DATASOURCE_PASSWORD` in your shell to your PostgreSQL password. The defaults are database `logistics` on `localhost:5432` and user `postgres`. Use `SPRING_DATASOURCE_URL` and `SPRING_DATASOURCE_USERNAME` to override them. Start the local server from the project root.

```sh
mvn -f backend/pom.xml spring-boot:run
```

Open [the health endpoint](http://localhost:8080/actuator/health) in a browser. A healthy server returns HTTP 200 with `{"status":"UP"}`. Press Ctrl+C in the terminal to stop the server.

## Run the React dashboard

With the API running on port 8080 and Node.js 22.12+ installed, open a second terminal at the project root.

```sh
npm ci --prefix frontend
npm run dev --prefix frontend
```

Open the local URL printed by Vite. The development server proxies `/api` to Spring Boot. To create a production build run `npm run build --prefix frontend`.

For a local demo, add the warehouse and products from the stock example. Register separate accounts and assign the partner and admin roles in PostgreSQL as described below. Sign in again after each role change. Use separate browser profiles for simultaneous sessions.

- **Admin** — set inventory and see order totals and the last seven days of order volume.
- **Customer** — create a cart, choose an area reachable from the warehouse and place an order. Select an order from history to see the simulated position and ETA, refreshed every three seconds.
- **Partner** — check in, open the assigned trip, confirm pickup and mark the delivery complete. The simulator also progresses trips automatically as their pickup and arrival times pass.

The dashboard sends an `Idempotency-Key` on checkout. It retries a timeout, dropped response or transient HTTP failure up to twice with the same key. Repeating that key with the same cart, address, destination and priority returns the original order ID. A different checkout with that key returns 409. API clients should generate a fresh key for each new purchase.

## Register and sign in

Registration creates a customer account. Use an email address and a password of 12 to 128 characters. The API stores a salted PBKDF2 hash in PostgreSQL. Login uses a session cookie. In PowerShell, this example creates a new demo account and reads the signed-in email.

```powershell
$auth = 'http://localhost:8080/api/auth'
$token = Invoke-RestMethod "$auth/csrf" -SessionVariable session
$headers = @{ 'X-CSRF-TOKEN' = $token.token }
$credentials = @{ email = "demo-$([guid]::NewGuid())@example.org"; password = [guid]::NewGuid().ToString() }
Invoke-RestMethod "$auth/register" -Method Post -WebSession $session -Headers $headers -ContentType 'application/json' -Body ($credentials | ConvertTo-Json)
Invoke-RestMethod "$auth/login" -Method Post -WebSession $session -Headers $headers -ContentType 'application/x-www-form-urlencoded' -Body $credentials
Invoke-RestMethod "$auth/me" -WebSession $session
$token = Invoke-RestMethod "$auth/csrf" -WebSession $session
Invoke-RestMethod "$auth/logout" -Method Post -WebSession $session -Headers @{ 'X-CSRF-TOKEN' = $token.token }
```

Registration returns HTTP 201, invalid details return 400 and a duplicate email returns 409. Login and logout return 204. Invalid credentials and an unauthenticated request to `/me` return 401. Fetch a fresh CSRF token after login for subsequent writes.

## Try the stock API

| Signed-in role | View own profile | Read warehouse stock | Set warehouse stock |
| --- | --- | --- | --- |
| CUSTOMER | Yes | Yes | No |
| PARTNER | Yes | No | No |
| ADMIN | Yes | Yes | Yes |

Public registration always creates a customer. For a local admin demo, use a database operator account to assign the role to your registered demo user, then sign in again. Roles are loaded at login.

```sql
UPDATE users SET role = 'ADMIN' WHERE email = 'your-registered-demo-email@example.org';
```

On a fresh database, run the following SQL in `psql -U postgres -d logistics`. Use the returned warehouse ID in the URL.

```sql
INSERT INTO warehouses (name, address) VALUES ('Central', 'Market Road') RETURNING id;
INSERT INTO products (sku, name) VALUES ('NOTEBOOK', 'Notebook');
```

After assigning the role, use the same demo credentials from the registration example in PowerShell. Sign in, fetch a fresh CSRF token, set the quantity to 12 and read it back.

```powershell
$stockUrl = 'http://localhost:8080/api/warehouses/1/inventory/NOTEBOOK'
$token = Invoke-RestMethod "$auth/csrf" -SessionVariable session
Invoke-RestMethod "$auth/login" -Method Post -WebSession $session -Headers @{ 'X-CSRF-TOKEN' = $token.token } -Body $credentials
$token = Invoke-RestMethod "$auth/csrf" -WebSession $session
Invoke-RestMethod -Method Put -Uri $stockUrl -WebSession $session -Headers @{ 'X-CSRF-TOKEN' = $token.token } -ContentType 'application/json' -Body '{"availableQuantity":12}'
Invoke-RestMethod -Uri $stockUrl -WebSession $session
```

`PUT` creates or replaces the warehouse's stock count. Zero is valid. Invalid quantities return HTTP 400. An unknown warehouse or product returns HTTP 404. A `GET` before the first stock entry also returns HTTP 404.

## Select a warehouse

A signed-in customer or admin can preview which warehouse can fill a cart. Use the session and CSRF token from the stock example.

```powershell
$cart = '{"items":[{"sku":"NOTEBOOK","quantity":2}]}'
Invoke-RestMethod 'http://localhost:8080/api/warehouses/select' -Method Post -WebSession $session -Headers @{ 'X-CSRF-TOKEN' = $token.token } -ContentType 'application/json' -Body $cart
```

The API adds quantities for repeated SKUs and returns the lowest eligible warehouse ID, for example `{"warehouseId":1}`. Selection reads current stock. Reservation happens separately at order placement. An empty cart or invalid quantity returns HTTP 400. If no single warehouse has every requested unit, the response is HTTP 409.

## Place an order

Use a signed-in `CUSTOMER` session with stock available for the requested items. In the registration example, run the following after fetching the new CSRF token and before logging out.

```powershell
$order = '{"deliveryAddress":"Lake","items":[{"sku":"NOTEBOOK","quantity":2}]}'
$placed = Invoke-RestMethod 'http://localhost:8080/api/orders' -Method Post -WebSession $session -Headers @{ 'X-CSRF-TOKEN' = $token.token } -ContentType 'application/json' -Body $order
$placed
```

The server takes the customer identity from the session and selects a warehouse at checkout. It locks the requested stock rows in SKU order, rechecks availability, and tries the next eligible warehouse if necessary. One PostgreSQL transaction records the order, inserts its items and deducts stock. A successful request returns HTTP 201 with a response such as `{"orderId":1,"warehouseId":1,"status":"PLACED"}`. A blank address or invalid cart returns 400. Insufficient stock returns 409.

## Find the shortest route

From the project root, compile the standalone engine with a C++14 compiler and run the sample in PowerShell.

```powershell
New-Item -ItemType Directory -Force out | Out-Null
g++ -std=c++14 -O2 route-engine/src/main.cpp -o out/route.exe
.\out\route.exe route-engine/data/roads.txt Central Lake
```

The result is `3400 Central Market Park Station Lake`. The first value is the total distance in metres. The remaining values are the stops in travel order.

Each nonblank row in `roads.txt` contains two case-sensitive location names without spaces and a nonnegative integer distance. Each road works in both directions. Dijkstra's algorithm uses a min-priority queue to visit the closest pending location. The engine exits with code 1 for invalid input and 2 for disconnected locations, such as Central and Island.

Signed-in users can request `GET /api/routes?from=Central&to=Lake`. The response contains the total metres and each stop's cumulative distance and coordinates. Unknown locations return 400, disconnected locations return 404, and an unavailable executable returns 503.

## Dispatch and track a delivery

1. Use a warehouse named after a road node, such as `Central`. For a street address, include a separate `"destinationNode":"Lake"` in the order. Otherwise the address itself is the node. The dispatcher skips orders with unmapped or disconnected endpoints, leaving them `PLACED` with stock reserved. For existing orders, set `orders.destination_node` to the corresponding node in PostgreSQL.
2. Register a separate demo partner in another PowerShell window. After registration, use the database operator account to run `UPDATE users SET role = 'PARTNER' WHERE email = 'your-partner-email@example.org';` with the registered email. Sign in again and fetch a new CSRF token.
3. In the partner session, check in at a location from `route-engine/data/locations.csv`. This makes the partner available until assigned. Moving a busy partner returns 409.

```powershell
$api = 'http://localhost:8080/api'
$token = Invoke-RestMethod "$api/auth/csrf" -WebSession $session
Invoke-RestMethod "$api/partners/me/location" -Method Put -WebSession $session -Headers @{ 'X-CSRF-TOKEN' = $token.token } -ContentType 'application/json' -Body '{"node":"Market"}'
```

4. Place an order in the customer session. Add `"priority":"EXPRESS"` to the order for priority delivery. Every three seconds, the dispatcher checks express orders first, then standard orders. Within a priority it uses creation time and order ID. It chooses the available partner with the shortest road distance to pickup, breaking ties by partner ID. The partner can read `GET /api/partners/me/assignment` during a trip.
5. Poll the tracking endpoint from the customer's PowerShell window. The customer who placed the order, the assigned partner and admins can view the trip.

```powershell
$tracking = "http://localhost:8080/api/orders/$($placed.orderId)/tracking"
Invoke-RestMethod $tracking -WebSession $session | ConvertTo-Json -Depth 6
```

The order moves from `PLACED` to `ASSIGNED`, `OUT_FOR_DELIVERY` and `DELIVERED`. The ETA includes travel to pickup and onward to the customer at 10 m/s (36 km/h). Each tracking request calculates a simulated position along the saved route. For a faster demo, set `DISPATCH_METRES_PER_SECOND` to `100` before starting the backend. On arrival the partner becomes available at the destination.

## Verification

Run `mvn -f backend/pom.xml test` for the JUnit suite and `npm run build --prefix frontend` for the production dashboard. The Docker build also runs the standalone inventory check below.

[GitHub Actions](.github/workflows/ci.yml) builds the stack on a clean runner, checks readiness and the dashboard, runs [HTTP integration tests](tests/checkout.py) against PostgreSQL, and checks that a route key in Redis expires. The tests create orders, race concurrent clients, cancel and deliver orders, and check role permissions.

To repeat the integration suite locally, use a fresh Compose project name and an unused port. In PowerShell, set `$env:COMPOSE_PROJECT_NAME` to a unique test name, `$env:PARCELWAY_PORT` to `18081` and `$env:DEMO_PASSWORD` to a temporary demo password. Run `docker compose up --build -d`, wait for readiness on that port and run `python tests/checkout.py` with Python 3.10+. Run `docker compose down` in the same terminal to stop the test stack. Use a fresh test volume for each run.

### Standalone inventory check

From the project root with JDK 11 or newer installed, run the following commands.

```sh
javac -d out backend/src/main/java/logistics/inventory/Inventory.java backend/src/test/java/logistics/inventory/InventoryTest.java
java -cp out logistics.inventory.InventoryTest
```

The example adds three notebooks, reserves two and rejects a second request for two. Two callers then request the last notebook. The stock check and deduction share a lock on the warehouse inventory, so only one caller can reserve it.
