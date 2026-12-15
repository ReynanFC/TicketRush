// Ex. 2 (#54): setup() puts one lot on sale, then one buyer creates one order.
// Same steps as aLotOnSale() in CreateOrderIntegrationTest, but over HTTP.
//
// Run: docker run --rm -i --network host grafana/k6:2.4.0 run - < load-tests/create-order.js
import http from 'k6/http';
import { check, fail } from 'k6';
import { uuidv4 } from 'https://jslib.k6.io/k6-utils/1.4.0/index.js';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const JSON_HEADERS = { 'Content-Type': 'application/json' };
const DAY_MS = 24 * 60 * 60 * 1000;

export const options = {
  vus: 1,
  iterations: 1,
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
    name: `k6 ${new Date().toISOString()}`,
    venue: 'Praia de Caraíva',
    city: 'Porto Seguro',
    startsAt: daysFromNow(30),
  }, 201).json();

  const sector = postJson(`${BASE_URL}/events/${event.id}/sectors`, { name: 'Pista' }, 201).json();

  const lot = postJson(`${BASE_URL}/events/${event.id}/sectors/${sector.id}/lots`, {
    name: '1º lote',
    priceCents: 15000,
    quantity: 500,
    sortOrder: 1,
    startsAt: daysFromNow(-1),
    endsAt: daysFromNow(10),
  }, 201).json();

  postJson(`${BASE_URL}/events/${event.id}/publish`, undefined, 200);

  return { lotId: lot.id };
}

export default function (data) {
  const res = http.post(
    `${BASE_URL}/orders`,
    JSON.stringify({ userId: uuidv4(), items: [{ lotId: data.lotId, quantity: 2 }] }),
    { headers: { ...JSON_HEADERS, 'Idempotency-Key': uuidv4() } },
  );

  check(res, {
    'status is 201': (r) => r.status === 201,
    'order is AWAITING_PAYMENT': (r) => r.json('status') === 'AWAITING_PAYMENT',
  });

  console.log(`order ${res.json('id')}: ${res.json('status')}, total ${res.json('totalCents')} cents`);
}
