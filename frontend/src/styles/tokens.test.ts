import { readFileSync } from 'node:fs';

const book = readFileSync('src/styles/tokens.css', 'utf8');
const vaults = readFileSync('src/vaults/vaults.css', 'utf8');

type Colour = { rgb: number[]; alpha: number };

function colour(name: string, from = book): Colour {
  const value = new RegExp(`--colour-${name}: ([^;]+);`).exec(from)![1]!;
  if (value.startsWith('#')) {
    return { rgb: [1, 3, 5].map((start) => parseInt(value.slice(start, start + 2), 16)), alpha: 1 };
  }
  const [red, green, blue, percent] = value.match(/\d+/g)!.map(Number);
  return { rgb: [red!, green!, blue!], alpha: percent! / 100 };
}

function over(top: Colour, bottom: Colour): Colour {
  return { rgb: top.rgb.map((part, index) => part * top.alpha + bottom.rgb[index]! * (1 - top.alpha)), alpha: 1 };
}

function luminance({ rgb }: Colour) {
  const [red, green, blue] = rgb.map((part) => {
    const share = part / 255;
    return share <= 0.04045 ? share / 12.92 : ((share + 0.055) / 1.055) ** 2.4;
  });
  return 0.2126 * red! + 0.7152 * green! + 0.0722 * blue!;
}

function contrast(one: Colour, other: Colour) {
  const [darker, lighter] = [luminance(one), luminance(other)].sort((a, b) => a - b);
  return (lighter! + 0.05) / (darker! + 0.05);
}

const stainedPaper = over(colour('paper-stain'), colour('paper'));

test.each(['text', 'text-muted', 'heading', 'accent', 'error'])('%s can be read on stained paper', (name) => {
  expect(contrast(colour(name), stainedPaper)).toBeGreaterThanOrEqual(4.5);
});

test.each(['text', 'text-muted', 'error'])('%s can be read on a message or field', (name) => {
  expect(contrast(colour(name), colour('surface'))).toBeGreaterThanOrEqual(4.5);
});

test.each([
  ['accent-text', 'accent'],
  ['initial', 'accent'],
])('%s can be read on %s', (name, background) => {
  expect(contrast(colour(name), colour(background))).toBeGreaterThanOrEqual(4.5);
});

test.each(['border', 'focus', 'success'])('the %s colour stands out from the paper', (name) => {
  expect(contrast(colour(name), stainedPaper)).toBeGreaterThanOrEqual(3);
});

test.each([
  ['text', 'vault-panel'],
  ['text-muted', 'vault-panel'],
  ['heading', 'vault-panel'],
  ['accent', 'vault-panel'],
  ['text', 'surface'],
  ['error', 'surface'],
  ['success', 'surface'],
  ['accent-text', 'accent'],
])('in the vaults, %s can be read on %s', (name, background) => {
  expect(contrast(colour(name, vaults), colour(background, vaults))).toBeGreaterThanOrEqual(4.5);
});
