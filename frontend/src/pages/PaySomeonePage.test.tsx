import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { problem } from '../mocks/contract';
import { createHandlers, mockAccounts, mockOtherAccountId, mockPayee } from '../mocks/handlers';
import { shownDetails } from '../test/details';
import { renderAt } from '../test/render';
import { server } from '../test/setup';

beforeEach(() => sessionStorage.clear());
afterEach(() => sessionStorage.clear());

type Details = { name?: string; sortCode?: string; accountNumber?: string; amount?: string };

function record(...overrides: Parameters<typeof server.use>) {
  const requests: { checks: unknown[]; payments: unknown[] } = { checks: [], payments: [] };
  server.use(
    http.post('/api/payees/check', async ({ request }) => void requests.checks.push(await request.clone().json())),
    http.post('/api/transfers', async ({ request }) => void requests.payments.push(await request.clone().json())),
    ...overrides,
    ...createHandlers({ loggedIn: true }),
  );
  return requests;
}

async function fillIn({ name = mockPayee.name, sortCode = '99-99-99', accountNumber = mockPayee.accountNumber, amount = '25.50' }: Details = {}) {
  const page = renderAt('/');
  await page.user.click(await screen.findByRole('link', { name: 'Pay someone' }));
  await page.user.selectOptions(await screen.findByLabelText('From'), mockAccounts[0]!.id);
  await page.user.type(screen.getByLabelText('Their name'), name);
  await page.user.type(screen.getByLabelText('Sort code'), sortCode);
  await page.user.type(screen.getByLabelText('Account number'), accountNumber);
  await page.user.type(screen.getByLabelText('Amount'), amount);
  await page.user.click(screen.getByRole('button', { name: 'Continue' }));
  return page;
}

test('pays someone whose name matches', async () => {
  const requests = record();
  const { user } = await fillIn({ name: ' Grace Hopper ' });

  expect(await screen.findByRole('heading', { name: 'Check the details' })).toHaveFocus();
  expect(screen.getByText('The name matches the account.')).toBeVisible();
  expect(shownDetails()).toEqual({
    Amount: '£25.50',
    From: 'Current account',
    To: 'Grace Hopper',
    'Sort code': '99-99-99',
    'Account number': '12345678',
  });
  expect(requests).toEqual({ checks: [mockPayee], payments: [] });

  await user.click(screen.getByRole('button', { name: 'Send money' }));
  expect(await screen.findByText('£25.50 moved from Current account to Grace Hopper.')).toBeVisible();
  expect(requests.payments).toEqual([
    {
      fromAccountId: mockAccounts[0]!.id,
      toAccountId: mockOtherAccountId,
      amount: 2550,
      currency: 'GBP',
      payeeName: 'Grace Hopper',
    },
  ]);

  await user.click(screen.getByRole('link', { name: 'Back to your accounts' }));
  await user.click(await screen.findByRole('link', { name: 'Current account' }));
  expect(await screen.findByText('Payment to Grace Hopper')).toBeVisible();
});

test('warns when the name does not match, and keeps the details to correct', async () => {
  const requests = record();
  const { user } = await fillIn({ name: 'Greta' });

  expect(await screen.findByText(/^Greta is not the name on this account\./)).toBeVisible();
  expect(screen.queryByText(/Grace/)).not.toBeInTheDocument();
  expect(screen.queryByRole('button', { name: 'Send money' })).not.toBeInTheDocument();
  expect(screen.getByRole('button', { name: 'Change' }).nextElementSibling).toBe(
    screen.getByRole('button', { name: 'Send anyway' }),
  );

  await user.click(screen.getByRole('button', { name: 'Change' }));
  expect(await screen.findByLabelText('Their name')).toHaveValue('Greta');
  expect(requests.payments).toHaveLength(0);
});

test.each([
  ['sort code', { sortCode: '99-99' }, 'Sort code', 'Enter a sort code with 6 digits.'],
  ['account number', { accountNumber: '123' }, 'Account number', 'Enter an account number with 8 digits.'],
  ['amount', { amount: '1.234' }, 'Amount', 'Enter an amount in pounds, such as 25 or 25.50.'],
  [
    'account of their own',
    { accountNumber: mockAccounts[1]!.accountNumber },
    'Account number',
    'This is one of your own accounts. Go back to your accounts to move money between them.',
  ],
])('explains a wrong %s without asking the service', async (_, details, label, message) => {
  const requests = record();
  await fillIn(details);

  expect(await screen.findByText(message)).toBeVisible();
  expect(screen.getByLabelText(label)).toHaveFocus();
  expect(screen.getByLabelText(label)).toBeInvalid();
  expect(requests.checks).toHaveLength(0);
});

test('explains that no account has these numbers', async () => {
  record();
  await fillIn({ accountNumber: '87654321' });

  expect(await screen.findByText(/^We couldn't find an account/)).toBeVisible();
  expect(screen.getByLabelText('Account number')).toHaveFocus();
});

test.each([
  ['too many checks', () => problem(429, 'too_many_attempts'), /^Too many attempts/],
  ['a lost reply', () => HttpResponse.error(), /Nothing has been sent/],
  ['a server error', () => new HttpResponse(null, { status: 503 }), /Nothing has been sent/],
  [
    'a reply cut short',
    () => new HttpResponse('{"accountId":', { headers: { 'Content-Type': 'application/json' } }),
    /Nothing has been sent/,
  ],
])('explains %s and lets the user try again', async (_, reply, message) => {
  record(http.post('/api/payees/check', reply, { once: true }));
  const { user } = await fillIn();

  expect(await screen.findByText(message)).toBeVisible();
  await user.click(screen.getByRole('button', { name: 'Continue' }));
  expect(await screen.findByText('The name matches the account.')).toBeVisible();
});

test('a session that has ended leads to the login page', async () => {
  record(http.post('/api/payees/check', () => new HttpResponse(null, { status: 401 })));
  await fillIn();

  expect(await screen.findByRole('heading', { name: 'Log in' })).toBeVisible();
});

test('a payment without an answer is picked up on this page again', async () => {
  record(http.post('/api/transfers', () => HttpResponse.error()));
  const { user, router } = await fillIn();
  await user.click(await screen.findByRole('button', { name: 'Send money' }));
  await vi.waitFor(() => expect(sessionStorage).toHaveLength(1));

  await router.navigate('/');
  await user.click(await screen.findByRole('link', { name: 'Check it now' }));
  await vi.waitFor(() => expect(router.state.location.pathname).toBe('/pay-someone'));
});

test('an account is needed first', async () => {
  server.use(...createHandlers({ loggedIn: true, accounts: [] }));
  renderAt('/pay-someone');

  expect(await screen.findByText('You need an account before you can pay someone.')).toBeVisible();
});

test("an account's page shows the numbers to give to someone", async () => {
  server.use(...createHandlers({ loggedIn: true }));
  renderAt(`/accounts/${mockAccounts[0]!.id}`);

  expect(await screen.findByText('Sort code 99-99-99, account number 00000001')).toBeVisible();
});
