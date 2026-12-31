import { expect, test } from '@playwright/test';
import { mockTokens, mockUser } from '../src/mocks/handlers';
import { expectNoAccessibilityViolations } from './accessibility';

const newPassword = 'a brand new passphrase';

test('request a reset link from the login page', async ({ page }) => {
  await page.goto('/login');
  await page.getByRole('link', { name: 'Forgot your password?' }).click();
  await expect(page.getByRole('heading', { name: 'Reset your password' })).toBeVisible();
  await expectNoAccessibilityViolations(page);

  await page.getByLabel('Email address').fill(mockUser.email);
  await page.getByRole('button', { name: 'Send link' }).click();

  await expect(page.getByRole('heading', { name: 'Check your email' })).toBeFocused();
  await expectNoAccessibilityViolations(page);
});

test('choose a new password from the emailed link and log in with it', async ({ page }) => {
  await page.goto(`/password-reset/complete#token=${mockTokens.valid}`);
  await expect(page.getByRole('heading', { name: 'Choose a new password' })).toBeVisible();
  await expect(page).toHaveURL(/\/password-reset\/complete$/);
  await expectNoAccessibilityViolations(page);

  await page.getByLabel('New password').fill(newPassword);
  await page.getByLabel('New password').press('Enter');
  await expect(page.getByRole('heading', { name: 'Your password has changed' })).toBeFocused();
  await expectNoAccessibilityViolations(page);

  await page.getByRole('link', { name: 'Log in' }).click();
  await page.getByLabel('Email address').fill(mockUser.email);
  await page.getByLabel('Password').fill(newPassword);
  await page.getByRole('button', { name: 'Log in' }).click();
  await expect(page.getByText('Logged in as Ada Lovelace')).toBeVisible();
});

test('a lost reply is explained without guessing', async ({ page }) => {
  await page.goto(`/password-reset/complete#token=${mockTokens.lostReply}`);
  await page.getByLabel('New password').fill(newPassword);
  await page.getByRole('button', { name: 'Change password' }).click();

  await expect(page.getByText(/may not have changed/)).toBeVisible();
  await page.getByRole('button', { name: 'Change password' }).click();

  await expect(page.getByRole('heading', { name: 'Your password may already have changed' })).toBeVisible();
  await expect(page.getByRole('link', { name: 'Request a new link' })).toBeVisible();
  await expectNoAccessibilityViolations(page);
});

test('the reset token is not kept in browser history', async ({ page }) => {
  await page.goto('/login');
  await page.goto(`/password-reset/complete#token=${mockTokens.valid}`);
  await expect(page).toHaveURL(/\/password-reset\/complete$/);

  await page.goBack();
  await expect(page).toHaveURL(/\/login$/);
});
