import { act, screen, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { createHandlers, lostReplyAmount, mockAccounts, mockOtherAccountId } from '../mocks/handlers';
import { renderAt } from '../test/render';
import { server } from '../test/setup';

const accountId = mockAccounts[1]!.id;
const depositsUrl = `/api/accounts/${accountId}/test-deposits`;

beforeEach(() => server.use(...createHandlers({ loggedIn: true })));

async function addMoney(amount: string) {
  const page = renderAt(`/accounts/${accountId}`);
  await page.user.click(await screen.findByRole('link', { name: 'Add test money' }));
  await page.user.type(await screen.findByLabelText('Amount'), amount);
  await page.user.click(screen.getByRole('button', { name: 'Add money' }));
  return page;
}

test('adds money and shows the new balance and history', async () => {
  await addMoney('1,000.50');

  expect(await screen.findByText('£1,000.50 of test money added.')).toBeVisible();
  expect(await screen.findByText('£1,050.50')).toBeVisible();
  const entry = await screen.findByRole('listitem');
  expect(within(entry).getByText('Test deposit')).toBeVisible();
  expect(within(entry).getByText('+£1,000.50')).toBeVisible();
});

test.each([
  ['ten', /^Enter an amount in pounds/],
  ['0', /at least £0.01/],
  ['10000.01', 'The most you can add at once is £10,000.'],
])('%s is refused without asking the bank', async (amount, message) => {
  let requests = 0;
  server.use(
    http.post(depositsUrl, () => {
      requests += 1;
    }),
  );
  await addMoney(amount);

  expect(await screen.findByText(message)).toBeVisible();
  expect(screen.getByLabelText('Amount')).toHaveFocus();
  expect(requests).toBe(0);
});

test('the largest amount is accepted', async () => {
  await addMoney('10000');
  expect(await screen.findByText('£10,000.00 of test money added.')).toBeVisible();
});

test.each([
  ['a lost reply', () => HttpResponse.error()],
  ['a server error', () => new HttpResponse(null, { status: 503 })],
])('%s does not offer to add the money again', async (_, reply) => {
  server.use(http.post(depositsUrl, reply));
  await addMoney('25');

  expect(await screen.findByRole('heading', { name: 'The money may already have been added' })).toHaveFocus();
  expect(screen.queryByRole('button', { name: 'Add money' })).not.toBeInTheDocument();
});

test('money added with a lost reply is found by checking', async () => {
  const { user } = await addMoney(String(lostReplyAmount / 100));
  await user.click(await screen.findByRole('link', { name: 'Check the history' }));

  expect(await screen.findByText('£63.13')).toBeVisible();
  expect(screen.queryByText(/test money added/)).not.toBeInTheDocument();
});

test('never shows the old balance as if the money were included', async () => {
  server.use(
    http.post(depositsUrl, () => {
      server.use(http.get(`/api/accounts/${accountId}`, () => HttpResponse.error()));
    }),
  );
  await addMoney('25');

  expect(await screen.findByText(/couldn't load this account/)).toBeVisible();
  expect(screen.queryByText('£50.00')).not.toBeInTheDocument();
});

test('the message is not shown to the next person on the device', async () => {
  const { router } = renderAt('/');
  await screen.findByText('£50.00');
  await act(() => router.navigate(`/accounts/${accountId}`, { state: { added: 2500, userId: 'someone-else' } }));

  expect(await screen.findByText('£50.00')).toBeVisible();
  expect(screen.queryByText(/test money added/)).not.toBeInTheDocument();
});

test('says when test money is turned off', async () => {
  server.use(http.post(depositsUrl, () => HttpResponse.json({ status: 404 }, { status: 404 })));
  await addMoney('25');
  expect(await screen.findByText("Test money isn't available on this site.")).toBeVisible();
});

test("someone else's account is reported as not found", async () => {
  renderAt(`/accounts/${mockOtherAccountId}/add-test-money`);
  expect(await screen.findByRole('heading', { name: "We couldn't find this account" })).toBeVisible();
});

test('a session that has ended leads to the login page', async () => {
  server.use(http.post(depositsUrl, () => new HttpResponse(null, { status: 401 })));
  await addMoney('25');
  expect(await screen.findByRole('heading', { name: 'Log in' })).toBeVisible();
});

test('the button cannot be pressed twice while waiting', async () => {
  let release: () => void = () => {};
  server.use(
    http.post(depositsUrl, async () => {
      await new Promise<void>((resolve) => (release = resolve));
      return new HttpResponse(null, { status: 503 });
    }),
  );
  await addMoney('25');

  expect(await screen.findByRole('button', { name: 'Adding money…' })).toBeDisabled();
  release();
  await screen.findByRole('heading', { name: 'The money may already have been added' });
});
