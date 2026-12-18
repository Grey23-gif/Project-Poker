import test from 'node:test';
import assert from 'node:assert/strict';
import { newestClock, clockAge } from '../src/features/poker-tours/clockPresentation.ts';

const sample = (version, serverTime, clockStatus = 'RUNNING') => ({
  received: 1000,
  state: { version, serverTime, clockStatus },
});

test('late responses cannot replace a newer version or a newer projection', () => {
  const newest = sample(4, '2026-11-26T16:20:04Z');
  assert.equal(newestClock(newest, sample(3, '2026-11-26T16:20:05Z')), newest);
  assert.equal(newestClock(newest, sample(4, '2026-11-26T16:20:03Z')), newest);
  const next = sample(5, '2026-11-26T16:20:07Z');
  assert.equal(newestClock(newest, next), next);
});

test('a throttled tab catches up using monotonic time; a paused clock stays frozen', () => {
  const running = sample(1, '2026-11-26T16:20:00Z');
  assert.equal(clockAge(running, 8499), 7);
  assert.equal(clockAge(running, 999), 0);
  assert.equal(clockAge(sample(2, '2026-11-26T16:20:00Z', 'PAUSED'), 8499), 0);
});
