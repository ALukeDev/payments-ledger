import { expect, test, type Page } from '@playwright/test';
import { lostReplyAccountName, mockUser } from '../src/mocks/handlers';
import { expectNoAccessibilityViolations } from './accessibility';

async function logIn(page: Page) {
  await page.goto('/login');
  await page.getByLabel('Email address').fill(mockUser.email);
  await page.getByLabel('Password').fill(mockUser.password);
  await page.getByRole('button', { name: 'Log in' }).click();
  await expect(page.getByText('£1,234.56')).toBeVisible();
}

test('see balances and open an account, using only the keyboard', async ({ page }) => {
  await logIn(page);
  await expectNoAccessibilityViolations(page);

  await page.getByRole('link', { name: 'Open an account' }).focus();
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { name: 'Open an account' })).toBeVisible();
  await expectNoAccessibilityViolations(page);

  await page.getByLabel('Account name').focus();
  await page.keyboard.type('Bills');
  await page.keyboard.press('Enter');

  await expect(page.getByText('Bills is open.')).toBeVisible();
  await expect(page.getByRole('listitem')).toHaveCount(3);
  await expectNoAccessibilityViolations(page);
});

test('a lost reply sends the user to check, not to try again', async ({ page }) => {
  await logIn(page);
  await page.getByRole('link', { name: 'Open an account' }).click();
  await page.getByLabel('Account name').fill(lostReplyAccountName);
  await page.getByRole('button', { name: 'Open account' }).click();

  await expect(page.getByRole('heading', { name: 'Your account may already be open' })).toBeFocused();
  await expectNoAccessibilityViolations(page);
  await page.getByRole('link', { name: 'Check your accounts' }).click();
  await expect(page.getByRole('listitem').filter({ hasText: lostReplyAccountName })).toBeVisible();
});

test('read the history of an account, using only the keyboard', async ({ page }) => {
  await logIn(page);
  await page.getByRole('link', { name: 'Current account' }).focus();
  await page.keyboard.press('Enter');

  await expect(page.getByRole('heading', { name: 'Current account' })).toBeVisible();
  await expect(page.getByRole('listitem')).toHaveCount(50);
  await expectNoAccessibilityViolations(page);

  await page.getByRole('button', { name: 'Show more' }).focus();
  await page.keyboard.press('Enter');
  await expect(page.getByRole('listitem')).toHaveCount(52);
  await expect(page.getByRole('listitem').nth(50)).toBeFocused();
  await expectNoAccessibilityViolations(page);
});

test('add test money, using only the keyboard', async ({ page }) => {
  await logIn(page);
  await page.getByRole('link', { name: 'Holiday fund' }).click();
  await page.getByRole('link', { name: 'Add test money' }).focus();
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { name: 'Add test money' })).toBeVisible();
  await expectNoAccessibilityViolations(page);

  await page.getByLabel('Amount').focus();
  await page.keyboard.type('100');
  await page.keyboard.press('Enter');

  await expect(page.getByText('£100.00 of test money added.')).toBeVisible();
  await expect(page.getByText('£150.00')).toBeVisible();
  await expectNoAccessibilityViolations(page);
});
