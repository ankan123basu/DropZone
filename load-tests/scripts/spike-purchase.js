// The same rush as naive-oversell.js, aimed at the real purchase endpoint.
// See docs/LOAD_TEST_REPORT.md for the commands.
import http from 'k6/http';
import { check, fail, sleep } from 'k6';
import { Counter } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8081';
const STOCK = Number(__ENV.STOCK || 100);
const BUYERS = Number(__ENV.BUYERS || 500);

const accepted = new Counter('purchases_accepted');
const rejected = new Counter('purchases_rejected');
const retries = new Counter('purchase_retries');
const MAX_ATTEMPTS = 5;

// Sold out and limit reached (409) are correct answers, so they must not count as failed requests.
http.setResponseCallback(http.expectedStatuses(200, 201, 202, 409));

export const options = {
  scenarios: {
    // Every buyer presses Buy at the same moment, twice.
    rush: { executor: 'per-vu-iterations', vus: BUYERS, iterations: 2, maxDuration: '1m' },
  },
  thresholds: {
    checks: ['rate==1'],
    // The point of the test: every unit is sold, and not one more.
    purchases_accepted: [`count==${STOCK}`],
  },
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
  // The lifecycle job loads the stock into Redis within a second or so.
  for (let i = 0; i < 20; i++) {
    if (http.get(`${BASE_URL}/api/sales/${saleId}`).json('status') === 'LIVE') return { saleId };
    sleep(0.5);
  }
  fail('The sale did not go live');
}

// Module scope runs once per VU, so each VU is one buyer for the whole test.
const userId = crypto.randomUUID();

export default function ({ saleId }) {
  // One key per press of the button, reused on every retry, exactly as the frontend will do it.
  // Status 0 is a connection error and 503 a temporary failure. In both cases the unit may already be reserved.
  const params = { headers: { 'X-Demo-User-Id': userId, 'Idempotency-Key': crypto.randomUUID() } };
  let res = http.post(`${BASE_URL}/api/sales/${saleId}/purchase`, null, params);
  for (let attempt = 1; attempt < MAX_ATTEMPTS && (res.status === 0 || res.status === 503); attempt++) {
    retries.add(1);
    sleep(0.2 * 2 ** attempt * Math.random());
    res = http.post(`${BASE_URL}/api/sales/${saleId}/purchase`, null, params);
  }
  check(res, { 'accepted or rejected cleanly': (r) => r.status === 202 || r.status === 409 });
  if (res.status === 202) accepted.add(1);
  if (res.status === 409) rejected.add(1);
}

export function teardown({ saleId }) {
  console.log(`saleId=${saleId}`);
}

export function handleSummary(data) {
  const out = __ENV.SUMMARY_FILE;
  return out ? { [out]: JSON.stringify(data, null, 2) } : {};
}
