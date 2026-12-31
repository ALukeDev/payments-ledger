import { expect, test, type Page } from '@playwright/test';
import { mockPayee, mockUser } from '../src/mocks/handlers';
import { expectNoAccessibilityViolations } from './accessibility';

async function fillIn(page: Page, name: string) {
  await page.goto('/login');
  await page.getByLabel('Email address').fill(mockUser.email);
  await page.getByLabel('Password').fill(mockUser.password);
  await page.getByRole('button', { name: 'Log in' }).click();
  await page.getByRole('link', { name: 'Pay someone' }).click();
  await page.getByLabel('From').selectOption({ index: 1 });
  await page.getByLabel('Their name').fill(name);
  await page.getByLabel('Sort code').fill('99-99-99');
  await page.getByLabel('Account number').fill(mockPayee.accountNumber);
  await page.getByLabel('Amount').fill('25.50');
}

test('pay someone new, entering the password again', async ({ page }) => {
  await page.clock.install();
  await fillIn(page, mockPayee.name);
  await expectNoAccessibilityViolations(page);
  await page.getByLabel('Amount').press('Enter');

  await expect(page.getByRole('heading', { name: 'Check the details' })).toBeFocused();
  await expect(page.getByText('The name matches the account.')).toBeVisible();
  await expectNoAccessibilityViolations(page);
  await page.clock.fastForward('06:00');
  await page.getByRole('button', { name: 'Send money' }).focus();
  await page.keyboard.press('Enter');

  await expect(page.getByRole('heading', { name: 'Enter your password again' })).toBeFocused();
  await expectNoAccessibilityViolations(page);
  await page.getByLabel('Password').fill(mockUser.password);
  await page.getByLabel('Password').press('Enter');
  await expect(page.getByRole('heading', { name: 'Your money has moved' })).toBeFocused();
  await page.getByRole('link', { name: 'Back to your accounts' }).click();
  await expect(page.getByText('£1,209.06')).toBeVisible();
});

test('a name that does not match is a warning', async ({ page }) => {
  await fillIn(page, 'Someone Else');
  await page.getByRole('button', { name: 'Continue' }).click();

  await expect(page.getByText('Someone Else is not the name on this account.')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Send anyway' })).toHaveClass('secondary');
  await expect(page.getByRole('button', { name: 'Change' })).not.toHaveClass('secondary');
  await expectNoAccessibilityViolations(page);
  await page.getByRole('button', { name: 'Send anyway' }).click();
  await expect(page.getByRole('heading', { name: 'Your money has moved' })).toBeVisible();
});
