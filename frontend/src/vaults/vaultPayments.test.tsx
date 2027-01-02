import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { createHandlers, mockAccounts, mockUser } from '../mocks/handlers';
import { problem } from '../mocks/contract';
import { renderAt } from '../test/render';
import { server } from '../test/setup';

const scene = vi.hoisted(() => ({ carried: [] as (number | null)[], balancesWhileCarrying: new Set<number | null>() }));

vi.mock('./scene/Scene', () => ({
  enteringTime: 0,
  Scene: ({ balance, carried, onGone }: { balance: number | null; carried: number | null; onGone: () => void }) => {
    scene.carried.push(carried);
    if (carried !== null) {
      scene.balancesWhileCarrying.add(balance);
    }
    return <button onClick={onGone}>The dwarf has gone</button>;
  },
}));

const [current, holiday] = mockAccounts;
const vault = `/vaults/${current!.id}`;
const sentMessage = '£25.50 moved from Current account to Holiday fund.';
let reduced = false;

beforeAll(() => {
  vi.stubGlobal('WebGL2RenderingContext', class {});
  vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue({ getExtension: () => null } as never);
  vi.stubGlobal('matchMedia', () => ({ matches: reduced }));
});
beforeEach(() => {
  sessionStorage.clear();
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'], shouldAdvanceTime: true });
  reduced = false;
  scene.carried = [];
  scene.balancesWhileCarrying.clear();
  server.use(...createHandlers({ loggedIn: true }));
});
afterEach(() => vi.useRealTimers());
afterAll(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

async function moveMoneyFromVault(amount = '25.50') {
  const page = renderAt(vault);
  const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
  await user.click(await screen.findByRole('link', { name: 'Move money' }));
  expect(await screen.findByLabelText('From')).toHaveValue(current!.id);
  await user.selectOptions(screen.getByLabelText('To'), holiday!.id);
  await user.type(screen.getByLabelText('Amount'), amount);
  await user.click(screen.getByRole('button', { name: 'Continue' }));
  await user.click(await screen.findByRole('button', { name: 'Move money' }));
  return { ...page, user };
}

test('a confirmed payment returns to the vault, where a dwarf carries it out', async () => {
  const { user, router } = await moveMoneyFromVault();
  expect(await screen.findByText(sentMessage)).toHaveFocus();
  expect(router.state.location.pathname).toBe(vault);
  expect(await screen.findByText('£1,209.06')).toBeVisible();
  expect([...scene.balancesWhileCarrying]).toEqual([120906]);
  expect(scene.carried.at(-1)).toBe(2550);

  await user.click(screen.getByRole('button', { name: 'The dwarf has gone' }));
  expect(scene.carried.at(-1)).toBeNull();
  expect(screen.queryByRole('button', { name: 'Skip the walk' })).not.toBeInTheDocument();
  expect(screen.getByText(sentMessage)).toBeVisible();
});

test('the walk can be skipped', async () => {
  const { user } = await moveMoneyFromVault();
  await user.click(await screen.findByRole('button', { name: 'Skip the walk' }));
  expect(scene.carried.at(-1)).toBeNull();
  expect(screen.getByRole('heading', { name: 'Current account' })).toHaveFocus();
});

test('a payment is never carried twice', async () => {
  const { user, unmount } = await moveMoneyFromVault();
  await screen.findByRole('button', { name: 'Skip the walk' });
  await user.click(screen.getByRole('link', { name: 'Back to the hall' }));
  scene.carried = [];
  await user.click(await screen.findByRole('link', { name: /Current account/ }));
  await screen.findByRole('heading', { name: 'Current account' });
  expect(screen.queryByText(sentMessage)).not.toBeInTheDocument();

  unmount();
  renderAt(vault);
  await screen.findByRole('heading', { name: 'Current account' });
  expect(screen.queryByText(sentMessage)).not.toBeInTheDocument();
  expect(scene.carried.every((carried) => carried === null)).toBe(true);
});

test('with less motion, the payment is confirmed in words alone', async () => {
  reduced = true;
  await moveMoneyFromVault();
  expect(await screen.findByText(sentMessage)).toHaveFocus();
  expect(await screen.findByText('£1,209.06')).toBeVisible();
  expect(scene.carried.every((carried) => carried === null)).toBe(true);
  expect(screen.queryByRole('button', { name: 'Skip the walk' })).not.toBeInTheDocument();
});

test('a dwarf sets off only once the bank has confirmed', async () => {
  let attempts = 0;
  server.use(
    http.post('/api/transfers', () => {
      attempts += 1;
      return attempts === 1 ? HttpResponse.error() : undefined;
    }),
  );
  await moveMoneyFromVault();
  expect(await screen.findByRole('heading', { name: 'Checking your payment' })).toBeVisible();
  expect(scene.carried.every((carried) => carried === null)).toBe(true);
  await vi.advanceTimersByTimeAsync(1_000);
  expect(await screen.findByText(sentMessage)).toBeVisible();
});

test('a refused payment sends no dwarf, and leads back to the vault', async () => {
  server.use(http.post('/api/transfers', () => problem(409, 'insufficient_funds')));
  const { user } = await moveMoneyFromVault();
  await screen.findByRole('heading', { name: "Your money hasn't moved" });
  await user.click(screen.getByRole('link', { name: 'Back to the vault' }));
  expect(await screen.findByText('£1,234.56')).toBeVisible();
  expect(scene.carried.every((carried) => carried === null)).toBe(true);
});

test('a payment interrupted by a refresh still returns to its vault', async () => {
  sessionStorage.setItem(
    'pendingPayment',
    JSON.stringify({
      body: { fromAccountId: current!.id, toAccountId: holiday!.id, amount: 2550, currency: 'GBP' },
      fromName: 'Current account',
      toName: 'Holiday fund',
      page: '/move-money',
      fromVault: true,
      userId: mockUser.id,
      key: crypto.randomUUID(),
      createdAt: Date.now(),
    }),
  );
  const { router } = renderAt('/move-money');
  expect(await screen.findByText(sentMessage)).toBeVisible();
  expect(router.state.location.pathname).toBe(vault);
});

test('the book still confirms its own payments in the book', async () => {
  const { user } = renderAt('/move-money');
  await user.selectOptions(await screen.findByLabelText('From'), current!.id);
  await user.selectOptions(screen.getByLabelText('To'), holiday!.id);
  await user.type(screen.getByLabelText('Amount'), '1');
  await user.click(screen.getByRole('button', { name: 'Continue' }));
  await user.click(await screen.findByRole('button', { name: 'Move money' }));
  expect(await screen.findByRole('heading', { name: 'Your money has moved' })).toBeVisible();
});

test('paying someone starts from the vault too', async () => {
  const { user } = renderAt(vault);
  const pay = await screen.findByRole('navigation', { name: 'Send money from this vault' });
  await user.click(within(pay).getByRole('link', { name: 'Pay someone' }));
  expect(await screen.findByLabelText('From')).toHaveValue(current!.id);
  expect(screen.getByRole('link', { name: 'Back to the vault' })).toHaveAttribute('href', vault);
});
