import { render, screen, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { StrictMode } from 'react';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { createHandlers, lostReplyAmount, mockAccounts, mockOtherAccountId, mockUser } from '../mocks/handlers';
import { problem } from '../mocks/contract';
import { routes } from '../routes';
import { shownDetails } from '../test/details';
import { renderAt } from '../test/render';
import { server } from '../test/setup';

type Sent = { key: string | null; body: unknown };

const hour = 60 * 60 * 1000;
const body = { fromAccountId: mockAccounts[0]!.id, toAccountId: mockAccounts[1]!.id, amount: 2550, currency: 'GBP' };

beforeEach(() => {
  sessionStorage.clear();
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout', 'Date'], shouldAdvanceTime: true });
});

afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
  sessionStorage.clear();
});

function recordPayments(reply?: (attempt: number) => Response | undefined) {
  const sent: Sent[] = [];
  server.use(
    http.post('/api/transfers', async ({ request }) => {
      sent.push({ key: request.headers.get('Idempotency-Key'), body: await request.clone().json() });
      return reply?.(sent.length);
    }),
    ...createHandlers({ loggedIn: true }),
  );
  return sent;
}

function savePayment(changes: object = {}) {
  sessionStorage.setItem(
    'pendingPayment',
    JSON.stringify({
      body,
      fromName: 'Current account',
      toName: 'Holiday fund',
      userId: mockUser.id,
      key: 'saved-key',
      createdAt: Date.now(),
      ...changes,
    }),
  );
}

async function fillIn(amount: string) {
  const page = renderAt('/');
  await page.user.click(await screen.findByRole('link', { name: 'Move money' }));
  await page.user.selectOptions(await screen.findByLabelText('From'), mockAccounts[0]!.id);
  await page.user.selectOptions(screen.getByLabelText('To'), mockAccounts[1]!.id);
  await page.user.type(screen.getByLabelText('Amount'), amount);
  await page.user.click(screen.getByRole('button', { name: 'Continue' }));
  return page;
}

async function moveMoney(amount: string) {
  const page = await fillIn(amount);
  await page.user.click(await screen.findByRole('button', { name: 'Move money' }));
  return page;
}

const noReply = () => HttpResponse.error();
const sentHeading = () => screen.findByRole('heading', { name: 'Your money has moved' });

test('moves money once and shows the new balances', async () => {
  const sent = recordPayments();
  const { user } = await moveMoney('25.50');

  expect(await sentHeading()).toHaveFocus();
  expect(screen.getByText('£25.50 moved from Current account to Holiday fund.')).toBeVisible();
  expect(sent).toEqual([{ key: expect.stringMatching(/^[0-9a-f-]{36}$/), body }]);
  expect(sessionStorage).toHaveLength(0);

  await user.click(screen.getByRole('link', { name: 'Back to your accounts' }));
  expect(await screen.findByText('£1,209.06')).toBeVisible();
  expect(screen.getByText('£75.50')).toBeVisible();
});

test('balances from before the payment are not shown after it', async () => {
  recordPayments();
  const { user } = await moveMoney('25.50');
  await sentHeading();
  server.use(http.get('/api/accounts', noReply));
  await user.click(screen.getByRole('link', { name: 'Back to your accounts' }));

  expect(await screen.findByRole('button', { name: 'Try again' })).toBeVisible();
  expect(screen.queryByText('£1,234.56')).not.toBeInTheDocument();
});

test('nothing is sent before the user confirms', async () => {
  const sent = recordPayments();
  const { user } = await fillIn('25.50');

  expect(await screen.findByRole('heading', { name: 'Check the details' })).toHaveFocus();
  expect(shownDetails()).toEqual({ Amount: '£25.50', From: 'Current account', To: 'Holiday fund' });
  await user.click(screen.getByRole('button', { name: 'Change' }));
  expect(await screen.findByLabelText('Amount')).toHaveValue('25.50');
  expect(sent).toHaveLength(0);
});

test('the payment is saved before it is sent', async () => {
  let savedWhenSent: string | null = null;
  recordPayments(() => {
    savedWhenSent = sessionStorage.getItem('pendingPayment');
    return undefined;
  });
  await moveMoney('25.50');

  await sentHeading();
  expect(JSON.parse(savedWhenSent!)).toMatchObject({ body, userId: mockUser.id });
});

test('nothing is sent if the payment cannot be saved', async () => {
  const sent = recordPayments();
  const { user } = await fillIn('25.50');
  vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
    throw new DOMException('full', 'QuotaExceededError');
  });
  await user.click(await screen.findByRole('button', { name: 'Move money' }));

  expect(await screen.findByText(/we haven't sent it/)).toBeVisible();
  expect(sent).toHaveLength(0);
});

test('an amount that cannot be read is explained', async () => {
  recordPayments();
  await fillIn('1.234');

  expect(await screen.findByText('Enter an amount in pounds, such as 25 or 25.50.')).toBeVisible();
  expect(screen.getByLabelText('Amount')).toHaveFocus();
});

test('the same account cannot be chosen twice', async () => {
  recordPayments();
  const { user } = renderAt('/move-money');
  await user.selectOptions(await screen.findByLabelText('To'), mockAccounts[1]!.id);
  await user.selectOptions(screen.getByLabelText('From'), mockAccounts[1]!.id);

  expect(screen.getByLabelText('To')).toHaveValue('');
  expect(within(screen.getByLabelText('To')).queryByRole('option', { name: /Holiday fund/ })).not.toBeInTheDocument();
});

test('one account is not enough', async () => {
  server.use(...createHandlers({ loggedIn: true, accounts: mockAccounts.slice(0, 1) }));
  renderAt('/move-money');

  expect(await screen.findByText('You need two accounts to move money between them.')).toBeVisible();
});

test('a payment whose reply was lost is repeated with the same key and moves money once', async () => {
  const sent = recordPayments();
  const { user } = await moveMoney(String(lostReplyAmount / 100));

  expect(await screen.findByRole('heading', { name: 'Checking your payment' })).toHaveFocus();
  for (let attempt = 0; attempt < 5; attempt++) {
    await vi.advanceTimersByTimeAsync(15_000);
  }
  await sentHeading();
  expect(sent.length).toBeGreaterThan(1);
  expect(new Set(sent.map(({ key }) => key)).size).toBe(1);

  await user.click(screen.getByRole('link', { name: 'Back to your accounts' }));
  expect(await screen.findByText('£1,221.43')).toBeVisible();
});

test.each([
  ['no reply', noReply],
  ['a 503', () => new HttpResponse(null, { status: 503 })],
  ['a 403', () => new HttpResponse(null, { status: 403 })],
  ['a 429', () => problem(429, 'too_many_attempts')],
])('%s is never shown as a failure', async (_, reply) => {
  const sent = recordPayments((attempt) => (attempt === 1 ? reply() : undefined));
  await moveMoney('25.50');

  expect(await screen.findByRole('heading', { name: 'Checking your payment' })).toBeVisible();
  expect(screen.queryByText("Your money hasn't moved")).not.toBeInTheDocument();
  await vi.advanceTimersByTimeAsync(1_000);
  await sentHeading();
  expect(sent[1]).toEqual(sent[0]);
});

test('a reply that takes too long is checked, not waited for', async () => {
  const timeout = new AbortController();
  const limit = vi.spyOn(AbortSignal, 'timeout').mockReturnValueOnce(timeout.signal);
  let attempts = 0;
  server.use(
    http.post('/api/transfers', async () => {
      attempts += 1;
      return attempts === 1 ? new Promise<Response>(() => {}) : undefined;
    }),
    ...createHandlers({ loggedIn: true }),
  );
  await moveMoney('25.50');
  await vi.waitFor(() => expect(attempts).toBe(1));
  expect(limit).toHaveBeenCalledWith(15_000);
  timeout.abort(new DOMException('too slow', 'TimeoutError'));

  expect(await screen.findByRole('heading', { name: 'Checking your payment' })).toBeVisible();
  await vi.advanceTimersByTimeAsync(1_000);
  await sentHeading();
});

test('checking pauses, then continues with the same key', async () => {
  const sent = recordPayments((attempt) => (attempt <= 6 ? noReply() : undefined));
  const { user } = await moveMoney('25.50');
  await screen.findByRole('heading', { name: 'Checking your payment' });
  for (let attempt = 0; attempt < 6; attempt++) {
    await vi.advanceTimersByTimeAsync(15_000);
  }

  await user.click(await screen.findByRole('button', { name: 'Check again' }));
  await sentHeading();
  expect(sent).toHaveLength(7);
  expect(new Set(sent.map(({ key }) => key)).size).toBe(1);
});

test('too little money is a definite answer, and trying again uses a new key', async () => {
  const sent = recordPayments();
  const { user } = await moveMoney('5000');

  expect(await screen.findByRole('heading', { name: "Your money hasn't moved" })).toHaveFocus();
  expect(screen.getByText("There isn't enough money in Current account.")).toBeVisible();
  expect(sessionStorage).toHaveLength(0);

  await user.click(screen.getByRole('button', { name: 'Start again' }));
  await user.selectOptions(await screen.findByLabelText('From'), mockAccounts[0]!.id);
  await user.selectOptions(screen.getByLabelText('To'), mockAccounts[1]!.id);
  await user.type(screen.getByLabelText('Amount'), '1');
  await user.click(screen.getByRole('button', { name: 'Continue' }));
  await user.click(await screen.findByRole('button', { name: 'Move money' }));
  await sentHeading();
  expect(sent[1]!.key).not.toBe(sent[0]!.key);
});

test('a refusal on the first attempt means nothing moved', async () => {
  recordPayments(() => problem(404, 'account_not_found'));
  await moveMoney('25.50');

  expect(await screen.findByRole('heading', { name: "Your money hasn't moved" })).toBeVisible();
  expect(sessionStorage).toHaveLength(0);
});

test('a refusal after a lost reply does not claim that nothing moved', async () => {
  recordPayments((attempt) => (attempt === 1 ? noReply() : problem(404, 'account_not_found')));
  await moveMoney('25.50');
  await screen.findByRole('heading', { name: 'Checking your payment' });
  await vi.advanceTimersByTimeAsync(1_000);

  expect(await screen.findByRole('heading', { name: "We can't tell whether this payment was sent" })).toHaveFocus();
});

test('a saved payment is checked before another can be sent', async () => {
  savePayment();
  const sent = recordPayments();
  renderAt('/move-money');

  await sentHeading();
  expect(sent).toEqual([{ key: 'saved-key', body }]);
});

test('other pages point to a payment that is still unresolved', async () => {
  savePayment();
  recordPayments();
  const { user } = renderAt('/');

  await user.click(await screen.findByRole('link', { name: 'Check it now' }));
  await sentHeading();
  expect(screen.queryByText("We're still checking a payment.")).not.toBeInTheDocument();
});

test('a payment to someone else is picked up on its own page', async () => {
  savePayment({ page: '/pay-someone' });
  recordPayments();
  const { user, router } = renderAt('/');

  await user.click(await screen.findByRole('link', { name: 'Check it now' }));
  await sentHeading();
  expect(router.state.location.pathname).toBe('/pay-someone');
});

test.each([
  ['12 hours old', () => Date.now() - 12 * hour],
  ['dated in the future', () => Date.now() + hour],
])('a saved payment %s is not sent', async (_, createdAt) => {
  savePayment({ createdAt: createdAt() });
  const sent = recordPayments();
  const { user, router } = renderAt('/move-money');

  await user.click(await screen.findByRole('link', { name: 'Check the history of Current account' }));
  expect(router.state.location.pathname).toBe(`/accounts/${body.fromAccountId}`);
  expect(sent).toHaveLength(0);
  expect(sessionStorage).toHaveLength(0);
});

test("another user's saved payment is discarded without being sent", async () => {
  savePayment({ userId: '0190f7a2-6c1e-7b3c-9a4d-ffffffffffff' });
  const sent = recordPayments();
  renderAt('/move-money');

  expect(await screen.findByLabelText('Amount')).toBeVisible();
  expect(sent).toHaveLength(0);
  expect(sessionStorage).toHaveLength(0);
});

test('a session that ends keeps the payment and continues it after login', async () => {
  const sent = recordPayments((attempt) => (attempt === 1 ? new HttpResponse(null, { status: 401 }) : undefined));
  const { user } = await moveMoney('25.50');

  await user.type(await screen.findByLabelText('Email address'), mockUser.email);
  await user.type(screen.getByLabelText('Password'), mockUser.password);
  await user.click(screen.getByRole('button', { name: 'Log in' }));
  await user.click(await screen.findByRole('link', { name: 'Check it now' }));
  await sentHeading();
  expect(sent[1]).toEqual(sent[0]);
});

test('logging out warns about an unresolved payment, then clears it', async () => {
  savePayment();
  recordPayments();
  const { user } = renderAt('/');

  await user.click(await screen.findByRole('button', { name: 'Log out' }));
  expect(await screen.findByText(/We don't know yet whether your last payment was sent/)).toBeVisible();
  await user.click(screen.getByRole('button', { name: 'Stay logged in' }));
  expect(sessionStorage).toHaveLength(1);

  await user.click(screen.getByRole('button', { name: 'Log out' }));
  await user.click(await screen.findByRole('button', { name: 'Log out anyway' }));
  expect(await screen.findByText("You've logged out.")).toBeVisible();
  expect(sessionStorage).toHaveLength(0);
});

test('development mode, which runs effects twice, sends once', async () => {
  savePayment();
  const sent = recordPayments();
  const router = createMemoryRouter(routes, { initialEntries: ['/move-money'] });
  render(
    <StrictMode>
      <RouterProvider router={router} />
    </StrictMode>,
  );

  await sentHeading();
  expect(sent).toHaveLength(1);
});

test('the logout warning goes away once the payment is resolved', async () => {
  let release: () => void = () => {};
  server.use(
    http.post('/api/transfers', async () => {
      await new Promise<void>((resolve) => (release = resolve));
    }),
    ...createHandlers({ loggedIn: true }),
  );
  const { user } = await moveMoney('25.50');
  await user.click(screen.getByRole('button', { name: 'Log out' }));
  expect(await screen.findByRole('button', { name: 'Log out anyway' })).toBeVisible();

  release();
  await sentHeading();
  expect(screen.queryByRole('button', { name: 'Log out anyway' })).not.toBeInTheDocument();
});

describe('paying someone new without a recent password', () => {
  const newPayee = { body: { ...body, toAccountId: mockOtherAccountId }, toName: 'Grace' };
  const passwordHeading = () => screen.findByRole('heading', { name: 'Enter your password again' });

  function pay(...extra: Parameters<typeof server.use>) {
    savePayment(newPayee);
    const sent: Sent[] = [];
    server.use(
      http.post('/api/transfers', async ({ request }) => {
        sent.push({ key: request.headers.get('Idempotency-Key'), body: await request.clone().json() });
      }),
      ...extra,
      ...createHandlers({ loggedIn: true, passwordAge: hour }),
    );
    return { sent, ...renderAt('/move-money') };
  }

  async function enter(user: ReturnType<typeof renderAt>['user'], password: string) {
    await user.type(await screen.findByLabelText('Password'), password);
    await user.click(screen.getByRole('button', { name: 'Continue' }));
  }

  test('asks for the password, then sends the same payment', async () => {
    const { sent, user } = pay();

    expect(await passwordHeading()).toHaveFocus();
    expect(screen.getByText(/Nothing has been sent yet\. Enter your password to send £25\.50/)).toBeVisible();
    await enter(user, mockUser.password);

    expect(await sentHeading()).toHaveFocus();
    expect(sent).toHaveLength(2);
    expect(sent[1]).toEqual(sent[0]);
    expect(sessionStorage).toHaveLength(0);
  });

  test('the payment is saved again before it is sent', async () => {
    const saved: (string | null)[] = [];
    const { user } = pay(
      http.post('/api/transfers', () => {
        saved.push(sessionStorage.getItem('pendingPayment'));
      }),
    );
    await enter(user, mockUser.password);

    await sentHeading();
    expect(JSON.parse(saved[1]!)).toMatchObject({ key: 'saved-key' });
  });

  test('nothing is sent if the payment cannot be saved again', async () => {
    const { sent, user } = pay();
    await passwordHeading();
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new DOMException('full', 'QuotaExceededError');
    });
    await enter(user, mockUser.password);

    expect(await screen.findByText(/we haven't sent it/)).toBeVisible();
    expect(sent).toHaveLength(1);
  });

  test('a wrong password can be corrected', async () => {
    const { sent, user } = pay();
    await enter(user, 'wrong');

    expect(await screen.findByText("That password isn't right. Try again.")).toBeVisible();
    expect(screen.getByLabelText('Password')).toHaveFocus();
    expect(screen.getByLabelText('Password')).toHaveValue('');
    expect(sent).toHaveLength(1);
    await enter(user, mockUser.password);
    await sentHeading();
  });

  test('choosing not to send leaves nothing behind', async () => {
    const { sent, user } = pay();
    await user.click(await screen.findByRole('button', { name: "Don't send" }));

    expect(await screen.findByLabelText('Amount')).toBeVisible();
    expect(sent).toHaveLength(1);
    expect(sessionStorage).toHaveLength(0);
  });

  test('logging out does not warn, because nothing was sent', async () => {
    const { user } = pay();
    await passwordHeading();
    await user.click(screen.getByRole('button', { name: 'Log out' }));

    expect(await screen.findByText("You've logged out.")).toBeVisible();
  });

  test.each([
    ['too many attempts', () => problem(429, 'too_many_attempts'), 'Too many attempts. Wait a few minutes and try again.'],
    ['no reply', noReply, "We couldn't reach the bank to check your password. Try again."],
  ])('%s is explained', async (_, reply, message) => {
    const { sent, user } = pay(http.post('/api/sessions/current/reauthentication', reply));
    await enter(user, mockUser.password);

    expect(await screen.findByText(message)).toBeVisible();
    expect(sent).toHaveLength(1);
  });

  test('a session that has ended leads to the login page', async () => {
    const { user } = pay(
      http.post('/api/sessions/current/reauthentication', () => new HttpResponse(null, { status: 401 })),
    );
    await enter(user, mockUser.password);

    expect(await screen.findByRole('heading', { name: 'Log in' })).toBeVisible();
  });
});
