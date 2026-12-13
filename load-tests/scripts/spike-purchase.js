// The same rush as naive-oversell.js, aimed at the real purchase endpoint.
// Every buyer has an account, a token and an IP address, and all rate limits are active.
// The app must run with the profiles "dev,loadtest".
// See docs/LOAD_TEST_REPORT.md for the commands.
import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter, Trend } from 'k6/metrics';
import { BASE_URL, admitAll, buyerIp, createLiveSale, registerBuyers } from './lib/api.js';

const STOCK = Number(__ENV.STOCK || 100);
const BUYERS = Number(__ENV.BUYERS || 500);

const accepted = new Counter('purchases_accepted');
const rejected = new Counter('purchases_rejected');
const retries = new Counter('purchase_retries');
// http_req_duration also counts the setup requests, so purchases are timed separately.
const purchaseDuration = new Trend('purchase_duration', true);
const MAX_ATTEMPTS = 5;

// Sold out and limit reached (409) are correct answers, so they must not count as failed requests.
http.setResponseCallback(http.expectedStatuses(200, 201, 202, 409));

export const options = {
  setupTimeout: '3m',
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

export function setup() {
  // Buyers first: the sale should open only when everyone is ready.
  const tokens = registerBuyers(BUYERS);
  const saleId = createLiveSale(STOCK);
  // This test is about the rush itself, so the waiting room must not spread it out. See waiting-room.js for that.
  admitAll(saleId, tokens);
  // Failure tests use this pause to stop a component before the buyers arrive.
  sleep(Number(__ENV.PAUSE_SECONDS || 0));
  return { tokens, saleId };
}

export default function ({ tokens, saleId }) {
  // VU numbers start at 1. Each VU is one buyer for the whole test.
  const buyer = __VU - 1;
  // One key per press of the button, reused on every retry, exactly as the frontend will do it.
  // Status 0 is a connection error and 503 a temporary failure. In both cases the unit may already be reserved.
  const params = {
    headers: {
      Authorization: `Bearer ${tokens[buyer]}`,
      'X-Forwarded-For': buyerIp(buyer),
      'Idempotency-Key': crypto.randomUUID(),
    },
  };
  let res = http.post(`${BASE_URL}/api/sales/${saleId}/purchase`, null, params);
  for (let attempt = 1; attempt < MAX_ATTEMPTS && (res.status === 0 || res.status === 503); attempt++) {
    retries.add(1);
    sleep(0.2 * 2 ** attempt * Math.random());
    res = http.post(`${BASE_URL}/api/sales/${saleId}/purchase`, null, params);
  }
  purchaseDuration.add(res.timings.duration);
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
