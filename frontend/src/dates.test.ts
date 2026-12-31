import { formatDateTime } from './dates';

test("a time is shown in the user's time zone", () => {
  expect(formatDateTime('2026-07-01T23:30:00Z', 'en-GB', 'UTC')).toBe('1 Jul 2026, 23:30');
  expect(formatDateTime('2026-07-01T23:30:00Z', 'en-GB', 'Europe/London')).toBe('2 Jul 2026, 00:30');
});
