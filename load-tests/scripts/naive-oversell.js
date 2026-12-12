// Shows that the naive check-then-insert endpoint oversells under concurrency.
// The app must run with the profiles "dev,naive". See docs/LOAD_TEST_REPORT.md for the commands.
import http from 'k6/http';
import { check, fail } from 'k6';
import { Counter, Gauge } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8081';
const STOCK = Number(__ENV.STOCK || 100);
const BUYERS = Number(__ENV.BUYERS || 500);

const accepted = new Counter('purchases_accepted');
const soldOut = new Counter('purchases_sold_out');
const ordersInDatabase = new Gauge('orders_in_database');
const oversold = new Gauge('orders_oversold');

// SOLD_OUT (409) is a correct answer, so it must not count as a failed request.
http.setResponseCallback(http.expectedStatuses(200, 201, 409));

export const options = {
  scenarios: {
    // Every buyer presses Buy at the same moment, twice.
    rush: { executor: 'per-vu-iterations', vus: BUYERS, iterations: 2, maxDuration: '1m' },
  },
  thresholds: { http_req_failed: ['rate<0.01'] },
  summaryTrendStats: ['avg', 'min', 'med', 'p(95)', 'p(99)', 'max'],
};

function createOrFail(path, body) {
  const res = http.post(`${BASE_URL}${path}`, JSON.stringify(body), {
    headers: { 'Content-Type': 'application/json' },
  });
  if (res.status !== 201) fail(`POST ${path} returned ${res.status}: ${res.body}`);
  return res.json('id');
}

export function setup() {
  const productId = createOrFail('/api/admin/products', { name: 'Load test sneaker', pricePaise: 1299900 });
  const saleId = createOrFail('/api/admin/sales', {
    productId,
    totalStock: STOCK,
    perUserLimit: 1,
    startsAt: new Date(Date.now() - 60000).toISOString(),
    endsAt: new Date(Date.now() + 3600000).toISOString(),
  });
  return { saleId };
}

export default function ({ saleId }) {
  const res = http.post(`${BASE_URL}/api/naive/sales/${saleId}/purchase`);
  check(res, { 'accepted or sold out': (r) => r.status === 201 || r.status === 409 });
  if (res.status === 201) accepted.add(1);
  if (res.status === 409) soldOut.add(1);
}

export function teardown({ saleId }) {
  // Count rows in Postgres rather than trusting the responses k6 saw.
  const result = http.get(`${BASE_URL}/api/naive/sales/${saleId}/result`).json();
  ordersInDatabase.add(result.orders);
  oversold.add(result.oversold);
  console.log(`stock=${result.totalStock} orders=${result.orders} oversold=${result.oversold}`);
}

export function handleSummary(data) {
  const out = __ENV.SUMMARY_FILE;
  return out ? { [out]: JSON.stringify(data, null, 2) } : {};
}
