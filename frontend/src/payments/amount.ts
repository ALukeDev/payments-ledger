const largestPaymentPence = 100_000_000;

export type ParsedAmount = { pence: number } | { problem: 'invalid' | 'zero' | 'tooLarge' };

export function parsePounds(text: string, maximumPence = largestPaymentPence): ParsedAmount {
  const match = /^£?\s*(\d+|\d{1,3}(?:,\d{3})+)(?:\.(\d{1,2}))?$/.exec(text.trim());
  if (!match?.[1]) {
    return { problem: 'invalid' };
  }
  const digits = (match[1].replaceAll(',', '') + (match[2] ?? '').padEnd(2, '0')).replace(/^0+/, '');
  if (digits === '') {
    return { problem: 'zero' };
  }
  if (digits.length > String(maximumPence).length || Number(digits) > maximumPence) {
    return { problem: 'tooLarge' };
  }
  return { pence: Number(digits) };
}
