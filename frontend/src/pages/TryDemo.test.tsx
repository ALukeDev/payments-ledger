import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { problem } from '../mocks/contract';
import { createHandlers, mockPayee } from '../mocks/handlers';
import { renderAt } from '../test/render';
import { server } from '../test/setup';

beforeEach(() => server.use(...createHandlers({ demo: true })));

test('starts a demo without an email address or password', async () => {
  const { user, router } = renderAt('/login');
  await user.click(await screen.findByRole('button', { name: 'Try the demo' }));

  expect(await screen.findByText('Logged in as Demo visitor')).toBeVisible();
  expect(router.state.location.pathname).toBe('/');
});

test('offers only the demo, because nobody there has a password', async () => {
  renderAt('/login');

  expect(await screen.findByRole('heading', { name: 'Try the demo' })).toBeVisible();
  expect(screen.queryByLabelText('Password')).not.toBeInTheDocument();
  expect(screen.queryByRole('link', { name: 'Create an account' })).not.toBeInTheDocument();
});

test('a site that is not the demo offers login only', async () => {
  let asked = false;
  server.use(
    http.get('/api/site', () => {
      asked = true;
      return HttpResponse.json({ demo: null });
    }),
  );
  renderAt('/login');

  await vi.waitFor(() => expect(asked).toBe(true));
  expect(screen.getByLabelText('Password')).toBeVisible();
  expect(screen.queryByRole('button', { name: 'Try the demo' })).not.toBeInTheDocument();
});

test('login still works when the bank does not say what it offers', async () => {
  server.use(http.get('/api/site', () => HttpResponse.error()));
  renderAt('/login');

  expect(await screen.findByLabelText('Password')).toBeVisible();
});

test.each([
  ['demo_full', 409, /demo is full/],
  ['too_many_attempts', 429, /Too many attempts/],
] as const)('explains %s and lets the visitor try again', async (code, status, message) => {
  server.use(http.post('/api/demo-users', () => problem(status, code)));
  const { user } = renderAt('/login');
  await user.click(await screen.findByRole('button', { name: 'Try the demo' }));

  expect(await screen.findByText(message)).toBeVisible();
  expect(screen.getByRole('button', { name: 'Try the demo' })).toBeEnabled();
});

test('says so when the bank cannot be reached', async () => {
  server.use(http.post('/api/demo-users', () => HttpResponse.error()));
  const { user } = renderAt('/login');
  await user.click(await screen.findByRole('button', { name: 'Try the demo' }));

  expect(await screen.findByText(/couldn't reach the bank/)).toBeVisible();
});

test('fills in the made-up person to pay', async () => {
  server.use(...createHandlers({ demo: true, loggedIn: true }));
  const { user } = renderAt('/pay-someone');
  await user.click(await screen.findByRole('button', { name: `Use ${mockPayee.name}'s details` }));

  expect(screen.getByLabelText('Their name')).toHaveValue(mockPayee.name);
  expect(screen.getByLabelText('Sort code')).toHaveValue('99-99-99');
  expect(screen.getByLabelText('Account number')).toHaveValue(mockPayee.accountNumber);
});
