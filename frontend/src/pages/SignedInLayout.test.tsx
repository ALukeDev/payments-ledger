import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { createHandlers } from '../mocks/handlers';
import { renderAt } from '../test/render';
import { server } from '../test/setup';

test('someone who is not logged in is sent to the login page', async () => {
  server.use(...createHandlers());
  const { router } = renderAt('/');

  expect(await screen.findByRole('heading', { name: 'Log in' })).toBeVisible();
  expect(router.state.location.pathname).toBe('/login');
});

test('logging out ends the session and hides the account', async () => {
  server.use(...createHandlers({ loggedIn: true }));
  const { user, router } = renderAt('/');
  await user.click(await screen.findByRole('button', { name: 'Log out' }));

  expect(await screen.findByText("You've logged out.")).toBeVisible();

  await router.navigate('/');
  expect(await screen.findByRole('heading', { name: 'Log in' })).toBeVisible();
});

test('logging out everywhere says so', async () => {
  let ended = '';
  server.use(
    http.delete('/api/sessions', () => {
      ended = 'everywhere';
      return new HttpResponse(null, { status: 204 });
    }),
    ...createHandlers({ loggedIn: true }),
  );
  const { user } = renderAt('/');
  await user.click(await screen.findByRole('button', { name: 'Log out on every device' }));

  expect(await screen.findByText("You've logged out on every device.")).toBeVisible();
  expect(ended).toBe('everywhere');
});

test('a failed log out says the user is still logged in', async () => {
  server.use(
    http.delete('/api/sessions/current', () => HttpResponse.error()),
    ...createHandlers({ loggedIn: true }),
  );
  const { user, router } = renderAt('/');
  await user.click(await screen.findByRole('button', { name: 'Log out' }));

  expect(await screen.findByText(/still logged in/)).toBeVisible();
  expect(router.state.location.pathname).toBe('/');
});

test('a session that has already ended counts as logged out', async () => {
  server.use(
    http.delete('/api/sessions/current', () => new HttpResponse(null, { status: 401 })),
    ...createHandlers({ loggedIn: true }),
  );
  const { user } = renderAt('/');
  await user.click(await screen.findByRole('button', { name: 'Log out' }));

  expect(await screen.findByText("You've logged out.")).toBeVisible();
});

test('offers to try again when the bank cannot be reached', async () => {
  let reachable = false;
  server.use(
    http.get('/api/users/me', () => (reachable ? undefined : HttpResponse.error())),
    ...createHandlers({ loggedIn: true }),
  );
  const { user } = renderAt('/');

  expect(await screen.findByRole('heading', { name: "We couldn't reach the bank" })).toBeVisible();
  reachable = true;
  await user.click(screen.getByRole('button', { name: 'Try again' }));
  expect(await screen.findByText('Logged in as Ada Lovelace')).toBeVisible();
});
