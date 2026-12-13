import assert from 'node:assert/strict';
import { test } from 'node:test';
import { ApiError } from '../api/errors.ts';
import { isUnresolved, markResolved, runOnce } from './purchaseKeys.ts';

function memoryStore() {
  const items = new Map<string, string>();
  return {
    items,
    getItem: (name: string) => items.get(name) ?? null,
    setItem: (name: string, value: string) => void items.set(name, value),
    removeItem: (name: string) => void items.delete(name),
  };
}

const noWait = () => Promise.resolve();

/** Answers with each outcome in turn and remembers the keys it was called with. */
function server(...outcomes: (ApiError | string)[]) {
  const keys: string[] = [];
  const send = (key: string) => {
    keys.push(key);
    const outcome = outcomes.shift();
    return outcome instanceof ApiError ? Promise.reject(outcome) : Promise.resolve(outcome);
  };
  return { keys, send };
}

test('retries lost replies and temporary failures with the same key', async () => {
  const store = memoryStore();
  const { keys, send } = server(new ApiError(0), new ApiError(503), 'bought');

  assert.equal(await runOnce('buy', send, store, noWait), 'bought');

  assert.equal(keys.length, 3);
  assert.equal(new Set(keys).size, 1);
  assert.equal(store.items.size, 0);
});

test('keeps the key when it gives up, so that pressing again cannot buy twice', async () => {
  const store = memoryStore();
  const down = server(...Array.from({ length: 4 }, () => new ApiError(0)));
  await assert.rejects(runOnce('buy', down.send, store, noWait));
  assert.equal(isUnresolved('buy', store), true);
  const up = server('bought');

  await runOnce('buy', up.send, store, noWait);

  assert.equal(down.keys.length, 4);
  assert.equal(up.keys[0], down.keys[0]);
  assert.equal(isUnresolved('buy', store), false);
});

test('does not retry a final answer, and the next press gets a new key', async () => {
  const store = memoryStore();
  const { keys, send } = server(new ApiError(409, { code: 'SOLD_OUT' }), 'bought');
  await assert.rejects(runOnce('buy', send, store, noWait));

  await runOnce('buy', send, store, noWait);

  assert.equal(keys.length, 2);
  assert.notEqual(keys[0], keys[1]);
});

test('keeps the key after a rate limit, because nothing was processed', async () => {
  const store = memoryStore();
  const { keys, send } = server(new ApiError(429), 'bought');
  await assert.rejects(runOnce('buy', send, store, noWait));

  await runOnce('buy', send, store, noWait);

  assert.equal(keys[0], keys[1]);
});

test('starts with a new key once the outcome is known from elsewhere', async () => {
  const store = memoryStore();
  const { keys, send } = server(new ApiError(429), 'bought');
  await assert.rejects(runOnce('buy', send, store, noWait));

  markResolved('buy', store);
  await runOnce('buy', send, store, noWait);

  assert.notEqual(keys[0], keys[1]);
});

test('different actions have different keys', async () => {
  const store = memoryStore();
  const { keys, send } = server('a', 'b');

  await runOnce('buy:1', send, store, noWait);
  await runOnce('buy:2', send, store, noWait);

  assert.notEqual(keys[0], keys[1]);
});
