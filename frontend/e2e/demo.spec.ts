import { expect, test } from '@playwright/test';
import { mockPayee } from '../src/mocks/handlers';
import { expectNoAccessibilityViolations } from './accessibility';

test('try the demo and pay the made-up person without a password', async ({ page }) => {
  await page.clock.install();
  await page.addInitScript(() => localStorage.setItem('mock-demo', 'on'));
  await page.goto('/login');
  const start = page.getByRole('button', { name: 'Try the demo' });
  await expect(start).toBeVisible();
  await expectNoAccessibilityViolations(page);
  await start.focus();
  await page.keyboard.press('Enter');

  await expect(page.getByText('Logged in as Demo visitor')).toBeVisible();
  await page.getByRole('link', { name: 'Pay someone' }).click();
  await page.getByRole('button', { name: `Use ${mockPayee.name}'s details` }).click();
  await expectNoAccessibilityViolations(page);
  await page.getByLabel('From').selectOption({ index: 1 });
  await page.getByLabel('Amount').fill('5');
  await page.getByLabel('Amount').press('Enter');
  await expect(page.getByText('The name matches the account.')).toBeVisible();
  await page.clock.fastForward('06:00');
  await page.getByRole('button', { name: 'Send money' }).click();
  await expect(page.getByRole('heading', { name: 'Your money has moved' })).toBeFocused();
});
