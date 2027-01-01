import { act, fireEvent, screen } from '@testing-library/react';
import { createHandlers, mockAccounts } from '../mocks/handlers';
import { renderAt } from '../test/render';
import { server } from '../test/setup';

const scene = vi.hoisted(() => ({ props: null as null | Record<string, unknown> }));

vi.mock('./scene/Scene', () => ({
  enteringTime: 1_400,
  Scene: (props: { accounts: number; onChoose: (door: number) => void }) => {
    scene.props = props;
    return Array.from({ length: props.accounts + 1 }, (_, door) => (
      <button key={door} onClick={() => props.onChoose(door)}>{`Door ${door}`}</button>
    ));
  },
}));

let reduced = false;

beforeAll(() => {
  vi.stubGlobal('WebGL2RenderingContext', class {});
  vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue({ getExtension: () => null } as never);
  vi.stubGlobal('matchMedia', () => ({ matches: reduced }));
});
beforeEach(() => {
  reduced = false;
  server.use(...createHandlers({ loggedIn: true }));
});
afterEach(() => vi.useRealTimers());
afterAll(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

test('the book offers the vaults once they have downloaded', async () => {
  const { user } = renderAt('/');
  await user.click(await screen.findByRole('link', { name: 'See your vaults in 3D' }));
  expect(await screen.findByRole('button', { name: 'Door 0' })).toBeVisible();
  expect(scene.props).toMatchObject({ accounts: 2, balance: null });
});

test.each(['a door in the scene', 'the link below it'])('pressing %s walks in, then shows that vault', async (pressed) => {
  const { router } = renderAt('/vaults');
  await screen.findByRole('button', { name: 'Door 1' });
  vi.useFakeTimers();
  fireEvent.click(
    pressed === 'a door in the scene'
      ? screen.getByRole('button', { name: 'Door 1' })
      : screen.getByRole('link', { name: 'Holiday fund £50.00' }),
  );
  expect(scene.props).toMatchObject({ entering: 1 });
  expect(router.state.location.pathname).toBe('/vaults');

  await act(() => vi.advanceTimersByTimeAsync(1_400));
  expect(router.state.location.pathname).toBe(`/vaults/${mockAccounts[1]!.id}`);
  expect(scene.props).toMatchObject({ entering: null, balance: mockAccounts[1]!.balance });
  expect(screen.getByRole('heading', { name: 'Holiday fund' })).toHaveFocus();
});

test('the blocked doorway leads to opening an account', async () => {
  const { user } = renderAt('/vaults');
  await user.click(await screen.findByRole('button', { name: 'Door 2' }));
  expect(await screen.findByRole('heading', { name: 'Open an account' })).toBeVisible();
});

test('someone who prefers less motion goes straight in', async () => {
  reduced = true;
  const { user } = renderAt('/vaults');
  await user.click(await screen.findByRole('button', { name: 'Door 0' }));
  expect(screen.getByRole('heading', { name: 'Current account' })).toHaveFocus();
});

test('leaving during the walk does not bring the user back', async () => {
  const { router } = renderAt('/vaults');
  await screen.findByRole('button', { name: 'Door 0' });
  vi.useFakeTimers();
  fireEvent.click(screen.getByRole('button', { name: 'Door 0' }));
  fireEvent.click(screen.getByRole('link', { name: 'Back to the book' }));
  await act(() => vi.advanceTimersByTimeAsync(3_000));
  expect(router.state.location.pathname).toBe('/');
});
