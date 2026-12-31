import { QueryClientProvider } from '@tanstack/react-query';
import { useCallback, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, Outlet, useLoaderData, useLocation, useNavigate, useRevalidator } from 'react-router';
import { del } from '../api/client';
import type { CurrentUser } from '../auth';
import { forgetPayment, usePendingPaymentPage } from '../payments/pendingPayment';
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
  const [logOutToConfirm, setLogOutToConfirm] = useState<'here' | 'everywhere' | null>(null);
  const unresolvedPaymentPage = usePendingPaymentPage(user.id);
  const onPaymentPage = useLocation().pathname === unresolvedPaymentPage;

  function askToLogOut(where: 'here' | 'everywhere') {
    if (unresolvedPaymentPage) {
      setLogOutToConfirm(where);
    } else {
      void logOut(where);
    }
  }

  async function logOut(where: 'here' | 'everywhere') {
    setLogOutToConfirm(null);
    setBusy(true);
    setError('');
    const result = await del(where === 'here' ? '/sessions/current' : '/sessions');
    if (result.kind === 'ok' || (result.kind === 'problem' && result.status === 401)) {
      forgetPayment();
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
          <button type="button" disabled={busy} onClick={() => askToLogOut('here')}>
            {t('signedIn.logOut')}
          </button>
          <button type="button" className="secondary" disabled={busy} onClick={() => askToLogOut('everywhere')}>
            {t('signedIn.logOutEverywhere')}
          </button>
        </div>
        <div role="status">
          {error && <p className="message" data-tone="error">{error}</p>}
          {unresolvedPaymentPage && logOutToConfirm && <p className="message">{t('signedIn.paymentUnresolved')}</p>}
        </div>
        {unresolvedPaymentPage && logOutToConfirm && (
          <div className="actions">
            <button type="button" onClick={() => void logOut(logOutToConfirm)}>
              {t('signedIn.logOutAnyway')}
            </button>
            <button type="button" className="secondary" onClick={() => setLogOutToConfirm(null)}>
              {t('signedIn.stay')}
            </button>
          </div>
        )}
        {!onPaymentPage && unresolvedPaymentPage && (
          <p className="message">
            {t('signedIn.paymentWaiting')} <Link to={unresolvedPaymentPage}>{t('signedIn.checkPayment')}</Link>
          </p>
        )}
      </header>
      <QueryClientProvider client={queryClient}>
        <Outlet />
      </QueryClientProvider>
    </>
  );
}
