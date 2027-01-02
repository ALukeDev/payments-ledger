import { expect, test, type Browser, type Page } from '@playwright/test';

const mailpit = process.env.MAILPIT ?? 'http://localhost:8025';

async function emailTo(address: string, subject: string): Promise<string> {
  let text = '';
  await expect(async () => {
    const query = encodeURIComponent(`to:"${address}" subject:"${subject}"`);
    const { messages } = await (await fetch(`${mailpit}/api/v1/search?query=${query}`)).json();
    expect(messages).toHaveLength(1);
    text = (await (await fetch(`${mailpit}/api/v1/message/${messages[0].ID}`)).json()).Text;
  }).toPass({ timeout: 30_000 });
  return text;
}

async function signUp(browser: Browser, name: string) {
  const email = `${name.toLowerCase()}-${crypto.randomUUID()}@example.com`;
  const password = `seven quiet otters ${crypto.randomUUID()}`;
  const page = await (await browser.newContext()).newPage();
  const problems: string[] = [];
  page.on('pageerror', (error) => problems.push(error.message));
  page.on('console', (message) => {
    if (message.text().includes('Content Security Policy')) {
      problems.push(message.text());
    }
  });

  await page.goto('/register');
  await page.getByLabel('Email address').fill(email);
  await page.getByRole('button', { name: 'Send link' }).click();
  await expect(page.getByRole('heading', { name: 'Check your email' })).toBeVisible();
  const link = (await emailTo(email, 'Finish creating your account')).match(/http\S+/)![0];
  const finish = await page.context().newPage();
  await finish.goto(link);
  await finish.getByLabel('Your name').fill(name);
  await finish.getByLabel('Choose a password').fill(password);
  await finish.getByRole('button', { name: 'Create account' }).click();
  await expect(finish.getByRole('heading', { name: 'Your account is ready' })).toBeVisible();
  await finish.close();

  await page.goto('/login');
  await page.getByLabel('Email address').fill(email);
  await page.getByLabel('Password').fill(password);
  await page.getByRole('button', { name: 'Log in' }).click();
  await page.getByRole('link', { name: 'Open an account' }).click();
  await page.getByLabel('Account name').fill('Everyday');
  await page.getByRole('button', { name: 'Open account' }).click();
  await page.getByRole('link', { name: 'Everyday' }).click();
  return { page, email, problems };
}

async function accountNumber(page: Page): Promise<string> {
  const numbers = await page.getByText(/account number \d{8}/).textContent();
  return numbers!.match(/\d{8}/)![0];
}

test('two people sign up, one pays the other, and the payment is emailed', async ({ browser }) => {
  const grace = await signUp(browser, 'Grace');
  const number = await accountNumber(grace.page);
  const { page, problems } = await signUp(browser, 'Ada');

  await page.getByRole('link', { name: 'Add test money' }).click();
  await page.getByLabel('Amount').fill('100');
  await page.getByRole('button', { name: 'Add money' }).click();
  await expect(page.getByText('£100.00 of test money added.')).toBeVisible();

  await page.getByRole('link', { name: 'Pay someone' }).click();
  await page.getByLabel('From').selectOption({ index: 1 });
  await page.getByLabel('Their name').fill('Grace');
  await page.getByLabel('Sort code').fill('99-99-99');
  await page.getByLabel('Account number').fill(number);
  await page.getByLabel('Amount').fill('25.50');
  await page.getByRole('button', { name: 'Continue' }).click();
  await expect(page.getByText('The name matches the account.')).toBeVisible();
  await page.getByRole('button', { name: 'Send money' }).click();
  await expect(page.getByRole('heading', { name: 'Your money has moved' })).toBeVisible();

  expect(await emailTo(grace.email, 'You received a payment')).toContain('£25.50');
  await grace.page.reload();
  await expect(grace.page.getByText('+£25.50')).toBeVisible();

  await page.getByRole('link', { name: 'Back to your accounts' }).click();
  await page.getByRole('link', { name: 'See your vaults in 3D' }).click();
  await expect(page.getByRole('heading', { name: 'Your vaults' })).toBeVisible();
  await expect(page.locator('canvas')).toBeVisible();
  expect([...problems, ...grace.problems]).toEqual([]);
});

test('endpoints for other services cannot be reached through the site', async ({ request }) => {
  const path = '/api/internal/accounts/0190f7a2-6c1e-7b3c-9a4d-1f2e3d4c5b6a/contact';
  const response = await request.get(path, { headers: { Authorization: 'Bearer local-notifications-token' } });

  expect(response.status()).toBe(404);
  expect(await response.text()).toBe('');
});

test('files are cached for good and pages are not', async ({ request }) => {
  const page = await request.get('/accounts/any');
  expect(page.headers()['cache-control']).toBe('no-cache');
  const script = (await page.text()).match(/\/assets\/[^"]+\.js/)![0];

  expect((await request.get(script)).headers()['cache-control']).toContain('immutable');
  expect((await request.get('/assets/missing.js')).status()).toBe(404);
});
