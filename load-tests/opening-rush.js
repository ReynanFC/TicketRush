// Ex. 3 (#54): the opening of the sales. TICKETS tickets, BUYERS buyers, all at the same instant, 1 ticket each.
//
// Correct outcome: exactly min(TICKETS, BUYERS) orders AWAITING_PAYMENT, everyone else refused (REJECTED or 503),
// never more tickets held than the stock. A 500 is a bug.
//
// Run (dashboard at http://localhost:5665 while it runs, report.html when it ends):
//   docker run --rm -i --network host \
//     -e K6_WEB_DASHBOARD=true -e K6_WEB_DASHBOARD_EXPORT=/scripts/report.html \
//     -v "$PWD/load-tests:/scripts:Z" grafana/k6:2.4.0 run /scripts/opening-rush.js
//
// Smaller run: add -e BUYERS=100 -e TICKETS=50
import http from 'k6/http';
import { check, fail } from 'k6';
import { Counter } from 'k6/metrics';
import { uuidv4 } from 'https://jslib.k6.io/k6-utils/1.4.0/index.js';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const BUYERS = parseInt(__ENV.BUYERS || '1000', 10);
const TICKETS = parseInt(__ENV.TICKETS || '500', 10);

const JSON_HEADERS = { 'Content-Type': 'application/json' };
const DAY_MS = 24 * 60 * 60 * 1000;

// One counter per outcome of POST /orders: the distribution is the result of this test.
const awaitingPayment = new Counter('orders_awaiting_payment'); // 201, got the ticket
const rejected = new Counter('orders_rejected');                 // 201 REJECTED, sold out (ADR 0006)
const lockTimeout = new Counter('orders_503_lock_timeout');      // 503 + Retry-After, refused under contention
const serverErrors = new Counter('orders_5xx_server_error');     // 500 or any other 5xx: a bug (#41: pool timeout?)
const unexpected = new Counter('orders_unexpected');             // anything else (4xx, network error...)

export const options = {
  scenarios: {
    opening: {
      // Closed model: every VU is one buyer who clicks "buy" once, and they all start together.
      executor: 'per-vu-iterations',
      vus: BUYERS,
      iterations: 1,
      // A request can wait up to 30 s for a pool connection (Hikari's connectionTimeout): leave room for it.
      maxDuration: '2m',
    },
  },
  thresholds: {
    // Only the purchase, not the setup requests (tag `name`).
    'http_req_failed{name:create-order}': ['rate==0'],
    'http_req_duration{name:create-order}': ['p(95)<2000'],
    // The guarantee: never more orders holding tickets than tickets.
    orders_awaiting_payment: [`count<=${TICKETS}`],
    orders_5xx_server_error: ['count==0'],
  },
};

function daysFromNow(days) {
  return new Date(Date.now() + days * DAY_MS).toISOString();
}

function postJson(url, body, expectedStatus) {
  const res = http.post(url, body === undefined ? null : JSON.stringify(body), { headers: JSON_HEADERS });
  if (res.status !== expectedStatus) {
    fail(`POST ${url} -> ${res.status} (expected ${expectedStatus}): ${res.body}`);
  }
  return res;
}

export function setup() {
  const event = postJson(`${BASE_URL}/events`, {
    organizerId: uuidv4(),
    name: `k6 opening rush ${new Date().toISOString()}`,
    venue: 'Praia de Caraíva',
    city: 'Porto Seguro',
    startsAt: daysFromNow(30),
  }, 201).json();

  const sector = postJson(`${BASE_URL}/events/${event.id}/sectors`, { name: 'Pista' }, 201).json();

  const lot = postJson(`${BASE_URL}/events/${event.id}/sectors/${sector.id}/lots`, {
    name: '1º lote',
    priceCents: 15000,
    quantity: TICKETS,
    sortOrder: 1,
    startsAt: daysFromNow(-1),
    endsAt: daysFromNow(10),
  }, 201).json();

  postJson(`${BASE_URL}/events/${event.id}/publish`, undefined, 200);

  console.log(`lot ${lot.id} on sale: ${TICKETS} tickets for ${BUYERS} buyers`);
  return { lotId: lot.id };
}

export default function (data) {
  const res = http.post(
    `${BASE_URL}/orders`,
    JSON.stringify({ userId: uuidv4(), items: [{ lotId: data.lotId, quantity: 1 }] }),
    {
      headers: { ...JSON_HEADERS, 'Idempotency-Key': uuidv4() },
      tags: { name: 'create-order' },
      // 201 and 503 are expected outcomes; only the rest counts in http_req_failed.
      responseCallback: http.expectedStatuses(201, 503),
    },
  );

  if (res.status === 201) {
    const status = res.json('status');
    if (status === 'AWAITING_PAYMENT') awaitingPayment.add(1);
    else if (status === 'REJECTED') rejected.add(1);
    else unexpected.add(1);
  } else if (res.status === 503) {
    lockTimeout.add(1);
  } else if (res.status >= 500) {
    serverErrors.add(1);
  } else {
    unexpected.add(1);
    console.warn(`unexpected ${res.status}: ${res.body}`);
  }

  check(res, {
    'answered 201 or 503': (r) => r.status === 201 || r.status === 503,
    '503 tells when to retry': (r) => r.status !== 503 || r.headers['Retry-After'] !== undefined,
  });
}

// Runs once, after every VU finished: the queries that prove the result in the database.
export function teardown(data) {
  // One line per log: k6 escapes the newlines inside a single message.
  [
    `Check in the database: docker exec -it ticketrush-postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB"'`,
    `SELECT total, available FROM lot_stock WHERE lot_id = '${data.lotId}';`,
    `SELECT status, SUM(quantity) FROM reservations WHERE lot_id = '${data.lotId}' GROUP BY status;`,
    `SELECT o.status, COUNT(*) FROM orders o JOIN order_items i ON i.order_id = o.id WHERE i.lot_id = '${data.lotId}' GROUP BY o.status;`,
  ].forEach((line) => console.log(line));
}
