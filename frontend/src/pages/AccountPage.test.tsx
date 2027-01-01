import { focusManager } from '@tanstack/react-query';
import { act, screen, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { createHandlers, mockAccounts, mockEntries } from '../mocks/handlers';
import { renderAt } from '../test/render';
import { server } from '../test/setup';

const accountId = mockAccounts[0]!.id;
const emptyAccountId = mockAccounts[1]!.id;
const entriesUrl = `/api/accounts/${accountId}/entries`;

beforeEach(() => server.use(...createHandlers({ loggedIn: true })));
afterEach(() => focusManager.setFocused(undefined));

function returnToTab() {
  act(() => {
    focusManager.setFocused(false);
    focusManager.setFocused(true);
  });
}

function failOlderPages() {
  server.use(
    http.get(entriesUrl, ({ request }) =>
      new URL(request.url).searchParams.has('before') ? HttpResponse.error() : undefined,
    ),
  );
}

test('is reached from the list and shows the balance and history', async () => {
  const { user } = renderAt('/');
  await user.click(await screen.findByRole('link', { name: 'Current account' }));

  expect(await screen.findByRole('heading', { name: 'Current account' })).toBeVisible();
  expect(screen.getByText('£1,234.56')).toBeVisible();
  const [sent, received, deposit] = await screen.findAllByRole('listitem');
  expect(within(sent!).getByText('Payment sent')).toBeVisible();
  expect(within(sent!).getByText('-£25.50')).toBeVisible();
  expect(within(received!).getByText('Payment received')).toBeVisible();
  expect(within(received!).getByText('+£10.00')).toBeVisible();
  expect(within(deposit!).getByText('Test deposit')).toBeVisible();
  expect(sent).toHaveAttribute('data-direction', 'out');
  expect(received).toHaveAttribute('data-direction', 'in');
});

test('shows older entries once each and moves focus to the first of them', async () => {
  const { user } = renderAt(`/accounts/${accountId}`);
  expect(await screen.findAllByRole('listitem')).toHaveLength(50);

  await user.click(screen.getByRole('button', { name: 'Show more' }));

  expect(await screen.findByText('+£1,201.06')).toBeVisible();
  const items = screen.getAllByRole('listitem');
  expect(items).toHaveLength(mockEntries.length);
  expect(items[50]).toHaveFocus();
  expect(screen.queryByRole('button', { name: 'Show more' })).not.toBeInTheDocument();
});

test('a failure to load older entries keeps the ones on screen', async () => {
  failOlderPages();
  const { user } = renderAt(`/accounts/${accountId}`);
  await user.click(await screen.findByRole('button', { name: 'Show more' }));

  expect(await screen.findByText(/couldn't load older entries/)).toBeVisible();
  expect(screen.getAllByRole('listitem')).toHaveLength(50);
  expect(screen.queryByText(/may be out of date/)).not.toBeInTheDocument();
  expect(screen.getByRole('button', { name: 'Show more' })).toHaveFocus();
});

test('an account with no history says so', async () => {
  renderAt(`/accounts/${emptyAccountId}`);
  expect(await screen.findByText('No money has moved in or out yet.')).toBeVisible();
});

test('a failed load is not shown as having no history', async () => {
  let reachable = false;
  server.use(http.get(entriesUrl, () => (reachable ? undefined : new HttpResponse(null, { status: 503 }))));
  const { user } = renderAt(`/accounts/${accountId}`);

  expect(await screen.findByText(/couldn't load this account/)).toBeVisible();
  expect(screen.queryByText('No money has moved in or out yet.')).not.toBeInTheDocument();

  reachable = true;
  await user.click(screen.getByRole('button', { name: 'Try again' }));
  expect(await screen.findByText('Payment sent')).toBeVisible();
});

test('a failed refresh keeps the history and says it may be out of date', async () => {
  renderAt(`/accounts/${accountId}`);
  await screen.findByText('Payment sent');
  server.use(http.get(entriesUrl, () => HttpResponse.error()));

  returnToTab();

  expect(await screen.findByText(/may be out of date/)).toBeVisible();
  expect(screen.getByText('Payment sent')).toBeVisible();
});

test.each([
  ['an account that is missing or belongs to someone else', '0190f7a2-6c1e-7b3c-9a4d-999999999999'],
  ['an address that is not an account', 'nonsense'],
])('%s is not found', async (_, id) => {
  renderAt(`/accounts/${id}`);
  expect(await screen.findByRole('heading', { name: "We couldn't find this account" })).toHaveFocus();
});

test('a kind of entry added after this page was loaded is still listed', async () => {
  server.use(
    http.get(entriesUrl, () =>
      HttpResponse.json({ entries: [{ ...mockEntries[0], type: 'cheque' }], nextBefore: null }),
    ),
  );
  renderAt(`/accounts/${accountId}`);

  expect(await screen.findByText('Other')).toBeVisible();
  expect(screen.getByText('-£25.50')).toBeVisible();
});
