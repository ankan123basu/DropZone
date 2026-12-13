import assert from 'node:assert/strict';
import { test } from 'node:test';
import { boxesLeft, dropLook, leavingOrder, planShelf } from './boxes.ts';

test('draws one box per pair until there would be too many', () => {
  assert.deepEqual(planShelf(50), { boxes: 50, pairsPerBox: 1, columns: 10 });
  assert.deepEqual(planShelf(500), { boxes: 167, pairsPerBox: 3, columns: 20 });
  assert.ok(planShelf(1_000_000).boxes <= 200);
});

test('the shelf is empty only when nothing is left', () => {
  const plan = planShelf(500);
  assert.equal(boxesLeft(1, plan), 1);
  assert.equal(boxesLeft(0, plan), 0);
  assert.equal(boxesLeft(500, plan), plan.boxes);
});

test('every box leaves exactly once', () => {
  const order = leavingOrder(167);
  assert.deepEqual(order.toSorted((a, b) => a - b), Array.from({ length: 167 }, (_, i) => i));
  assert.deepEqual(order, leavingOrder(167));
});

test('a product keeps its look', () => {
  assert.equal(dropLook('DropZone Ember').color, '#ff7a33');
  assert.deepEqual(dropLook('Some shoe'), dropLook('Some shoe'));
});
