// Helpers shared by the load tests.
import http from 'k6/http';
import { fail, sleep } from 'k6';

export const BASE_URL = __ENV.BASE_URL || 'http://localhost:8081';

// The public demo account from .env.example
const ADMIN_EMAIL = __ENV.ADMIN_EMAIL || 'admin@dropzone.local';
const ADMIN_PASSWORD = __ENV.ADMIN_PASSWORD || 'local-admin';

function post(path, body, headers = {}) {
  const res = http.post(`${BASE_URL}${path}`, JSON.stringify(body), {
    headers: { 'Content-Type': 'application/json', ...headers },
  });
  if (res.status >= 300) fail(`POST ${path} returned ${res.status}: ${res.body}`);
  return res.json();
}

// 198.18.0.0/15 is reserved for benchmarks. The app believes this header only in its loadtest
// profile, and behind the Nginx of docker-compose.app.yml.
export function buyerIp(index) {
  return `198.18.${Math.floor(index / 250) % 256}.${(index % 250) + 1}`;
}

export function createLiveSale(stock) {
  const { accessToken } = post('/api/auth/login', { email: ADMIN_EMAIL, password: ADMIN_PASSWORD });
  const admin = { Authorization: `Bearer ${accessToken}` };
  const product = post('/api/admin/products', { name: 'Load test sneaker', pricePaise: 1299900 }, admin);
  const sale = post('/api/admin/sales', {
    productId: product.id,
    totalStock: stock,
    perUserLimit: 1,
    startsAt: new Date(Date.now() - 60000).toISOString(),
    endsAt: new Date(Date.now() + 3600000).toISOString(),
  }, admin);

  // The lifecycle job loads the stock into Redis within a second or so.
  for (let i = 0; i < 20; i++) {
    if (http.get(`${BASE_URL}/api/sales/${sale.id}`).json('status') === 'LIVE') return sale.id;
    sleep(0.5);
  }
  fail('The sale did not go live');
}

// Registers buyers and returns their tokens. Small batches, because BCrypt keeps the server's CPU busy.
export function registerBuyers(count) {
  const run = crypto.randomUUID();
  const tokens = [];
  for (let start = 0; start < count; start += 20) {
    const batch = [];
    for (let i = start; i < Math.min(start + 20, count); i++) {
      const body = JSON.stringify({ email: `buyer-${i}-${run}@example.com`, password: 'load-test-password' });
      batch.push(['POST', `${BASE_URL}/api/auth/register`, body, {
        headers: { 'Content-Type': 'application/json', 'X-Forwarded-For': buyerIp(i) },
      }]);
    }
    for (const res of http.batch(batch)) {
      if (res.status !== 201) fail(`Registration returned ${res.status}: ${res.body}. Is the loadtest profile on?`);
      tokens.push(res.json('accessToken'));
    }
  }
  return tokens;
}

// Sends a request again while the answer is unclear, as the website does. 0 is a broken connection, 500 to 504 mean that
// some part of the system is down. The unit may already be reserved, so a purchase must keep its idempotency key.
export function patiently(send, seconds) {
  const giveUpAt = Date.now() + seconds * 1000;
  let res = send();
  for (let attempt = 0; (res.status === 0 || res.status >= 500) && Date.now() < giveUpAt; attempt++) {
    sleep(Math.min(0.2 * 2 ** attempt, 3) * (0.5 + Math.random() / 2));
    res = send();
  }
  return res;
}

// Sends all buyers through the waiting room and returns once everyone may buy.
export function admitAll(saleId, tokens) {
  const requests = (method, path) => tokens.map((token, i) => [
    method, `${BASE_URL}/api/sales/${saleId}${path}`, null,
    { headers: { Authorization: `Bearer ${token}`, 'X-Forwarded-For': buyerIp(i) } },
  ]);
  // An admission lasts two minutes, which is far longer than this takes for a few hundred buyers.
  for (const res of http.batch(requests('POST', '/queue'))) {
    if (res.status !== 200) fail(`Joining the queue returned ${res.status}: ${res.body}`);
  }
  for (let i = 0; i < 60; i++) {
    const states = http.batch(requests('GET', '/queue/status')).map((res) => res.json('state'));
    if (states.every((state) => state === 'ADMITTED')) return;
    sleep(1);
  }
  fail('Not every buyer was admitted');
}
