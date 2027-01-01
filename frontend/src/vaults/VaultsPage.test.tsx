import { focusManager } from '@tanstack/react-query';
import { act, screen, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { createHandlers, mockAccounts } from '../mocks/handlers';
import { renderAt } from '../test/render';
import { server } from '../test/setup';
import { loadVaultsPage } from './support';

const [current] = mockAccounts;

beforeEach(() => server.use(...createHandlers({ loggedIn: true })));
afterEach(() => focusManager.setFocused(undefined));

test('without 3D, the book does not offer the vaults', async () => {
  renderAt('/');
  expect(await screen.findByRole('link', { name: 'Current account' })).toBeVisible();
  await act(loadVaultsPage);
  expect(screen.queryByRole('link', { name: 'See your vaults in 3D' })).not.toBeInTheDocument();
});

test('without 3D, the doors, names and balances are still there', async () => {
  const { user } = renderAt('/vaults');
  const doors = await screen.findByRole('navigation', { name: 'Doors' });
  expect(await within(doors).findByRole('link', { name: 'Current account £1,234.56' })).toBeVisible();
  expect(within(doors).getByRole('link', { name: 'Open an account' })).toHaveAttribute('href', '/accounts/new');
  expect(screen.getByText(/can't show the vaults in 3D/)).toBeVisible();

  await user.click(within(doors).getByRole('link', { name: 'Holiday fund £50.00' }));
  expect(await screen.findByRole('heading', { name: 'Holiday fund' })).toHaveFocus();
  expect(screen.getByText('£50.00')).toBeVisible();

  await user.click(screen.getByRole('link', { name: 'Back to the hall' }));
  expect(await screen.findByRole('heading', { name: 'Your vaults' })).toHaveFocus();
});

test('an account that is missing has no vault', async () => {
  renderAt('/vaults/0190f7a2-6c1e-7b3c-9a4d-999999999999');
  expect(await screen.findByRole('heading', { name: "We couldn't find this account" })).toBeVisible();
  expect(screen.getByRole('link', { name: 'Back to the hall' })).toBeVisible();
});

test('a failed load says so and can be tried again', async () => {
  let reachable = false;
  server.use(http.get('/api/accounts', () => (reachable ? undefined : HttpResponse.error())));
  const { user } = renderAt(`/vaults/${current!.id}`);
  expect(await screen.findByText(/couldn't load your accounts/)).toBeVisible();

  reachable = true;
  await user.click(screen.getByRole('button', { name: 'Try again' }));
  expect(await screen.findByText('£1,234.56')).toBeVisible();
});

test('a failed refresh keeps the balance and says it may be out of date', async () => {
  renderAt(`/vaults/${current!.id}`);
  await screen.findByText('£1,234.56');
  server.use(http.get('/api/accounts', () => HttpResponse.error()));
  act(() => {
    focusManager.setFocused(false);
    focusManager.setFocused(true);
  });
  expect(await screen.findByText(/may be out of date/)).toBeVisible();
  expect(screen.getByText('£1,234.56')).toBeVisible();
});
