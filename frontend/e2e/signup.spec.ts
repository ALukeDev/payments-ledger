import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page } from '@playwright/test';
import { mockTokens } from '../src/mocks/handlers';

async function expectNoAccessibilityViolations(page: Page) {
  const results = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa', 'wcag22aa']).analyze();
  expect(results.violations).toEqual([]);
}

test('request a sign-up link', async ({ page }) => {
  await page.goto('/register');
  await expectNoAccessibilityViolations(page);

  await page.getByLabel('Email address').fill('ada@example.com');
  await page.getByRole('button', { name: 'Send link' }).click();

  await expect(page.getByRole('heading', { name: 'Check your email' })).toBeVisible();
  await expectNoAccessibilityViolations(page);
});

test('finish creating an account from the emailed link, using only the keyboard', async ({ page }) => {
  await page.goto(`/register/complete#token=${mockTokens.valid}`);
  await expect(page.getByRole('heading', { name: 'Finish creating your account' })).toBeVisible();
  await expect(page).toHaveURL(/\/register\/complete$/);
  await expectNoAccessibilityViolations(page);

  await page.keyboard.press('Tab');
  await expect(page.getByLabel('Your name')).toBeFocused();
  await page.keyboard.type('Ada Lovelace');
  await page.keyboard.press('Tab');
  await page.keyboard.type('correct horse battery staple');
  await page.keyboard.press('Enter');

  await expect(page.getByRole('heading', { name: 'Your account is ready' })).toBeFocused();
  await expectNoAccessibilityViolations(page);
});

test('a lost reply is retried safely', async ({ page }) => {
  await page.goto(`/register/complete#token=${mockTokens.lostReply}`);
  await page.getByLabel('Your name').fill('Ada Lovelace');
  await page.getByLabel('Choose a password').fill('correct horse battery staple');
  await page.getByRole('button', { name: 'Create account' }).click();

  await expect(page.getByText(/may not have been created/)).toBeVisible();
  await page.getByRole('button', { name: 'Create account' }).click();

  await expect(page.getByRole('heading', { name: 'Your account may already be set up' })).toBeVisible();
  await expect(page.getByRole('link', { name: 'Log in' })).toBeVisible();
});

test('the token is not kept in browser history', async ({ page }) => {
  await page.goto('/register');
  await page.goto(`/register/complete#token=${mockTokens.valid}`);
  await expect(page).toHaveURL(/\/register\/complete$/);

  await page.goBack();
  await expect(page).toHaveURL(/\/register$/);
});
