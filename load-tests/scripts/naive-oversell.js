// Shows that the naive check-then-insert endpoint oversells under concurrency.
// The app must run with the profiles "dev,naive". See docs/LOAD_TEST_REPORT.md for the commands.
import http from 'k6/http';
import { check } from 'k6';
import { Counter, Gauge } from 'k6/metrics';
import { BASE_URL, createLiveSale } from './lib/api.js';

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

export function setup() {
  return { saleId: createLiveSale(STOCK) };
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
  // k6 adds what setup() returned, which includes the login tokens of all buyers.
  delete data.setup_data;
  const out = __ENV.SUMMARY_FILE;
  return out ? { [out]: JSON.stringify(data, null, 2) } : {};
}
