import { http, HttpResponse } from 'msw';
import type { GetResponse, PostBody } from '../api/client';
import { problem } from './contract';

export const mockTokens = {
  valid: 'valid-token',
  used: 'used-token',
  lostReply: 'lost-reply-token',
} as const;

export const breachedPassword = 'password1234567';

export const mockUser = {
  id: '0190f7a2-6c1e-7b3c-9a4d-1f2e3d4c5b6a',
  email: 'ada@example.com',
  name: 'Ada Lovelace',
  password: 'correct horse battery staple',
} as const;

export const lostReplyAccountName = 'Lost reply';

export const rateLimitedEmail = 'busy@example.com';

type Account = GetResponse<'/accounts'>[number];
type Entry = GetResponse<'/accounts/{id}/entries'>['entries'][number];

const csrfToken = 'mock-csrf-token';
const csrfCookie = `XSRF-TOKEN=${csrfToken}; Path=/; SameSite=Strict`;

function isValidNewPassword(password: string): boolean {
  return password.trim() !== '' && password.length >= 15 && password.length <= 128;
}

export const mockAccounts: Account[] = [
  mockAccount('0190f7a2-6c1e-7b3c-9a4d-000000000001', 'Current account', 123456),
  mockAccount('0190f7a2-6c1e-7b3c-9a4d-000000000002', 'Holiday fund', 5000),
];

function mockAccount(id: string, name: string, balance: number): Account {
  return { id, type: 'current', name, currency: 'GBP', balance, availableBalance: balance, overdraftLimit: 0 };
}

export const mockEntries: Entry[] = [
  mockEntry(52, 'payment', -2550),
  mockEntry(51, 'payment', 1000),
  ...Array.from({ length: 49 }, (_, index) => mockEntry(50 - index, 'test_deposit', 100)),
  mockEntry(1, 'test_deposit', 120106),
];

function mockEntry(order: number, type: Entry['type'], amount: number): Entry {
  const suffix = String(order).padStart(12, '0');
  return {
    id: `0190f7a2-6c1e-7b3c-9a4e-${suffix}`,
    transferId: `0190f7a2-6c1e-7b3c-9a4f-${suffix}`,
    type,
    amount,
    createdAt: new Date(Date.UTC(2026, 10, order, 9, 30)).toISOString(),
  };
}

const uuid = /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;

export function createHandlers({ loggedIn = false, accounts: initialAccounts = mockAccounts } = {}) {
  const usedRegistrationTokens = new Set<string>([mockTokens.used]);
  const usedResetTokens = new Set<string>([mockTokens.used]);
  let session = loggedIn;
  let accounts = [...initialAccounts];
  let currentPassword: string = mockUser.password;

  return [
    http.post<never, PostBody<'/registrations'>>('/api/registrations', () => new HttpResponse(null, { status: 202 })),

    http.post<never, PostBody<'/registrations/complete'>>('/api/registrations/complete', async ({ request }) => {
      const { token, name, password } = await request.json();
      if (!name.trim() || !isValidNewPassword(password)) {
        return new HttpResponse(null, { status: 400 });
      }
      if (usedRegistrationTokens.has(token)) {
        return problem(410, 'registration_link_invalid');
      }
      if (password === breachedPassword) {
        return problem(422, 'password_breached');
      }
      usedRegistrationTokens.add(token);
      if (token === mockTokens.lostReply) {
        return HttpResponse.error();
      }
      return new HttpResponse(null, { status: 201 });
    }),

    http.post<never, PostBody<'/password-resets'>>(
      '/api/password-resets',
      () => new HttpResponse(null, { status: 202 }),
    ),

    http.post<never, PostBody<'/password-resets/complete'>>('/api/password-resets/complete', async ({ request }) => {
      const { token, password } = await request.json();
      if (!isValidNewPassword(password)) {
        return new HttpResponse(null, { status: 400 });
      }
      if (usedResetTokens.has(token)) {
        return problem(410, 'password_reset_link_invalid');
      }
      if (password === breachedPassword) {
        return problem(422, 'password_breached');
      }
      usedResetTokens.add(token);
      currentPassword = password;
      session = false;
      if (token === mockTokens.lostReply) {
        return HttpResponse.error();
      }
      return new HttpResponse(null, { status: 204 });
    }),

    http.post<never, PostBody<'/sessions'>>('/api/sessions', async ({ request }) => {
      const { email, password } = await request.json();
      if (email === rateLimitedEmail) {
        return problem(429, 'too_many_attempts');
      }
      if (email !== mockUser.email || password !== currentPassword) {
        return problem(401, 'login_failed');
      }
      session = true;
      return new HttpResponse(null, { status: 204, headers: { 'Set-Cookie': csrfCookie } });
    }),

    http.get('/api/users/me', () => {
      if (!session) {
        return new HttpResponse(null, { status: 401 });
      }
      const { password: _, ...user } = mockUser;
      return HttpResponse.json<GetResponse<'/users/me'>>(user, { headers: { 'Set-Cookie': csrfCookie } });
    }),

    http.get('/api/accounts', () => {
      if (!session) {
        return new HttpResponse(null, { status: 401 });
      }
      return HttpResponse.json<GetResponse<'/accounts'>>(accounts, { headers: { 'Set-Cookie': csrfCookie } });
    }),

    http.get<{ id: string }>('/api/accounts/:id', ({ params }) => {
      const found = findAccount(params.id);
      return found instanceof Response
        ? found
        : HttpResponse.json<GetResponse<'/accounts/{id}'>>(found, { headers: { 'Set-Cookie': csrfCookie } });
    }),

    http.get<{ id: string }>('/api/accounts/:id/entries', ({ params, request }) => {
      const query = new URL(request.url).searchParams;
      const before = query.get('before');
      const limit = Number(query.get('limit') ?? 50);
      const found = findAccount(params.id);
      if (found instanceof Response) {
        return found;
      }
      if ((before !== null && !uuid.test(before)) || !Number.isInteger(limit) || limit < 1 || limit > 100) {
        return new HttpResponse(null, { status: 400 });
      }
      const all = found.id === mockAccounts[0]?.id ? mockEntries : [];
      const older = all.filter((entry) => before === null || entry.id < before);
      const entries = older.slice(0, limit);
      return HttpResponse.json<GetResponse<'/accounts/{id}/entries'>>(
        { entries, nextBefore: older.length > limit ? (entries.at(-1)?.id ?? null) : null },
        { headers: { 'Set-Cookie': csrfCookie } },
      );
    }),

    http.post<never, PostBody<'/accounts'>>('/api/accounts', async ({ request }) => {
      const refused = refuseChange(request);
      if (refused) {
        return refused;
      }
      const { type, name = 'Current account' } = await request.json();
      if (type !== 'current' || !name.trim() || name.length > 50) {
        return new HttpResponse(null, { status: 400 });
      }
      const account = mockAccount(crypto.randomUUID(), name.trim(), 0);
      accounts = [...accounts, account];
      if (account.name === lostReplyAccountName) {
        return HttpResponse.error();
      }
      return HttpResponse.json<Account>(account, { status: 201, headers: { Location: `/accounts/${account.id}` } });
    }),

    http.delete('/api/sessions/current', ({ request }) => endSession(request)),
    http.delete('/api/sessions', ({ request }) => endSession(request)),
  ];

  function findAccount(id: string) {
    if (!session) {
      return new HttpResponse(null, { status: 401 });
    }
    if (!uuid.test(id)) {
      return new HttpResponse(null, { status: 400 });
    }
    return accounts.find((account) => account.id === id) ?? problem(404, 'account_not_found');
  }

  function refuseChange(request: Request) {
    if (!session) {
      return new HttpResponse(null, { status: 401 });
    }
    if (request.headers.get('X-XSRF-TOKEN') !== csrfToken) {
      return new HttpResponse(null, { status: 403 });
    }
    return null;
  }

  function endSession(request: Request) {
    const refused = refuseChange(request);
    if (refused) {
      return refused;
    }
    session = false;
    return new HttpResponse(null, { status: 204 });
  }
}
