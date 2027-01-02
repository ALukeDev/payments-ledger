export type Quality = 'full' | 'fewer-pixels' | 'no-shadows';

const framesToJudge = 30;
const slowFrame = 0.04;
const pause = 1;

const lower: Record<Quality, Quality> = {
  full: 'fewer-pixels',
  'fewer-pixels': 'no-shadows',
  'no-shadows': 'no-shadows',
};

export function createQualityJudge(start: Quality) {
  let quality = start;
  let frames = 0;
  let total = 0;
  return (elapsed: number): Quality => {
    if (elapsed > pause) {
      return quality;
    }
    frames += 1;
    total += elapsed;
    if (frames === framesToJudge) {
      if (total / frames > slowFrame) {
        quality = lower[quality];
      }
      frames = 0;
      total = 0;
    }
    return quality;
  };
}
