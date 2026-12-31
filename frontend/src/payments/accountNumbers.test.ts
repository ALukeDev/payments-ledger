import { formatSortCode, parseAccountNumber, parseSortCode } from './accountNumbers';

test.each(['999999', '99-99-99', '99 99 99', ' 99-99-99 '])('reads sort code %j', (text) => {
  expect(parseSortCode(text)).toBe('999999');
});

test.each(['', '99999', '9999999', '99-99-9x', '99.99.99'])('refuses sort code %j', (text) => {
  expect(parseSortCode(text)).toBeNull();
});

test.each([
  ['12345678', '12345678'],
  [' 1234 5678 ', '12345678'],
  ['00000001', '00000001'],
])('reads account number %j', (text, digits) => {
  expect(parseAccountNumber(text)).toBe(digits);
});

test.each(['', '1234567', '123456789', '1234-5678', '1234567x'])('refuses account number %j', (text) => {
  expect(parseAccountNumber(text)).toBeNull();
});

test('shows a sort code in pairs', () => {
  expect(formatSortCode('012345')).toBe('01-23-45');
});
