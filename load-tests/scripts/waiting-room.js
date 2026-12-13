// The whole journey of a buyer: join the queue, wait, buy, find the order, pay.
// Shows that the waiting room turns a sudden crowd into a steady flow of purchases.
// The app must run with the profiles "dev,loadtest".
import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter, Trend } from 'k6/metrics';
import { BASE_URL, buyerIp, createLiveSale, patiently, registerBuyers } from './lib/api.js';

const STOCK = Number(__ENV.STOCK || 100);
const BUYERS = Number(__ENV.BUYERS || 500);

// How long a buyer keeps trying when something is broken. The failure tests in scripts/chaos.ps1 use more.
const PATIENCE = Number(__ENV.PATIENCE_SECONDS || 15);

const bought = new Counter('purchases_accepted');
const soldOut = new Counter('buyers_sold_out');
const paid = new Counter('orders_paid');
const unexpected = new Counter('unexpected_results');
const admissionWait = new Trend('admission_wait', true);

http.setResponseCallback(http.expectedStatuses(200, 201, 202, 409));

export const options = {
  setupTimeout: '5m',
  scenarios: {
    crowd: { executor: 'per-vu-iterations', vus: BUYERS, iterations: 1, maxDuration: '5m' },
  },
  thresholds: {
    purchases_accepted: [`count==${Math.min(STOCK, BUYERS)}`],
    orders_paid: [`count==${Math.min(STOCK, BUYERS)}`],
    unexpected_results: ['count==0'],
  },
  summaryTrendStats: ['avg', 'min', 'med', 'p(95)', 'p(99)', 'max'],
};

export function setup() {
  const tokens = registerBuyers(BUYERS);
  return { tokens, saleId: createLiveSale(STOCK) };
}

export default function ({ tokens, saleId }) {
  const buyer = __VU - 1;
  const headers = { Authorization: `Bearer ${tokens[buyer]}`, 'X-Forwarded-For': buyerIp(buyer) };
  const sale = `${BASE_URL}/api/sales/${saleId}`;

  const joinedAt = Date.now();
  let res = patiently(() => http.post(`${sale}/queue`, null, { headers }), PATIENCE);
  // Stop waiting when the drop sells out, as a real buyer would.
  while (res.status === 200 && res.json('state') !== 'ADMITTED' && !res.json('soldOut')) {
    sleep(1);
    res = patiently(() => http.get(`${sale}/queue/status`, { headers }), PATIENCE);
  }
  if (!check(res, { 'queue answered': (r) => r.status === 200 })) {
    unexpected.add(1);
    return;
  }
  if (res.json('state') !== 'ADMITTED') {
    soldOut.add(1);
    return;
  }
  admissionWait.add(Date.now() - joinedAt);

  const purchase = { headers: { ...headers, 'Idempotency-Key': crypto.randomUUID() } };
  res = patiently(() => http.post(`${sale}/purchase`, null, purchase), PATIENCE);
  if (res.status === 409 && res.json('code') === 'SOLD_OUT') {
    soldOut.add(1);
    return;
  }
  if (!check(res, { 'purchase accepted': (r) => r.status === 202 })) {
    unexpected.add(1);
    return;
  }
  bought.add(1);

  const order = findOrder(headers);
  if (!check(order, { 'order created': (o) => o !== undefined })) {
    unexpected.add(1);
    return;
  }
  const payment = { headers: { ...headers, 'Idempotency-Key': crypto.randomUUID() } };
  res = patiently(() => http.post(`${BASE_URL}/api/orders/${order.id}/pay`, null, payment), PATIENCE);
  if (check(res, { 'order paid': (r) => r.status === 200 && r.json('orderStatus') === 'PAID' })) paid.add(1);
  else unexpected.add(1);
}

// The worker creates the order a moment after the purchase was accepted.
function findOrder(headers) {
  for (let i = 0; i < PATIENCE * 2; i++) {
    const res = http.get(`${BASE_URL}/api/orders/me`, { headers });
    if (res.status === 200 && res.json().length > 0) return res.json()[0];
    sleep(0.5);
  }
  return undefined;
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
