import { useState } from 'react';
import { createRoot } from 'react-dom/client';
import { Outcome } from './Outcome';

test('the heading has focus from the moment it appears', async () => {
  vi.stubGlobal('IS_REACT_ACT_ENVIRONMENT', false);
  const container = document.body.appendChild(document.createElement('div'));
  const focusedWhenSeen: boolean[] = [];
  new MutationObserver(() => {
    const heading = container.querySelector('h1');
    if (heading) {
      focusedWhenSeen.push(document.activeElement === heading);
    }
  }).observe(container, { childList: true });
  let finish = () => {};
  function Page() {
    const [finished, setFinished] = useState(false);
    finish = () => setFinished(true);
    return finished ? <Outcome title="Done">Finished</Outcome> : <p>Waiting</p>;
  }
  const root = createRoot(container);
  root.render(<Page />);
  await vi.waitFor(() => expect(container).toHaveTextContent('Waiting'));
  finish();

  await vi.waitFor(() => expect(focusedWhenSeen).toEqual([true]));
  root.unmount();
  container.remove();
  vi.unstubAllGlobals();
});
