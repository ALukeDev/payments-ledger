import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { breachedPassword, createHandlers, mockTokens } from '../mocks/handlers';
import { renderAt } from '../test/render';
import { server } from '../test/setup';

const goodPassword = 'correct horse battery staple';

beforeEach(() => server.use(...createHandlers()));

async function fillIn(user: ReturnType<typeof renderAt>['user'], password = goodPassword) {
  const name = screen.getByLabelText('Your name');
  await user.clear(name);
  await user.type(name, 'Ada Lovelace');
  await user.type(screen.getByLabelText('Choose a password'), password);
  await user.click(screen.getByRole('button', { name: 'Create account' }));
}

test('removes the token from the address bar once it is read', async () => {
  const { router } = renderAt(`/register/complete#token=${mockTokens.valid}`);
  await screen.findByRole('heading', { name: 'Finish creating your account' });
  expect(router.state.location.hash).toBe('');
});

test('creates the account', async () => {
  const { user } = renderAt(`/register/complete#token=${mockTokens.valid}`);
  await fillIn(user);
  expect(await screen.findByRole('heading', { name: 'Your account is ready' })).toHaveFocus();
});

test('sends the name, password and token from the link', async () => {
  let sent: unknown;
  server.use(
    http.post('/api/registrations/complete', async ({ request }) => {
      sent = await request.json();
      return new HttpResponse(null, { status: 201 });
    }),
  );
  const { user } = renderAt(`/register/complete#token=${mockTokens.valid}`);
  await fillIn(user);
  await screen.findByRole('heading', { name: 'Your account is ready' });
  expect(sent).toEqual({ token: mockTokens.valid, name: 'Ada Lovelace', password: goodPassword });
});

test('a breached password keeps the name and clears the password', async () => {
  const { user } = renderAt(`/register/complete#token=${mockTokens.valid}`);
  await fillIn(user, breachedPassword);

  expect(await screen.findByText(/appeared in a data breach/)).toBeVisible();
  expect(screen.getByLabelText('Your name')).toHaveValue('Ada Lovelace');
  expect(screen.getByLabelText('Choose a password')).toHaveValue('');
  expect(screen.getByLabelText('Choose a password')).toHaveFocus();
});

test('an expired or used link offers a new link or logging in', async () => {
  const { user } = renderAt(`/register/complete#token=${mockTokens.used}`);
  await fillIn(user);

  expect(await screen.findByRole('heading', { name: 'This link has expired or has been used' })).toHaveFocus();
  expect(screen.getByRole('link', { name: 'Request a new link' })).toHaveAttribute('href', '/register');
  expect(screen.getByRole('link', { name: 'Log in' })).toHaveAttribute('href', '/login');
});

test('no reply keeps everything so the user can try again', async () => {
  const { user } = renderAt(`/register/complete#token=${mockTokens.lostReply}`);
  await fillIn(user);

  expect(await screen.findByText(/may not have been created/)).toBeVisible();
  expect(screen.getByLabelText('Your name')).toHaveValue('Ada Lovelace');
  expect(screen.getByLabelText('Choose a password')).toHaveValue(goodPassword);
});

test('a used link after no reply suggests the first attempt worked', async () => {
  const { user } = renderAt(`/register/complete#token=${mockTokens.lostReply}`);
  await fillIn(user);
  await screen.findByText(/may not have been created/);
  await user.click(screen.getByRole('button', { name: 'Create account' }));

  expect(await screen.findByRole('heading', { name: 'Your account may already be set up' })).toHaveFocus();
});

test('a server error is treated as no reply', async () => {
  server.use(http.post('/api/registrations/complete', () => new HttpResponse(null, { status: 503 })));
  const { user } = renderAt(`/register/complete#token=${mockTokens.valid}`);
  await fillIn(user);

  expect(await screen.findByText(/may not have been created/)).toBeVisible();
});

test('a page opened without a token explains what to do', async () => {
  renderAt('/register/complete');
  expect(await screen.findByRole('heading', { name: 'This link is incomplete' })).toBeVisible();
});

test('the button cannot be pressed twice while waiting', async () => {
  let release: () => void = () => {};
  server.use(
    http.post('/api/registrations/complete', async () => {
      await new Promise<void>((resolve) => (release = resolve));
      return new HttpResponse(null, { status: 201 });
    }),
  );
  const { user } = renderAt(`/register/complete#token=${mockTokens.valid}`);
  await fillIn(user);

  expect(await screen.findByRole('button', { name: 'Creating your account…' })).toBeDisabled();
  release();
  await screen.findByRole('heading', { name: 'Your account is ready' });
});

test('a new link opened in the same tab replaces the old one', async () => {
  const { router } = renderAt('/register/complete');
  await screen.findByRole('heading', { name: 'This link is incomplete' });

  await router.navigate(`/register/complete#token=${mockTokens.valid}`);

  expect(await screen.findByRole('heading', { name: 'Finish creating your account' })).toBeVisible();
  expect(router.state.location.hash).toBe('');
});
