import { describe, expect, it } from 'vitest';
import { formatDate, formatMoney, formatPercent, formatQuantity, todayIso } from './format';

describe('display formatting', () => {
  it('formats money in rupees with Indian digit grouping', () => {
    expect(formatMoney(7875)).toBe('₹7,875.00');
    expect(formatMoney(123456.5)).toBe('₹1,23,456.50');
    expect(formatMoney('3875')).toBe('₹3,875.00');
  });

  it('shows a dash for values that are not numbers', () => {
    expect(formatMoney(null)).toBe('—');
    expect(formatMoney('abc')).toBe('—');
    expect(formatQuantity(undefined)).toBe('—');
  });

  it('keeps quantities to three decimals, as the stock units require', () => {
    expect(formatQuantity(19.5)).toBe('19.5');
    expect(formatQuantity(1.2)).toBe('1.2');
    expect(formatQuantity(10.5)).toBe('10.5');
  });

  it('formats percentages with a percent sign', () => {
    expect(formatPercent(-6)).toBe('-6%');
    expect(formatPercent(5)).toBe('5%');
  });

  it('reads a date-only value as a local date, so it does not shift by a day', () => {
    expect(formatDate('2026-11-25')).toContain('25');
    expect(formatDate(null)).toBe('—');
  });

  it('gives today as a yyyy-mm-dd string', () => {
    expect(todayIso()).toMatch(/^\d{4}-\d{2}-\d{2}$/);
  });
});
