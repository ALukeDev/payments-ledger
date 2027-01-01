import { useEffect, useRef } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, useParams } from 'react-router';
import { formatDateTime } from '../dates';
import { formatMoney } from '../money';
import { formatSortCode } from '../payments/accountNumbers';
import { isAccountMissing, useAccount, useEntries, type Entry } from '../queries';
import { Outcome } from './Outcome';

export function AccountPage() {
  const { accountId = '' } = useParams();
  return <AccountDetails key={accountId} accountId={accountId} />;
}

function AccountDetails({ accountId }: { accountId: string }) {
  const { t, i18n } = useTranslation();
  const account = useAccount(accountId);
  const history = useEntries(accountId);

  if (isAccountMissing(account.error)) {
    return (
      <Outcome title={t('account.missingTitle')} tone="error">
        <p>{t('account.missing')}</p>
        <p className="actions">
          <Link className="button" to="/">
            {t('account.back')}
          </Link>
        </p>
      </Outcome>
    );
  }

  const loaded = account.data && history.data;
  const refreshFailed = account.isError || (history.isError && !history.isFetchNextPageError);
  return (
    <>
      <p>
        <Link to="/">{t('account.back')}</Link>
      </p>
      <h1>{account.data?.name ?? t('account.title')}</h1>
      {account.data && (
        <p className="balance">
          {t('account.balance')}{' '}
          <span className="amount">
            {formatMoney(account.data.balance, account.data.currency, i18n.language)}
          </span>
        </p>
      )}
      {account.data && (
        <p>
          {t('account.numbers', {
            sortCode: formatSortCode(account.data.sortCode),
            accountNumber: account.data.accountNumber,
          })}
        </p>
      )}
      <div role="status">
        {!loaded && !refreshFailed && <p>{t('account.loading')}</p>}
        {refreshFailed && (
          <p className="message" data-tone="error">
            {loaded ? t('account.outOfDate') : t('account.unavailable')}
          </p>
        )}
      </div>
      {refreshFailed && (
        <p>
          <button
            type="button"
            disabled={account.isFetching || history.isFetching}
            onClick={() => {
              void account.refetch();
              void history.refetch();
            }}
          >
            {t('account.retry')}
          </button>
        </p>
      )}
      {account.data && history.data && (
        <History
          entries={history.data.pages.flatMap((page) => page.entries)}
          currency={account.data.currency}
          hasOlder={history.hasNextPage}
          loadingOlder={history.isFetchingNextPage}
          olderFailed={history.isFetchNextPageError}
          showOlder={async () => !(await history.fetchNextPage()).isError}
        />
      )}
    </>
  );
}

type HistoryProps = {
  entries: Entry[];
  currency: string;
  hasOlder: boolean;
  loadingOlder: boolean;
  olderFailed: boolean;
  showOlder: () => Promise<boolean>;
};

function History({ entries, currency, hasOlder, loadingOlder, olderFailed, showOlder }: HistoryProps) {
  const { t, i18n } = useTranslation();
  const list = useRef<HTMLUListElement>(null);
  const focusAfter = useRef<string | null>(null);

  useEffect(() => {
    if (focusAfter.current === null) {
      return;
    }
    const index = entries.findIndex((entry) => entry.id === focusAfter.current);
    const firstOlder = list.current?.children[index + 1];
    if (index >= 0 && firstOlder instanceof HTMLElement) {
      focusAfter.current = null;
      firstOlder.focus();
    }
  }, [entries]);

  async function showMore() {
    if (loadingOlder) {
      return;
    }
    focusAfter.current = entries.at(-1)?.id ?? null;
    if (!(await showOlder())) {
      focusAfter.current = null;
    }
  }

  return (
    <>
      <h2>{t('account.history')}</h2>
      {entries.length === 0 && <p>{t('account.noEntries')}</p>}
      {entries.length > 0 && (
        <ul className="rows" ref={list}>
          {entries.map((entry) => (
            <li key={entry.id} tabIndex={-1}>
              <span>
                {t(`entryTypes.${labelFor(entry)}`, { name: entry.payeeName })}
                <time className="hint" dateTime={entry.createdAt}>
                  {formatDateTime(entry.createdAt, i18n.language)}
                </time>
              </span>
              <span className="amount">
                {formatMoney(entry.amount, currency, i18n.language, { showPlus: true })}
              </span>
            </li>
          ))}
        </ul>
      )}
      <div role="status">
        {olderFailed && (
          <p className="message" data-tone="error">
            {t('account.olderUnavailable')}
          </p>
        )}
      </div>
      {hasOlder && (
        <button type="button" className="secondary" aria-disabled={loadingOlder} onClick={() => void showMore()}>
          {loadingOlder ? t('account.loadingOlder') : t('account.showMore')}
        </button>
      )}
    </>
  );
}

function labelFor(entry: Entry) {
  if (entry.type === 'test_deposit') {
    return 'testDeposit';
  }
  if (entry.type === 'payment') {
    if (entry.amount > 0) {
      return 'paymentReceived';
    }
    return entry.payeeName ? 'paymentTo' : 'paymentSent';
  }
  return 'other';
}
