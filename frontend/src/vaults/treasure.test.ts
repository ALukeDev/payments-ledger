import { mostCoins, mostGems, treasureFor } from './treasure';

test('no money shows nothing at all', () => {
  expect(treasureFor(0)).toMatchObject({ coins: 0, chests: [0, 0], gems: 0 });
  expect(treasureFor(-5_000)).toEqual(treasureFor(0));
});

test('any money shows at least one coin', () => {
  expect(treasureFor(1).coins).toBe(1);
});

test('more money never shows less treasure, and never more than the scene can draw', () => {
  const balances = [0, 1, 100, 999, 10_000, 50_000, 99_999, 100_000, 240_000, 500_000, 1_000_000, 100_000_000];
  const shown = balances.map(treasureFor);
  for (const [index, more] of shown.entries()) {
    const less = shown[index - 1] ?? more;
    expect(more.coins).toBeGreaterThanOrEqual(less.coins);
    expect(more.spread).toBeGreaterThanOrEqual(less.spread);
    expect(more.height).toBeGreaterThanOrEqual(less.height);
    expect(more.chests[0]).toBeGreaterThanOrEqual(less.chests[0]);
    expect(more.chests[1]).toBeGreaterThanOrEqual(less.chests[1]);
    expect(more.gems).toBeGreaterThanOrEqual(less.gems);
  }
  expect(shown.at(-1)).toMatchObject({ coins: mostCoins, chests: [1, 1], gems: mostGems });
});

test('a payment of a penny never changes the scene by more than one coin and one gem', () => {
  for (let pence = 1; pence <= 1_100_000; pence += 1) {
    const before = treasureFor(pence);
    const after = treasureFor(pence - 1);
    const largest = Math.max(
      before.coins - after.coins,
      before.gems - after.gems,
      (before.chests[0] - after.chests[0]) * 100,
      (before.chests[1] - after.chests[1]) * 100,
    );
    if (largest > 1) {
      throw new Error(`${pence} pence: ${JSON.stringify({ before, after })}`);
    }
  }
});
