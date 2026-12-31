import { parsePounds } from './amount';

test.each([
  ['25', 2500],
  ['25.5', 2550],
  ['25.50', 2550],
  ['£25.50', 2550],
  [' 1,234.56 ', 123456],
  ['0.01', 1],
  ['1.10', 110],
  ['0.29', 29],
  ['007', 700],
  ['1000000', 100_000_000],
])('reads %s', (text, pence) => {
  expect(parsePounds(text)).toEqual({ pence });
});

test.each([
  ['', 'invalid'],
  ['abc', 'invalid'],
  ['-5', 'invalid'],
  ['1.234', 'invalid'],
  ['1.', 'invalid'],
  ['.5', 'invalid'],
  ['1e3', 'invalid'],
  ['12,34', 'invalid'],
  ['0', 'zero'],
  ['0.00', 'zero'],
  ['1000000.01', 'tooLarge'],
  ['99999999999999999999', 'tooLarge'],
])('refuses %j as %s', (text, problem) => {
  expect(parsePounds(text)).toEqual({ problem });
});
