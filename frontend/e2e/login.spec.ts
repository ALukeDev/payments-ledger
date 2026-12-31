import { expect, test } from '@playwright/test';
import { mockUser } from '../src/mocks/handlers';
import { expectNoAccessibilityViolations } from './accessibility';

test('log in, log out, and the account can no longer be seen', async ({ page }) => {
  await page.goto('/');
  await expect(page).toHaveURL(/\/login$/);
  await expectNoAccessibilityViolations(page);

  await page.getByLabel('Email address').fill(mockUser.email);
  await page.getByLabel('Password').fill(mockUser.password);
  await page.getByRole('button', { name: 'Log in' }).click();

  await expect(page.getByText('Logged in as Ada Lovelace')).toBeVisible();
  await expectNoAccessibilityViolations(page);

  await page.getByRole('button', { name: 'Log out', exact: true }).click();
  await expect(page.getByText("You've logged out.")).toBeVisible();

  await page.goBack();
  await expect(page).toHaveURL(/\/login$/);
  await expect(page.getByText('Logged in as Ada Lovelace')).toBeHidden();
});
