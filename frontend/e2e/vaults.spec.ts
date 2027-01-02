import { expect as quickExpect, test, type Page } from '@playwright/test';
import { mockAccounts, mockUser } from '../src/mocks/handlers';
import { expectNoAccessibilityViolations } from './accessibility';

const expect = quickExpect.configure({ timeout: 30_000 });
test.describe.configure({ timeout: 180_000 });

async function openHall(page: Page) {
  await page.goto('/login');
  await page.getByLabel('Email address').fill(mockUser.email);
  await page.getByLabel('Password').fill(mockUser.password);
  await page.getByRole('button', { name: 'Log in' }).click();
  await expect(page.getByText('£1,234.56')).toBeVisible();
  await page.evaluate(() => {
    history.pushState({}, '', '/vaults');
    dispatchEvent(new PopStateEvent('popstate', { state: {} }));
  });
}

for (const width of [1280, 320]) {
  test(`visit a vault using only the keyboard, ${width} pixels wide`, async ({ page }) => {
    await page.setViewportSize({ width, height: 800 });
    const errors: string[] = [];
    page.on('pageerror', (error) => errors.push(error.message));
    await openHall(page);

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

test('money moved from a vault is confirmed in that vault', async ({ page }) => {
  await openHall(page);
  await page.getByRole('link', { name: 'Current account £1,234.56' }).click();
  await page.getByRole('link', { name: 'Move money' }).click();
  await expect(page.getByLabel('From', { exact: true })).toHaveValue(mockAccounts[0]!.id);
  await page.getByLabel('To', { exact: true }).selectOption({ index: 1 });
  await page.getByLabel('Amount').fill('25.50');
  await page.getByRole('button', { name: 'Continue' }).click();
  await page.getByRole('button', { name: 'Move money' }).click();

  await expect(page.getByText('£25.50 moved from Current account to Holiday fund.')).toBeFocused();
  await expect(page.getByText('£1,209.06')).toBeVisible();
  await expectNoAccessibilityViolations(page);
  await page.getByRole('link', { name: 'Back to the hall' }).click();
  await expect(page.getByRole('link', { name: 'Holiday fund £75.50' })).toBeVisible();
});
