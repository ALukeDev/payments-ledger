export type Load = 'coin' | 'bag' | 'barrow' | 'cart';

export function loadFor(pence: number): Load {
  if (pence <= 1_000) {
    return 'coin';
  }
  if (pence <= 10_000) {
    return 'bag';
  }
  return pence <= 100_000 ? 'barrow' : 'cart';
}
