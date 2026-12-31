import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { problem } from '../mocks/contract';
import { createHandlers } from '../mocks/handlers';
import { renderAt } from '../test/render';
import { server } from '../test/setup';

beforeEach(() => server.use(...createHandlers()));

async function requestLink(user: ReturnType<typeof renderAt>['user']) {
  await user.type(screen.getByLabelText('Email address'), 'ada@example.com');
  await user.click(screen.getByRole('button', { name: 'Send link' }));
}

test('the login page leads here', async () => {
  const { user } = renderAt('/login');
  await user.click(screen.getByRole('link', { name: 'Forgot your password?' }));

  expect(await screen.findByRole('heading', { name: 'Reset your password' })).toBeVisible();
});

test('sends the email address and does not claim that an email was sent', async () => {
  let sent: unknown;
  server.use(
    http.post('/api/password-resets', async ({ request }) => {
      sent = await request.json();
      return new HttpResponse(null, { status: 202 });
    }),
  );
  const { user } = renderAt('/password-reset');
  await requestLink(user);

  expect(await screen.findByRole('heading', { name: 'Check your email' })).toHaveFocus();
  expect(
    screen.getByText("If ada@example.com has an account, you'll get a link to choose a new password."),
  ).toBeVisible();
  expect(sent).toEqual({ email: 'ada@example.com' });
});

test('trying again keeps the email address', async () => {
  const { user } = renderAt('/password-reset');
  await requestLink(user);
  await user.click(await screen.findByRole('button', { name: 'Try again' }));

  expect(screen.getByLabelText('Email address')).toHaveValue('ada@example.com');
});

test('asks the user to wait after too many attempts', async () => {
  server.use(http.post('/api/password-resets', () => problem(429, 'too_many_attempts')));
  const { user } = renderAt('/password-reset');
  await requestLink(user);

  expect(await screen.findByText(/Too many attempts/)).toBeVisible();
});

test('asks the user to try again when the bank cannot be reached', async () => {
  server.use(http.post('/api/password-resets', () => new HttpResponse(null, { status: 503 })));
  const { user } = renderAt('/password-reset');
  await requestLink(user);

  expect(await screen.findByText(/couldn't reach the bank/)).toBeVisible();
  expect(screen.getByLabelText('Email address')).toHaveValue('ada@example.com');
});
