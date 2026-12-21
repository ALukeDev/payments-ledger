import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { createHandlers, mockUser, rateLimitedEmail } from '../mocks/handlers';
import { renderAt } from '../test/render';
import { server } from '../test/setup';

beforeEach(() => server.use(...createHandlers()));

async function logIn(user: ReturnType<typeof renderAt>['user'], email: string, password: string) {
  await user.type(screen.getByLabelText('Email address'), email);
  await user.type(screen.getByLabelText('Password'), password);
  await user.click(screen.getByRole('button', { name: 'Log in' }));
}

test('logs in and shows who is logged in', async () => {
  const { user, router } = renderAt('/login');
  await logIn(user, mockUser.email, mockUser.password);

  expect(await screen.findByText('Logged in as Ada Lovelace')).toBeVisible();
  expect(router.state.location.pathname).toBe('/');
});

test('a wrong password keeps the email and clears the password', async () => {
  const { user } = renderAt('/login');
  await logIn(user, mockUser.email, 'not the right password');

  expect(await screen.findByText('The email address or password is incorrect.')).toBeVisible();
  expect(screen.getByLabelText('Email address')).toHaveValue(mockUser.email);
  expect(screen.getByLabelText('Password')).toHaveValue('');
  expect(screen.getByLabelText('Password')).toHaveFocus();
});

test('asks the user to wait after too many attempts', async () => {
  const { user } = renderAt('/login');
  await logIn(user, rateLimitedEmail, mockUser.password);

  expect(await screen.findByText(/Too many attempts/)).toBeVisible();
});

test('keeps what was typed when the bank cannot be reached', async () => {
  server.use(http.post('/api/sessions', () => HttpResponse.error()));
  const { user } = renderAt('/login');
  await logIn(user, mockUser.email, mockUser.password);

  expect(await screen.findByText(/couldn't reach the bank/)).toBeVisible();
  expect(screen.getByLabelText('Password')).toHaveValue(mockUser.password);
});
