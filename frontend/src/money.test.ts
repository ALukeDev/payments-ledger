import { formatMoney } from './money';

test.each([
  [0, '£0.00'],
  [5, '£0.05'],
  [123456, '£1,234.56'],
  [-5000, '-£50.00'],
  [99999999999999, '£999,999,999,999.99'],
])('%i pence is shown as %s', (pence, shown) => {
  expect(formatMoney(pence, 'GBP', 'en-GB')).toBe(shown);
});

test.each([
  [1000, '+£10.00'],
  [-2550, '-£25.50'],
  [0, '£0.00'],
])('a movement of %i pence is shown as %s', (pence, shown) => {
  expect(formatMoney(pence, 'GBP', 'en-GB', { showPlus: true })).toBe(shown);
});

test('the format follows the language and the currency follows the account', () => {
  expect(formatMoney(123456, 'GBP', 'de-DE')).toBe('1.234,56\u00a0£');
});
