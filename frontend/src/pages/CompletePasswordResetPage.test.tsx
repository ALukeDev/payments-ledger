import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { breachedPassword, createHandlers, mockTokens, mockUser } from '../mocks/handlers';
import { renderAt } from '../test/render';
import { server } from '../test/setup';

const newPassword = 'a brand new passphrase';

beforeEach(() => server.use(...createHandlers({ loggedIn: true })));

type User = ReturnType<typeof renderAt>['user'];

async function changePassword(user: User, password = newPassword) {
  const input = screen.getByLabelText('New password');
  await user.clear(input);
  await user.type(input, password);
  await user.click(screen.getByRole('button', { name: 'Change password' }));
}

async function logIn(user: User, password: string) {
  await user.type(await screen.findByLabelText('Email address'), mockUser.email);
  await user.type(screen.getByLabelText('Password'), password);
  await user.click(screen.getByRole('button', { name: 'Log in' }));
}

test('removes the token from the address bar once it is read', async () => {
  const { router } = renderAt(`/password-reset/complete#token=${mockTokens.valid}`);
  await screen.findByRole('heading', { name: 'Choose a new password' });
  expect(router.state.location.hash).toBe('');
});

test('changes the password without logging in', async () => {
  const { user, router } = renderAt(`/password-reset/complete#token=${mockTokens.valid}`);
  await changePassword(user);

  expect(await screen.findByRole('heading', { name: 'Your password has changed' })).toHaveFocus();
  expect(screen.getByText(/logged out on every device/)).toBeVisible();

  await router.navigate('/');
  expect(router.state.location.pathname).toBe('/login');
});

test('only the new password works afterwards', async () => {
  const { user } = renderAt(`/password-reset/complete#token=${mockTokens.valid}`);
  await changePassword(user);
  await user.click(await screen.findByRole('link', { name: 'Log in' }));

  await logIn(user, mockUser.password);
  expect(await screen.findByText('The email address or password is incorrect.')).toBeVisible();

  await user.type(screen.getByLabelText('Password'), newPassword);
  await user.click(screen.getByRole('button', { name: 'Log in' }));
  expect(await screen.findByText('Logged in as Ada Lovelace')).toBeVisible();
});

test('sends the password and the token from the link', async () => {
  let sent: unknown;
  server.use(
    http.post('/api/password-resets/complete', async ({ request }) => {
      sent = await request.json();
      return new HttpResponse(null, { status: 204 });
    }),
  );
  const { user } = renderAt(`/password-reset/complete#token=${mockTokens.valid}`);
  await changePassword(user);
  await screen.findByRole('heading', { name: 'Your password has changed' });
  expect(sent).toEqual({ token: mockTokens.valid, password: newPassword });
});

test('a breached password is cleared and can be replaced', async () => {
  const { user } = renderAt(`/password-reset/complete#token=${mockTokens.valid}`);
  await changePassword(user, breachedPassword);

  expect(await screen.findByText(/appeared in a data breach/)).toBeVisible();
  expect(screen.getByLabelText('New password')).toHaveValue('');
  expect(screen.getByLabelText('New password')).toHaveFocus();

  await changePassword(user);
  expect(await screen.findByRole('heading', { name: 'Your password has changed' })).toBeVisible();
});

test('a password the service rejects asks the user to check it', async () => {
  const { user } = renderAt(`/password-reset/complete#token=${mockTokens.valid}`);
  await changePassword(user, ' '.repeat(15));

  expect(await screen.findByText('Check your password, then try again.')).toBeVisible();
});

test('an expired or used link offers a new link or logging in', async () => {
  const { user } = renderAt(`/password-reset/complete#token=${mockTokens.used}`);
  await changePassword(user);

  expect(await screen.findByRole('heading', { name: 'This link has expired or has been used' })).toHaveFocus();
  expect(screen.getByRole('link', { name: 'Request a new link' })).toHaveAttribute('href', '/password-reset');
  expect(screen.getByRole('link', { name: 'Log in' })).toHaveAttribute('href', '/login');
});

test.each([
  ['no reply', () => HttpResponse.error()],
  ['a server error', () => new HttpResponse(null, { status: 503 })],
])('%s keeps the password and does not say whether it changed', async (_, reply) => {
  server.use(http.post('/api/password-resets/complete', reply));
  const { user } = renderAt(`/password-reset/complete#token=${mockTokens.valid}`);
  await changePassword(user);

  expect(await screen.findByText(/may not have changed/)).toBeVisible();
  expect(screen.getByLabelText('New password')).toHaveValue(newPassword);
});

test('a used link after no reply points to the password entered first', async () => {
  const { user } = renderAt(`/password-reset/complete#token=${mockTokens.lostReply}`);
  await changePassword(user);
  await screen.findByText(/may not have changed/);
  await changePassword(user, 'a different passphrase');

  expect(await screen.findByRole('heading', { name: 'Your password may already have changed' })).toHaveFocus();
  expect(screen.getByText(/new password you entered first/)).toBeVisible();
  expect(screen.getByRole('link', { name: 'Request a new link' })).toHaveAttribute('href', '/password-reset');

  await user.click(screen.getByRole('link', { name: 'Log in' }));
  await logIn(user, newPassword);
  expect(await screen.findByText('Logged in as Ada Lovelace')).toBeVisible();
});

test('a page opened without a token explains what to do', async () => {
  renderAt('/password-reset/complete');
  expect(await screen.findByRole('heading', { name: 'This link is incomplete' })).toBeVisible();
  expect(screen.getByRole('link', { name: 'Request a new link' })).toHaveAttribute('href', '/password-reset');
});

test('a new link opened in the same tab starts again', async () => {
  const { user, router } = renderAt(`/password-reset/complete#token=${mockTokens.used}`);
  await changePassword(user);
  await screen.findByRole('heading', { name: 'This link has expired or has been used' });

  await router.navigate(`/password-reset/complete#token=${mockTokens.valid}`);

  expect(await screen.findByRole('heading', { name: 'Choose a new password' })).toBeVisible();
  expect(router.state.location.hash).toBe('');
  await changePassword(user);
  expect(await screen.findByRole('heading', { name: 'Your password has changed' })).toBeVisible();
});

test('the button cannot be pressed twice while waiting', async () => {
  let release: () => void = () => {};
  server.use(
    http.post('/api/password-resets/complete', async () => {
      await new Promise<void>((resolve) => (release = resolve));
      return new HttpResponse(null, { status: 204 });
    }),
  );
  const { user } = renderAt(`/password-reset/complete#token=${mockTokens.valid}`);
  await changePassword(user);

  expect(await screen.findByRole('button', { name: 'Changing your password…' })).toBeDisabled();
  release();
  await screen.findByRole('heading', { name: 'Your password has changed' });
});
