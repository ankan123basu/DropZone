// The same rush as naive-oversell.js, aimed at the real purchase endpoint.
// With RATE set, a spike instead: from 0 to RATE presses per second in 10 seconds, held for 20 seconds.
// Every buyer has an account, a token and an IP address, and all rate limits are active.
// The app must run with the profiles "dev,loadtest", or behind Nginx with docker-compose.app.yml.
// See docs/LOAD_TEST_REPORT.md for the commands.
import http from 'k6/http';
import { check, sleep } from 'k6';
import exec from 'k6/execution';
import { Counter, Trend } from 'k6/metrics';
import { BASE_URL, admitAll, buyerIp, createLiveSale, registerBuyers } from './lib/api.js';

const STOCK = Number(__ENV.STOCK || 100);
const RATE = Number(__ENV.RATE || 0);
// In a spike every buyer presses about once per second, which stays within the limit of 10 presses in 10 seconds.
const BUYERS = Number(__ENV.BUYERS || RATE || 500);

const accepted = new Counter('purchases_accepted');
const rejected = new Counter('purchases_rejected');
const retries = new Counter('purchase_retries');
// http_req_duration also counts the setup requests, so purchases are timed separately.
const purchaseDuration = new Trend('purchase_duration', true);
const MAX_ATTEMPTS = 5;

// Sold out and limit reached (409) are correct answers, so they must not count as failed requests.
http.setResponseCallback(http.expectedStatuses(200, 201, 202, 409));

// Every buyer presses Buy at the same moment, twice.
const rush = { executor: 'per-vu-iterations', vus: BUYERS, iterations: 2, maxDuration: '1m' };

// Presses arrive at a fixed rate, whether or not the server keeps up. A slow server cannot slow the test down.
const spike = {
  executor: 'ramping-arrival-rate',
  startRate: 0,
  timeUnit: '1s',
  preAllocatedVUs: 500,
  maxVUs: 1000,
  stages: [
    { target: RATE, duration: '10s' },
    { target: RATE, duration: '20s' },
    { target: 0, duration: '5s' },
  ],
};

export const options = {
  setupTimeout: '5m',
  scenarios: { purchases: RATE ? spike : rush },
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
  // In a rush each VU is one buyer, and VU numbers start at 1. In a spike the buyers take turns.
  const buyer = RATE ? exec.scenario.iterationInTest % BUYERS : __VU - 1;
  // One key per press of the button, reused on every retry, exactly as the frontend will do it.
  // Status 0 is a connection error, 502 and 504 come from Nginx when an instance dies, and 503 is a temporary failure.
  // In all these cases the unit may already be reserved.
  const params = {
    headers: {
      Authorization: `Bearer ${tokens[buyer]}`,
      'X-Forwarded-For': buyerIp(buyer),
      'Idempotency-Key': crypto.randomUUID(),
    },
  };
  let res = http.post(`${BASE_URL}/api/sales/${saleId}/purchase`, null, params);
  for (let attempt = 1; attempt < MAX_ATTEMPTS && isUnclear(res); attempt++) {
    retries.add(1);
    sleep(0.2 * 2 ** attempt * Math.random());
    res = http.post(`${BASE_URL}/api/sales/${saleId}/purchase`, null, params);
  }
  purchaseDuration.add(res.timings.duration);
  check(res, { 'accepted or rejected cleanly': (r) => r.status === 202 || r.status === 409 });
  if (res.status === 202) accepted.add(1);
  if (res.status === 409) rejected.add(1);
}

function isUnclear(res) {
  return [0, 502, 503, 504].includes(res.status);
}

export function teardown({ saleId }) {
  console.log(`saleId=${saleId}`);
}

export function handleSummary(data) {
  // k6 adds what setup() returned, which includes the login tokens of all buyers.
  delete data.setup_data;
  const out = __ENV.SUMMARY_FILE;
  return out ? { [out]: JSON.stringify(data, null, 2) } : {};
}
