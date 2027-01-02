import { http, HttpResponse } from 'msw';
import type { GetResponse, PostBody, PostResponse } from '../api/client';
import type { components } from '../api/schema';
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

export const mockOtherAccountId = '0190f7a2-6c1e-7b3c-9a4d-0000000000ff';

export const mockPayee = { name: 'Grace Hopper', sortCode: '999999', accountNumber: '12345678' } as const;

export const lostReplyAmount = 1313;

export const lostReplyAccountName = 'Lost reply';

export const rateLimitedEmail = 'busy@example.com';

type Account = GetResponse<'/accounts'>[number];
type Transfer = components['schemas']['Transfer'];
type Entry = GetResponse<'/accounts/{id}/entries'>['entries'][number];

const passwordLifetime = 5 * 60 * 1000;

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
  return {
    id,
    type: 'current',
    name,
    sortCode: '999999',
    accountNumber: id.replace(/\D/g, '').slice(-8).padStart(8, '0'),
    currency: 'GBP',
    balance,
    availableBalance: balance,
    overdraftLimit: 0,
  };
}

export const mockEntries: Entry[] = [
  mockEntry(52, 'payment', -2550),
  mockEntry(51, 'payment', 1000),
  ...Array.from({ length: 49 }, (_, index) => mockEntry(50 - index, 'test_deposit', 100)),
  mockEntry(1, 'test_deposit', 120106),
];

function mockEntry(order: number, type: Entry['type'], amount: number, payeeName: string | null = null): Entry {
  const suffix = String(order).padStart(12, '0');
  return {
    id: `0190f7a2-6c1e-7b3c-9a4e-${suffix}`,
    transferId: `0190f7a2-6c1e-7b3c-9a4f-${suffix}`,
    type,
    amount,
    payeeName,
    createdAt: new Date(Date.UTC(2026, 10, order, 9, 30)).toISOString(),
  };
}

const uuid = /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;

type MockOptions = { loggedIn?: boolean; accounts?: Account[]; passwordAge?: number; demo?: boolean };

export function createHandlers({
  loggedIn = false,
  accounts: initialAccounts = mockAccounts,
  passwordAge = 0,
  demo = false,
}: MockOptions = {}) {
  const usedRegistrationTokens = new Set<string>([mockTokens.used]);
  const usedResetTokens = new Set<string>([mockTokens.used]);
  let session = loggedIn;
  let accounts = [...initialAccounts];
  const history = new Map<string, Entry[]>([[mockAccounts[0]!.id, mockEntries]]);
  const usedKeys = new Map<string, { request: string; reply: () => Response }>();
  let transfers = mockEntries.length;
  let passwordEnteredAt = Date.now() - passwordAge;
  let paidOtherAccount = false;
  let payeeChecks = 0;
  let currentPassword: string = mockUser.password;

  return [
    http.get('/api/site', () => HttpResponse.json<GetResponse<'/site'>>({ demo: demo ? { payee: mockPayee } : null })),

    http.post('/api/demo-users', () => {
      if (!demo) {
        return new HttpResponse(null, { status: 404 });
      }
      session = true;
      return new HttpResponse(null, { status: 204, headers: { 'Set-Cookie': csrfCookie } });
    }),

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
      passwordEnteredAt = Date.now();
      return new HttpResponse(null, { status: 204, headers: { 'Set-Cookie': csrfCookie } });
    }),

    http.get('/api/users/me', () => {
      if (!session) {
        return new HttpResponse(null, { status: 401 });
      }
      const { password: _, ...user } = demo ? { ...mockUser, name: 'Demo visitor' } : mockUser;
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
      const all = history.get(found.id) ?? [];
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
      return HttpResponse.json<Account>(account, { status: 201, headers: { Location: `/api/accounts/${account.id}` } });
    }),

    http.post<{ id: string }, PostBody<'/accounts/{id}/test-deposits'>>(
      '/api/accounts/:id/test-deposits',
      async ({ params, request }) => {
        const refused = refuseChange(request);
        if (refused) {
          return refused;
        }
        const { amount } = await request.json();
        if (!Number.isInteger(amount) || amount < 1 || amount > 1_000_000) {
          return new HttpResponse(null, { status: 400 });
        }
        const found = findAccount(params.id);
        if (found instanceof Response) {
          return found;
        }
        transfers += 1;
        addEntry(found.id, amount, { type: 'test_deposit' });
        return amount === lostReplyAmount
          ? HttpResponse.error()
          : HttpResponse.json<Account>(accounts.find((account) => account.id === found.id)!);
      },
    ),

    http.post<never, PostBody<'/payees/check'>>('/api/payees/check', async ({ request }) => {
      const refused = refuseChange(request);
      if (refused) {
        return refused;
      }
      const { sortCode, accountNumber, name } = await request.json();
      if (!/^\d{6}$/.test(sortCode) || !/^\d{8}$/.test(accountNumber) || !name.trim() || name.length > 100) {
        return new HttpResponse(null, { status: 400 });
      }
      payeeChecks += 1;
      if (payeeChecks > 20) {
        return problem(429, 'too_many_attempts');
      }
      const known = [
        { ...mockPayee, id: mockOtherAccountId },
        ...accounts.map((account) => ({ ...account, name: mockUser.name })),
      ];
      const found = known.find((account) => account.sortCode === sortCode && account.accountNumber === accountNumber);
      if (!found) {
        return problem(404, 'account_not_found');
      }
      return HttpResponse.json<PostResponse<'/payees/check'>>({
        accountId: found.id,
        nameCheck: found.name.toLowerCase() === name.trim().toLowerCase() ? 'match' : 'no_match',
      });
    }),

    http.post<never, PostBody<'/transfers'>>('/api/transfers', async ({ request }) => {
      const refused = refuseChange(request);
      if (refused) {
        return refused;
      }
      const key = request.headers.get('Idempotency-Key');
      const body = await request.json();
      const { payeeName, ...details } = body;
      const { fromAccountId, toAccountId, amount, currency } = details;
      if (!key || key.length > 255 || !Number.isInteger(amount) || amount < 1 || amount > 100_000_000) {
        return new HttpResponse(null, { status: 400 });
      }
      if (!uuid.test(fromAccountId) || !uuid.test(toAccountId) || currency !== 'GBP') {
        return new HttpResponse(null, { status: 400 });
      }
      if (payeeName !== undefined && (!payeeName.trim() || payeeName.length > 100)) {
        return new HttpResponse(null, { status: 400 });
      }
      if (fromAccountId === toAccountId) {
        return problem(400, 'same_account');
      }
      const used = usedKeys.get(key);
      if (used) {
        return used.request === JSON.stringify(body) ? used.reply() : problem(422, 'idempotency_key_reused');
      }
      const from = accounts.find((account) => account.id === fromAccountId);
      const toOther = toAccountId === mockOtherAccountId;
      if (!from || !(toOther || accounts.some((account) => account.id === toAccountId))) {
        return problem(404, 'account_not_found');
      }
      if (from.balance < amount) {
        const reply = () => problem(422, 'insufficient_funds');
        usedKeys.set(key, { request: JSON.stringify(body), reply });
        return reply();
      }
      if (!demo && toOther && !paidOtherAccount && Date.now() - passwordEnteredAt >= passwordLifetime) {
        return problem(403, 'reauthentication_required');
      }
      paidOtherAccount ||= toOther;
      transfers += 1;
      addEntry(from.id, -amount, { payeeName: payeeName?.trim() });
      addEntry(toAccountId, amount);
      const transfer = { id: crypto.randomUUID(), ...details, createdAt: new Date().toISOString() };
      const reply = () => HttpResponse.json<Transfer>(transfer, { status: 201 });
      usedKeys.set(key, { request: JSON.stringify(body), reply });
      return amount === lostReplyAmount ? HttpResponse.error() : reply();
    }),

    http.post<never, PostBody<'/sessions/current/reauthentication'>>(
      '/api/sessions/current/reauthentication',
      async ({ request }) => {
        const refused = refuseChange(request);
        if (refused) {
          return refused;
        }
        const { password } = await request.json();
        if (!password.trim() || password.length > 128) {
          return new HttpResponse(null, { status: 400 });
        }
        if (password !== currentPassword) {
          return problem(422, 'password_incorrect');
        }
        passwordEnteredAt = Date.now();
        return new HttpResponse(null, { status: 204 });
      },
    ),

    http.delete('/api/sessions/current', ({ request }) => endSession(request)),
    http.delete('/api/sessions', ({ request }) => endSession(request)),
  ];

  function addEntry(
    accountId: string,
    amount: number,
    { type = 'payment', payeeName }: { type?: Entry['type']; payeeName?: string | undefined } = {},
  ) {
    accounts = accounts.map((account) =>
      account.id === accountId
        ? { ...account, balance: account.balance + amount, availableBalance: account.availableBalance + amount }
        : account,
    );
    const entry = { ...mockEntry(transfers, type, amount, payeeName), createdAt: new Date().toISOString() };
    history.set(accountId, [entry, ...(history.get(accountId) ?? [])]);
  }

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
