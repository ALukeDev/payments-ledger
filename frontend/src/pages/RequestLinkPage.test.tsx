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

test('tells the user to check their email', async () => {
  const { user } = renderAt('/register');
  await requestLink(user);

  expect(await screen.findByRole('heading', { name: 'Check your email' })).toHaveFocus();
  expect(screen.getByText('Check your inbox at ada@example.com for a link to continue.')).toBeVisible();
});

test('asks the user to wait after too many attempts', async () => {
  server.use(http.post('/api/registrations', () => problem(429, 'too_many_attempts')));
  const { user } = renderAt('/register');
  await requestLink(user);

  expect(await screen.findByText(/Too many attempts/)).toBeVisible();
});

test('asks the user to try again when the bank cannot be reached', async () => {
  server.use(http.post('/api/registrations', () => HttpResponse.error()));
  const { user } = renderAt('/register');
  await requestLink(user);

  expect(await screen.findByText(/couldn't reach the bank/)).toBeVisible();
  expect(screen.getByLabelText('Email address')).toHaveValue('ada@example.com');
});
