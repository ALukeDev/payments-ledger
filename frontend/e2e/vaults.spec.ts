import { expect, test } from '@playwright/test';
import { mockUser } from '../src/mocks/handlers';
import { expectNoAccessibilityViolations } from './accessibility';

for (const width of [1280, 320]) {
  test(`visit a vault using only the keyboard, ${width} pixels wide`, async ({ page }) => {
    await page.setViewportSize({ width, height: 800 });
    const errors: string[] = [];
    page.on('pageerror', (error) => errors.push(error.message));
    await page.goto('/login');
    await page.getByLabel('Email address').fill(mockUser.email);
    await page.getByLabel('Password').fill(mockUser.password);
    await page.getByRole('button', { name: 'Log in' }).click();
    await expect(page.getByText('£1,234.56')).toBeVisible();
    await page.evaluate(() => {
      history.pushState({}, '', '/vaults');
      dispatchEvent(new PopStateEvent('popstate', { state: {} }));
    });

    await expect(page.getByRole('heading', { name: 'Your vaults' })).toBeVisible();
    await expectNoAccessibilityViolations(page);
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width);
    await page.getByRole('link', { name: 'Current account £1,234.56' }).focus();
    await page.keyboard.press('Enter');

    await expect(page.getByRole('heading', { name: 'Current account' })).toBeFocused();
    await expect(page.getByText('£1,234.56')).toBeVisible();
    await expectNoAccessibilityViolations(page);
    await page.getByRole('link', { name: 'Open in the book' }).focus();
    await page.keyboard.press('Enter');
    await expect(page.getByRole('heading', { name: 'History' })).toBeVisible();
    expect(errors).toEqual([]);
  });
}
