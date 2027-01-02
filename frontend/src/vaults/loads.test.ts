import { loadFor } from './loads';

test.each([
  [1, 'coin'],
  [1_000, 'coin'],
  [1_001, 'bag'],
  [10_000, 'bag'],
  [10_001, 'barrow'],
  [100_000, 'barrow'],
  [100_001, 'cart'],
])('a payment of %i pence is carried as a %s', (pence, load) => {
  expect(loadFor(pence)).toBe(load);
});
