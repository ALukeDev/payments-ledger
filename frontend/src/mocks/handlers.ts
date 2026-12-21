import { http, HttpResponse } from 'msw';
import type { PostBody } from '../api/client';
import { problem } from './contract';

export const mockTokens = {
  valid: 'valid-token',
  used: 'used-token',
  lostReply: 'lost-reply-token',
} as const;

export const breachedPassword = 'password1234567';

export function createHandlers() {
  const usedTokens = new Set<string>([mockTokens.used]);

  return [
    http.post<never, PostBody<'/registrations'>>('/api/registrations', () => new HttpResponse(null, { status: 202 })),

    http.post<never, PostBody<'/registrations/complete'>>('/api/registrations/complete', async ({ request }) => {
      const { token, password } = await request.json();
      if (usedTokens.has(token)) {
        return problem(410, 'registration_link_invalid');
      }
      if (password === breachedPassword) {
        return problem(422, 'password_breached');
      }
      usedTokens.add(token);
      if (token === mockTokens.lostReply) {
        return HttpResponse.error();
      }
      return new HttpResponse(null, { status: 201 });
    }),
  ];
}
