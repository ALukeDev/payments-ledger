import { act, screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { createHandlers, mockTokens, mockUser } from './mocks/handlers';
import { renderAt } from './test/render';
import { server } from './test/setup';

let otherTab: BroadcastChannel;
let heard: unknown[];

beforeEach(() => {
  heard = [];
  otherTab = new BroadcastChannel('session');
  otherTab.onmessage = (event) => heard.push(event.data);
});
afterEach(() => otherTab.close());

const grace = { id: '0190f7a2-6c1e-7b3c-9a4d-1f2e3d4c5b6b', email: 'grace@example.com', name: 'Grace Hopper' };

function changeSessionInOtherTab() {
  act(() => otherTab.postMessage('changed'));
}

test('a different user logging in elsewhere replaces the name and accounts together', async () => {
  server.use(...createHandlers({ loggedIn: true }));
  renderAt('/');
  await screen.findByText('£50.00');

  server.use(
    http.get('/api/users/me', () => HttpResponse.json(grace)),
    http.get('/api/accounts', () => new HttpResponse(null, { status: 503 })),
  );
  changeSessionInOtherTab();

  expect(await screen.findByText('Logged in as Grace Hopper')).toBeVisible();
  expect(await screen.findByText(/couldn't load your accounts/)).toBeVisible();
  expect(screen.queryByText('£50.00')).not.toBeInTheDocument();
});

test("a different user does not see the last user's messages", async () => {
  server.use(...createHandlers({ loggedIn: true }));
  const { user } = renderAt('/accounts/new');
  await user.type(await screen.findByLabelText('Account name'), 'Secret plans');
  await user.click(screen.getByRole('button', { name: 'Open account' }));
  await screen.findByText('Secret plans is open.');

  server.use(
    http.get('/api/users/me', () => HttpResponse.json(grace)),
    http.get('/api/accounts', () => HttpResponse.json([])),
  );
  changeSessionInOtherTab();

  expect(await screen.findByText('Logged in as Grace Hopper')).toBeVisible();
  expect(screen.queryByText(/Secret plans/)).not.toBeInTheDocument();
});

test('the same user logging in again keeps what is on screen', async () => {
  server.use(...createHandlers({ loggedIn: true }));
  const { user } = renderAt('/accounts/new');
  await user.type(await screen.findByLabelText('Account name'), 'Bills');
  let asked = false;
  server.use(
    http.get('/api/users/me', () => {
      asked = true;
      return undefined;
    }),
  );

  changeSessionInOtherTab();

  await vi.waitFor(() => expect(asked).toBe(true));
  expect(screen.getByLabelText('Account name')).toHaveValue('Bills');
});

test('logging out elsewhere leads to the login page', async () => {
  server.use(...createHandlers({ loggedIn: true }));
  renderAt('/');
  await screen.findByText('£50.00');
  server.use(...createHandlers());

  changeSessionInOtherTab();

  expect(await screen.findByRole('heading', { name: 'Log in' })).toBeVisible();
  expect(screen.queryByText('£50.00')).not.toBeInTheDocument();
});

test('logging in and out tells the other tabs, without saying who', async () => {
  server.use(...createHandlers());
  const { user } = renderAt('/login');
  await user.type(screen.getByLabelText('Email address'), mockUser.email);
  await user.type(screen.getByLabelText('Password'), mockUser.password);
  await user.click(screen.getByRole('button', { name: 'Log in' }));
  await vi.waitFor(() => expect(heard).toEqual(['changed']));

  await user.click(await screen.findByRole('button', { name: 'Log out' }));
  expect(await screen.findByText("You've logged out.")).toBeVisible();
  await vi.waitFor(() => expect(heard).toEqual(['changed', 'changed']));
});

test('resetting a password tells the other tabs', async () => {
  server.use(...createHandlers());
  const { user } = renderAt(`/password-reset/complete#token=${mockTokens.valid}`);
  await user.type(screen.getByLabelText('New password'), 'a brand new passphrase');
  await user.click(screen.getByRole('button', { name: 'Change password' }));

  await screen.findByRole('heading', { name: 'Your password has changed' });
  await vi.waitFor(() => expect(heard).toEqual(['changed']));
});
