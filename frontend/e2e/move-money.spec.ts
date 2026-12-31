import { expect, test, type Page } from '@playwright/test';
import { lostReplyAmount, mockAccounts, mockOtherAccountId, mockUser } from '../src/mocks/handlers';
import { expectNoAccessibilityViolations } from './accessibility';

async function fillIn(page: Page, amount: string) {
  await page.goto('/login');
  await page.getByLabel('Email address').fill(mockUser.email);
  await page.getByLabel('Password').fill(mockUser.password);
  await page.getByRole('button', { name: 'Log in' }).click();
  await page.getByRole('link', { name: 'Move money' }).click();
  await page.getByLabel('From').selectOption({ index: 1 });
  await page.getByLabel('To', { exact: true }).selectOption({ index: 1 });
  await page.getByLabel('Amount').fill(amount);
}

test('move money between two accounts', async ({ page }) => {
  await fillIn(page, '25.50');
  await expectNoAccessibilityViolations(page);
  await page.getByLabel('Amount').press('Enter');

  await expect(page.getByRole('heading', { name: 'Check the details' })).toBeFocused();
  await expectNoAccessibilityViolations(page);
  await page.getByRole('button', { name: 'Move money' }).focus();
  await page.keyboard.press('Enter');

  await expect(page.getByRole('heading', { name: 'Your money has moved' })).toBeFocused();
  await expectNoAccessibilityViolations(page);
  await page.getByRole('link', { name: 'Back to your accounts' }).click();
  await expect(page.getByText('£1,209.06')).toBeVisible();
  await expect(page.getByText('£75.50')).toBeVisible();
});

test('a payment whose reply was lost moves money once', async ({ page }) => {
  await fillIn(page, String(lostReplyAmount / 100));
  await page.getByRole('button', { name: 'Continue' }).click();
  await page.getByRole('button', { name: 'Move money' }).click();

  await expect(page.getByRole('heading', { name: 'Checking your payment' })).toBeVisible();
  await expectNoAccessibilityViolations(page);
  await expect(page.getByRole('heading', { name: 'Your money has moved' })).toBeVisible();
  await page.getByRole('link', { name: 'Back to your accounts' }).click();
  await expect(page.getByText('£1,221.43')).toBeVisible();
});

test('enter the password again to pay someone new', async ({ page }) => {
  await page.clock.install();
  await fillIn(page, '1');
  await page.evaluate(
    (payment) => sessionStorage.setItem('pendingPayment', JSON.stringify({ ...payment, createdAt: Date.now() })),
    {
      body: { fromAccountId: mockAccounts[0]!.id, toAccountId: mockOtherAccountId, amount: 2550, currency: 'GBP' },
      fromName: 'Current account',
      toName: 'Grace',
      userId: mockUser.id,
      key: 'saved-key',
    },
  );
  await page.clock.fastForward('06:00');
  await page.getByRole('link', { name: 'Back to your accounts' }).click();
  await page.getByRole('link', { name: 'Check it now' }).click();

  await expect(page.getByRole('heading', { name: 'Enter your password again' })).toBeFocused();
  await expectNoAccessibilityViolations(page);
  await page.getByLabel('Password').fill(mockUser.password);
  await page.getByLabel('Password').press('Enter');
  await expect(page.getByRole('heading', { name: 'Your money has moved' })).toBeFocused();
});
