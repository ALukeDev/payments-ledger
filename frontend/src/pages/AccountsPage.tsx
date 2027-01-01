import { useTranslation } from 'react-i18next';
import { Link, useLocation } from 'react-router';
import { useCurrentUser } from '../auth';
import { formatMoney } from '../money';
import { useAccounts, type Account } from '../queries';
import { useVaultsReady } from '../vaults/support';

export type AccountsState = { opened: string; userId: string } | null;

export function AccountsPage() {
  const { t } = useTranslation();
  const user = useCurrentUser();
  const state = useLocation().state as AccountsState;
  const opened = state?.userId === user.id ? state.opened : null;
  const { data: accounts, isError, isFetching, refetch } = useAccounts();
  const vaultsReady = useVaultsReady();

  return (
    <>
      <h1>{t('accounts.title')}</h1>
      <div role="status">
        {opened && (
          <p className="message" data-tone="success">
            {t('accounts.opened', { name: opened })}
          </p>
        )}
        {!accounts && !isError && <p>{t('accounts.loading')}</p>}
        {isError && (
          <p className="message" data-tone="error">
            {accounts ? t('accounts.outOfDate') : t('accounts.unavailable')}
          </p>
        )}
      </div>
      {isError && (
        <p>
          <button type="button" disabled={isFetching} onClick={() => void refetch()}>
            {t('accounts.retry')}
          </button>
        </p>
      )}
      {accounts && <AccountList accounts={accounts} />}
      {accounts && (
        <p className="actions">
          {accounts.length >= 1 && (
            <Link className="button" to="/pay-someone">
              {t('accounts.paySomeone')}
            </Link>
          )}
          {accounts.length >= 2 && (
            <Link className="button secondary" to="/move-money">
              {t('accounts.moveMoney')}
            </Link>
          )}
          <Link className={accounts.length >= 1 ? 'button secondary' : 'button'} to="/accounts/new">
            {t('accounts.open')}
          </Link>
        </p>
      )}
      {accounts && vaultsReady && (
        <p>
          <Link to="/vaults">{t('accounts.seeVaults')}</Link>
        </p>
      )}
    </>
  );
}

function AccountList({ accounts }: { accounts: Account[] }) {
  const { t, i18n } = useTranslation();
  if (accounts.length === 0) {
    return <p>{t('accounts.none')}</p>;
  }
  return (
    <ul className="rows">
      {accounts.map((account) => (
        <li key={account.id}>
          <Link to={`/accounts/${account.id}`}>{account.name}</Link>
          <span className="amount">{formatMoney(account.balance, account.currency, i18n.language)}</span>
        </li>
      ))}
    </ul>
  );
}
