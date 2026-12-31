import { act, screen, within } from '@testing-library/react';
import { focusManager } from '@tanstack/react-query';
import { http, HttpResponse } from 'msw';
import { createHandlers, mockUser } from '../mocks/handlers';
import { renderAt } from '../test/render';
import { server } from '../test/setup';

afterEach(() => focusManager.setFocused(undefined));

function returnToTab() {
  act(() => {
    focusManager.setFocused(false);
    focusManager.setFocused(true);
  });
}

test('lists each account with its name and balance', async () => {
  server.use(...createHandlers({ loggedIn: true }));
  renderAt('/');

  const [current, holiday] = await screen.findAllByRole('listitem');
  expect(within(current!).getByText('Current account')).toBeVisible();
  expect(within(current!).getByText('£1,234.56')).toBeVisible();
  expect(within(holiday!).getByText('Holiday fund')).toBeVisible();
  expect(within(holiday!).getByText('£50.00')).toBeVisible();
});

test('someone with no accounts can open one', async () => {
  server.use(...createHandlers({ loggedIn: true, accounts: [] }));
  renderAt('/');

  expect(await screen.findByText("You don't have any accounts yet.")).toBeVisible();
  expect(screen.getByRole('link', { name: 'Open an account' })).toHaveAttribute('href', '/accounts/new');
});

test('a failed load is not shown as having no accounts', async () => {
  let reachable = false;
  server.use(
    http.get('/api/accounts', () => (reachable ? undefined : new HttpResponse(null, { status: 503 }))),
    ...createHandlers({ loggedIn: true }),
  );
  const { user } = renderAt('/');

  expect(await screen.findByText(/couldn't load your accounts/)).toBeVisible();
  expect(screen.queryByText("You don't have any accounts yet.")).not.toBeInTheDocument();

  reachable = true;
  await user.click(screen.getByRole('button', { name: 'Try again' }));
  expect(await screen.findByText('£1,234.56')).toBeVisible();
  expect(screen.queryByText(/couldn't load your accounts/)).not.toBeInTheDocument();
});

test('returning to the tab refreshes the balances', async () => {
  server.use(...createHandlers({ loggedIn: true }));
  renderAt('/');
  await screen.findByText('£50.00');
  server.use(...createHandlers({ loggedIn: true, accounts: [] }));

  returnToTab();

  expect(await screen.findByText("You don't have any accounts yet.")).toBeVisible();
});

test('a failed refresh keeps the balances and says they may be out of date', async () => {
  server.use(...createHandlers({ loggedIn: true }));
  renderAt('/');
  await screen.findByText('£50.00');
  server.use(http.get('/api/accounts', () => HttpResponse.error()));

  returnToTab();

  expect(await screen.findByText(/may be out of date/)).toBeVisible();
  expect(screen.getByText('£50.00')).toBeVisible();
});

test('a session that ends while the page is open leads to the login page', async () => {
  server.use(...createHandlers({ loggedIn: true }));
  const { router } = renderAt('/');
  await screen.findByText('£50.00');
  server.use(http.get('/api/accounts', () => new HttpResponse(null, { status: 401 })));

  returnToTab();

  expect(await screen.findByRole('heading', { name: 'Log in' })).toBeVisible();
  expect(router.state.location.pathname).toBe('/login');
  expect(screen.queryByText('£50.00')).not.toBeInTheDocument();
});

test("the next person to log in never sees the last person's accounts", async () => {
  server.use(...createHandlers({ loggedIn: true }));
  const { user } = renderAt('/');
  await screen.findByText('£50.00');
  await user.click(screen.getByRole('button', { name: 'Log out' }));

  server.use(http.get('/api/accounts', () => HttpResponse.error()));
  await user.type(await screen.findByLabelText('Email address'), mockUser.email);
  await user.type(screen.getByLabelText('Password'), mockUser.password);
  await user.click(screen.getByRole('button', { name: 'Log in' }));

  expect(await screen.findByText(/couldn't load your accounts/)).toBeVisible();
  expect(screen.queryByText('£50.00')).not.toBeInTheDocument();
});
