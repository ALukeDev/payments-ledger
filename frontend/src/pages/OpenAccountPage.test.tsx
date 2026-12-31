import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { createHandlers, lostReplyAccountName } from '../mocks/handlers';
import { renderAt } from '../test/render';
import { server } from '../test/setup';

async function openAccount(name: string) {
  const page = renderAt('/');
  await page.user.click(await screen.findByRole('link', { name: 'Open an account' }));
  await page.user.type(await screen.findByLabelText('Account name'), name);
  await page.user.click(screen.getByRole('button', { name: 'Open account' }));
  return page;
}

test('opens an account and shows it in the list', async () => {
  server.use(...createHandlers({ loggedIn: true }));
  await openAccount('  Bills ');

  expect(await screen.findByText('Bills is open.')).toBeVisible();
  expect(await screen.findByText('Bills')).toBeVisible();
  expect(screen.getAllByRole('listitem')).toHaveLength(3);
  expect(screen.getByText('£0.00')).toBeVisible();
});

test.each([
  ['a lost reply', () => HttpResponse.error()],
  ['a server error', () => new HttpResponse(null, { status: 503 })],
])('%s does not offer to open the account again', async (_, reply) => {
  server.use(http.post('/api/accounts', reply), ...createHandlers({ loggedIn: true }));
  await openAccount('Bills');

  expect(await screen.findByRole('heading', { name: 'Your account may already be open' })).toHaveFocus();
  expect(screen.queryByRole('button', { name: 'Open account' })).not.toBeInTheDocument();
});

test('an account opened with a lost reply is found by checking', async () => {
  server.use(...createHandlers({ loggedIn: true }));
  const { user } = await openAccount(lostReplyAccountName);
  await user.click(await screen.findByRole('link', { name: 'Check your accounts' }));

  expect(await screen.findByText(lostReplyAccountName)).toBeVisible();
  expect(screen.queryByText(/is open\./)).not.toBeInTheDocument();
});

test('a blank name is refused and can be corrected', async () => {
  server.use(...createHandlers({ loggedIn: true }));
  const { user } = await openAccount('   ');

  expect(await screen.findByText('Check the account name, then try again.')).toBeVisible();
  await user.type(screen.getByLabelText('Account name'), 'Bills');
  await user.click(screen.getByRole('button', { name: 'Open account' }));
  expect(await screen.findByText('Bills is open.')).toBeVisible();
});

test('a session that has ended leads to the login page', async () => {
  server.use(
    http.post('/api/accounts', () => new HttpResponse(null, { status: 401 })),
    ...createHandlers({ loggedIn: true }),
  );
  const { router } = await openAccount('Bills');

  expect(await screen.findByRole('heading', { name: 'Log in' })).toBeVisible();
  expect(router.state.location.pathname).toBe('/login');
});

test('the button cannot be pressed twice while waiting', async () => {
  let release: () => void = () => {};
  server.use(
    http.post('/api/accounts', async () => {
      await new Promise<void>((resolve) => (release = resolve));
      return new HttpResponse(null, { status: 503 });
    }),
    ...createHandlers({ loggedIn: true }),
  );
  await openAccount('Bills');

  expect(await screen.findByRole('button', { name: 'Opening your account…' })).toBeDisabled();
  release();
  await screen.findByRole('heading', { name: 'Your account may already be open' });
});
