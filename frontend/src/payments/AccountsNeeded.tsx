import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import { useAccounts, type Account } from '../queries';
import { BackLink, useVaultParam } from './BackLink';

type Props = {
  title: string;
  atLeast: number;
  tooFew: string;
  children: (accounts: Account[], notice: ReactNode) => ReactNode;
};

export function AccountsNeeded({ title, atLeast, tooFew, children }: Props) {
  const { t } = useTranslation();
  const vault = useVaultParam();
  const { data: accounts, isError, isFetching, refetch } = useAccounts();

  if (accounts && accounts.length >= atLeast) {
    return children(
      accounts,
      <div role="status">
        {isError && (
          <p className="message" data-tone="error">
            {t('accounts.outOfDate')}
          </p>
        )}
      </div>,
    );
  }
  return (
    <>
      <h1>{title}</h1>
      <div role="status">
        {!accounts && !isError && <p>{t('accounts.loading')}</p>}
        {!accounts && isError && (
          <p className="message" data-tone="error">
            {t('accounts.unavailable')}
          </p>
        )}
      </div>
      {!accounts && isError && (
        <p>
          <button type="button" disabled={isFetching} onClick={() => void refetch()}>
            {t('accounts.retry')}
          </button>
        </p>
      )}
      {accounts && (
        <>
          <p>{tooFew}</p>
          <p>
            <Link className="button" to="/accounts/new">
              {t('accounts.open')}
            </Link>
          </p>
        </>
      )}
      <p>
        <BackLink vault={vault} />
      </p>
    </>
  );
}
