import assert from 'node:assert/strict';
import { test } from 'node:test';
import { duration, parsePrice, price } from './format.ts';

test('formats paise as rupees', () => {
  assert.equal(price(1_299_900), '₹12,999');
  assert.equal(price(1_299_950), '₹12,999.50');
});

test('reads prices exactly', () => {
  assert.equal(parsePrice('12,999'), 1_299_900);
  assert.equal(parsePrice('0.1'), 10);
  // 1.15 * 100 is 114.99999999999999 in floating point.
  assert.equal(parsePrice('1.15'), 115);
  for (const bad of ['', '0', '-5', '1.234', 'abc', '1e5']) assert.equal(parsePrice(bad), null, bad);
});

test('rounds countdowns up', () => {
  assert.equal(duration(60_000), '1:00');
  assert.equal(duration(59_001), '1:00');
  assert.equal(duration(1), '0:01');
  assert.equal(duration(0), '0:00');
  assert.equal(duration(-5), '0:00');
  assert.equal(duration(3_845_000), '1:04:05');
  assert.equal(duration(50 * 3_600_000), '2 days');
});
