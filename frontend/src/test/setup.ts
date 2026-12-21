import '@testing-library/jest-dom/vitest';
import { cleanup } from '@testing-library/react';
import { setupServer } from 'msw/node';
import '../i18n';

export const server = setupServer();

// Node's fetch keeps no cookie jar, so do what a browser would with the mocked cookie.
server.events.on('response:mocked', ({ response }) => {
  const cookie = response.headers.get('Set-Cookie');
  if (cookie) {
    document.cookie = cookie;
  }
});

beforeAll(() => server.listen({ onUnhandledFrame: 'error' }));
afterEach(() => {
  cleanup();
  document.cookie = 'XSRF-TOKEN=; Max-Age=0; Path=/';
  server.resetHandlers();
});
afterAll(() => server.close());
