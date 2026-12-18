import assert from 'node:assert/strict';
import test from 'node:test';
import { definitions, display } from '../src/features/core/management.ts';

test('stock display distinguishes untracked products from tracked products at zero', () => {
  assert.equal(display('stock', null), 'Không theo dõi');
  assert.equal(display('stock', 0), '0');
  assert.equal(display('stock', 7), '7');
});

test('editable core fields follow the profile and inventory contracts', () => {
  assert.deepEqual(definitions.players.create, ['userId']);
  assert.deepEqual(definitions.players.edit, ['fullName', 'phone', 'active']);
  assert.ok(definitions.products.create.includes('trackInventory'));
  assert.ok(!definitions.products.create.includes('stock'));
  assert.ok(!definitions.products.edit.includes('stock'));
  assert.ok(!definitions.products.edit.includes('trackInventory'));
  assert.equal(definitions.inventory.edit.length, 0);
});
