import { QueryClientProvider } from '@tanstack/react-query';
import { useCallback, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Outlet, useLoaderData, useNavigate, useRevalidator } from 'react-router';
import { del } from '../api/client';
import type { CurrentUser } from '../auth';
import { createQueryClient } from '../queries';
import { tellOtherTabs, useSessionChangedElsewhere } from '../sessionChanges';
import type { LogInState } from './LogInPage';

export function SignedInLayout() {
  const user = useLoaderData<CurrentUser>();
  const { revalidate } = useRevalidator();
  useSessionChangedElsewhere(useCallback(() => void revalidate(), [revalidate]));
  return <SignedIn key={user.id} user={user} />;
}

function SignedIn({ user }: { user: CurrentUser }) {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const [queryClient] = useState(() => createQueryClient(() => void navigate('/login', { replace: true })));
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  async function logOut(where: 'here' | 'everywhere') {
    setBusy(true);
    setError('');
    const result = await del(where === 'here' ? '/sessions/current' : '/sessions');
    if (result.kind === 'ok' || (result.kind === 'problem' && result.status === 401)) {
      tellOtherTabs();
      await navigate('/login', { replace: true, state: { loggedOut: where } satisfies LogInState });
      return;
    }
    setBusy(false);
    setError(t('signedIn.logOutFailed'));
  }

  return (
    <>
      <header className="signed-in">
        <p>{t('signedIn.greeting', { name: user.name })}</p>
        <div className="actions">
          <button type="button" disabled={busy} onClick={() => void logOut('here')}>
            {t('signedIn.logOut')}
          </button>
          <button type="button" className="secondary" disabled={busy} onClick={() => void logOut('everywhere')}>
            {t('signedIn.logOutEverywhere')}
          </button>
        </div>
        <div role="status">{error && <p className="message" data-tone="error">{error}</p>}</div>
      </header>
      <QueryClientProvider client={queryClient}>
        <Outlet />
      </QueryClientProvider>
    </>
  );
}
