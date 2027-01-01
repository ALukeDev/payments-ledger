import { expect, test, type Page } from '@playwright/test';
import { mockUser } from '../src/mocks/handlers';
import { expectNoAccessibilityViolations } from './accessibility';

async function openAccount(page: Page, width: number) {
  await page.setViewportSize({ width, height: 800 });
  await page.goto('/login');
  await page.getByLabel('Email address').fill(mockUser.email);
  await page.getByLabel('Password').fill(mockUser.password);
  await page.getByRole('button', { name: 'Log in' }).click();
  await page.getByRole('link', { name: 'Current account' }).click();
  await expect(page.getByRole('listitem')).toHaveCount(50);
}

async function rightEdge(page: Page, text: string) {
  const box = await page.getByText(text, { exact: true }).first().boundingBox();
  return Math.round(box!.x + box!.width);
}

test('a wide screen shows money out and money in under their own headings', async ({ page }) => {
  await openAccount(page, 1280);

  expect(await rightEdge(page, '-£25.50')).toBe(await rightEdge(page, 'Paid out'));
  expect(await rightEdge(page, '+£10.00')).toBe(await rightEdge(page, 'Paid in'));
  expect(await rightEdge(page, 'Paid out')).toBeLessThan(await rightEdge(page, 'Paid in'));
});

test('a narrow screen shows a list that fits', async ({ page }) => {
  await openAccount(page, 320);

  await expect(page.getByText('Paid out', { exact: true })).toBeHidden();
  expect(await rightEdge(page, '-£25.50')).toBe(await rightEdge(page, '+£10.00'));
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(320);
  await expectNoAccessibilityViolations(page);
});

test('the lettering comes from this site', async ({ page }) => {
  const hosts = new Set<string>();
  page.on('request', (request) => {
    if (request.resourceType() === 'font') {
      hosts.add(new URL(request.url()).host);
    }
  });
  await page.goto('/login');
  const site = new URL(page.url()).host;
  await expect.poll(() => page.evaluate(() => [...document.fonts].filter((font) => font.status === 'loaded').length)).toBe(2);
  expect([...hosts]).toEqual([site]);
});
