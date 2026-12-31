import { useEffect } from 'react';

const channel = new BroadcastChannel('session');

export function tellOtherTabs(): void {
  channel.postMessage('changed');
}

export function useSessionChangedElsewhere(onChange: () => void): void {
  useEffect(() => {
    channel.addEventListener('message', onChange);
    return () => channel.removeEventListener('message', onChange);
  }, [onChange]);
}
