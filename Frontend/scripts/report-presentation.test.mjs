import assert from 'node:assert/strict';
import test from 'node:test';
import { comparisonText, csvFilename, dateError, presetDates } from '../src/features/reports/reportPresentation.ts';

test('report presets use Vietnam midnight, Monday, and calendar month', () => {
  const before = new Date('2026-10-31T16:59:59Z');
  const after = new Date('2026-10-31T17:00:00Z');
  assert.deepEqual(presetDates('TODAY', before), { fromDate: '2026-10-31', toDate: '2026-10-31' });
  assert.deepEqual(presetDates('THIS_MONTH', after), { fromDate: '2026-11-01', toDate: '2026-11-01' });
  const monday = new Date('2026-11-01T17:00:00Z');
  assert.deepEqual(presetDates('THIS_WEEK', monday), { fromDate: '2026-11-02', toDate: '2026-11-02' });
  assert.deepEqual(presetDates('7DAYS', monday), { fromDate: '2026-10-27', toDate: '2026-11-02' });
});

test('custom reports validate real dates and the inclusive 366-day limit', () => {
  assert.equal(dateError({ fromDate: '2024-01-01', toDate: '2024-12-31' }), '');
  assert.notEqual(dateError({ fromDate: '2024-01-01', toDate: '2025-01-01' }), '');
  assert.notEqual(dateError({ fromDate: '2025-02-29', toDate: '2025-03-01' }), '');
  assert.notEqual(dateError({ fromDate: '2025-06-02', toDate: '2025-06-01' }), '');
});

test('period comparisons and download names only use supported server values', () => {
  assert.equal(comparisonText({ comparisonStatus: 'NEW_ACTIVITY', changePercent: null }), 'Phát sinh mới');
  assert.equal(comparisonText({ comparisonStatus: 'NO_CHANGE', changePercent: 0 }), 'Không thay đổi');
  assert.equal(comparisonText({ comparisonStatus: 'DOWN', changePercent: -5.25 }), '-5,25%');
  assert.equal(comparisonText({ comparisonStatus: 'UP', changePercent: Infinity }), undefined);
  assert.equal(csvFilename('attachment; filename="revenue-report_2026-11-02.csv"', 'revenue.csv'), 'revenue-report_2026-11-02.csv');
  assert.equal(csvFilename('attachment; filename="../escape.csv"', 'revenue.csv'), 'revenue.csv');
  assert.equal(csvFilename(null, 'revenue.csv'), 'revenue.csv');
});
