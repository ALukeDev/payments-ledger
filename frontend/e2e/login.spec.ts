import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page } from '@playwright/test';
import { mockUser } from '../src/mocks/handlers';

async function expectNoAccessibilityViolations(page: Page) {
  const results = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa', 'wcag22aa']).analyze();
  expect(results.violations).toEqual([]);
}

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
