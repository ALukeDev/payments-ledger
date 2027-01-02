import { createQualityJudge } from './quality';

const frames = (judge: (elapsed: number) => string, count: number, elapsed: number) =>
  Array.from({ length: count }, () => judge(elapsed)).at(-1);

test('smooth drawing keeps full quality', () => {
  expect(frames(createQualityJudge('full'), 300, 1 / 60)).toBe('full');
});

test('slow drawing lowers quality one step at a time, then stays at the lowest', () => {
  const judge = createQualityJudge('full');
  expect(frames(judge, 29, 0.1)).toBe('full');
  expect(frames(judge, 1, 0.1)).toBe('fewer-pixels');
  expect(frames(judge, 30, 0.1)).toBe('no-shadows');
  expect(frames(judge, 300, 0.1)).toBe('no-shadows');
});

test('time spent not drawing is not slowness', () => {
  const judge = createQualityJudge('full');
  for (let visit = 0; visit < 50; visit++) {
    expect(judge(60)).toBe('full');
    expect(frames(judge, 10, 1 / 60)).toBe('full');
  }
});
