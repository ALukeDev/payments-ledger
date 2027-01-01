export const mostCoins = 3000;
export const mostGems = 20;

export type Treasure = {
  coins: number;
  spread: number;
  height: number;
  chests: [number, number];
  gems: number;
};

export function treasureFor(pence: number): Treasure {
  const pounds = Math.max(0, pence) / 100;
  const size = Math.min(1, Math.log10(pounds + 1) / 4);
  return {
    coins: pounds === 0 ? 0 : Math.max(1, Math.round(mostCoins * size ** 3)),
    spread: 0.25 + 2.05 * size ** 1.35,
    height: 2.1 * size ** 2.1,
    chests: [portion(pounds, 100, 1_000), portion(pounds, 1_000, 10_000)],
    gems: Math.floor(mostGems * portion(pounds, 2_000, 10_000)),
  };
}

function portion(value: number, from: number, to: number) {
  return Math.min(1, Math.max(0, (value - from) / (to - from)));
}
