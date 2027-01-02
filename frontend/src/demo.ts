import { useEffect, useState } from 'react';
import { get, type GetResponse } from './api/client';

export type Demo = NonNullable<GetResponse<'/site'>['demo']>;

export function useDemo(): Demo | null {
  const [demo, setDemo] = useState<Demo | null>(null);
  useEffect(() => {
    const leaving = new AbortController();
    get('/site', { signal: leaving.signal }).then(
      (result) => {
        if (result.kind === 'ok' && !leaving.signal.aborted) {
          setDemo(result.body.demo);
        }
      },
      () => undefined,
    );
    return () => leaving.abort();
  }, []);
  return demo;
}
