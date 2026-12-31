import { http, HttpResponse } from 'msw';
import { server } from '../test/setup';
import { get } from './client';

function recordUrl() {
  const urls: string[] = [];
  server.use(
    http.get('/api/*', ({ request }) => {
      const { pathname, search } = new URL(request.url);
      urls.push(pathname + search);
      return HttpResponse.json({});
    }),
  );
  return urls;
}

test('fills in the path and query', async () => {
  const urls = recordUrl();
  await get('/accounts/{id}/entries', { path: { id: 'abc' }, query: { before: 'def', limit: 10 } });
  await get('/accounts/{id}/entries', { path: { id: 'abc' } });
  expect(urls).toEqual(['/api/accounts/abc/entries?before=def&limit=10', '/api/accounts/abc/entries']);
});

test('a value from the address bar cannot reach another endpoint', async () => {
  const urls = recordUrl();
  await get('/accounts/{id}', { path: { id: '../users/me?x=1' } });
  expect(urls).toEqual(['/api/accounts/..%2Fusers%2Fme%3Fx%3D1']);
});
