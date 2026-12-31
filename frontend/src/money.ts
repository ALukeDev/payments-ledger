export function formatMoney(
  minorUnits: number,
  currency: string,
  locale: string,
  { showPlus = false } = {},
): string {
  return new Intl.NumberFormat(locale, {
    style: 'currency',
    currency,
    signDisplay: showPlus ? 'exceptZero' : 'auto',
  }).format(minorUnits / 100);
}
