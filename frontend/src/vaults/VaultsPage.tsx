import { useEffect, useLayoutEffect, useRef, useState, type MouseEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, useNavigate, useParams } from 'react-router';
import { formatMoney } from '../money';
import { Outcome } from '../pages/Outcome';
import { forgetSent, sentFrom } from '../payments/sentPayment';
import { useAccounts } from '../queries';
import { enteringTime, Scene } from './scene/Scene';
import { canShow3d, prefersReducedMotion } from './support';
import './vaults.css';

export function VaultsPage() {
  const { accountId } = useParams();
  const { t, i18n } = useTranslation();
  const navigate = useNavigate();
  const { data: accounts, isError, isFetching, refetch } = useAccounts();
  const [pointed, setPointed] = useState<number | null>(null);
  const [entering, setEntering] = useState<number | null>(null);
  const [along, setAlong] = useState(0.5);
  const arrival = useRef<ReturnType<typeof setTimeout>>(undefined);
  const heading = useRef<HTMLHeadingElement>(null);
  const doorList = useRef<HTMLUListElement>(null);
  const shownId = useRef(accountId);
  const [sent, setSent] = useState(() => sentFrom(accountId));
  const [walking, setWalking] = useState(() => sent !== null && canShow3d() && !prefersReducedMotion());
  const sentMessage = useRef<HTMLParagraphElement>(null);
  const account = accounts?.find(({ id }) => id === accountId);

  useLayoutEffect(() => {
    if (shownId.current !== accountId) {
      shownId.current = accountId;
      heading.current?.focus();
      setSent(null);
      setWalking(false);
    }
    return () => clearTimeout(arrival.current);
  }, [accountId]);

  useLayoutEffect(() => {
    sentMessage.current?.focus();
    forgetSent();
  }, []);

  const doors = accounts?.length;
  useEffect(() => setAlong(scrolledAlong(doorList.current)), [doors, accountId]);

  function choose(door: number) {
    if (entering !== null || !accounts) {
      return;
    }
    const chosen = accounts[door];
    if (!chosen) {
      void navigate('/accounts/new');
      return;
    }
    const arrive = () => {
      setEntering(null);
      setPointed(null);
      void navigate(`/vaults/${chosen.id}`);
    };
    if (!canShow3d() || prefersReducedMotion()) {
      arrive();
    } else {
      setEntering(door);
      arrival.current = setTimeout(arrive, enteringTime);
    }
  }

  function follow(event: MouseEvent, door: number) {
    if (event.button === 0 && !event.metaKey && !event.ctrlKey && !event.shiftKey && !event.altKey) {
      event.preventDefault();
      choose(door);
    }
  }

  const pointing = (door: number) => ({
    onPointerEnter: () => setPointed(door),
    onPointerLeave: () => setPointed(null),
    onFocus: () => setPointed(door),
    onBlur: () => setPointed(null),
  });

  if (accounts && accountId && !account) {
    return (
      <div className="vault-words">
        <Outcome title={t('account.missingTitle')} tone="error">
          <p>{t('account.missing')}</p>
          <p className="actions">
            <Link className="button" to="/vaults">
              {t('vaults.backToHall')}
            </Link>
          </p>
        </Outcome>
      </div>
    );
  }

  return (
    <div className="vault-view">
      <div className="vault-stage" data-entering={entering !== null}>
        {accounts && canShow3d() && (
          <Scene
            accounts={accounts.length}
            balance={account?.balance ?? null}
            carried={walking && sent ? sent.body.amount : null}
            pointed={pointed}
            entering={entering}
            along={along}
            onPoint={setPointed}
            onChoose={choose}
            onGone={() => setWalking(false)}
          />
        )}
        <div className="vault-words">
          <h1 ref={heading} tabIndex={-1}>
            {account?.name ?? sent?.fromName ?? t('vaults.title')}
          </h1>
          {account && (
            <p className="vault-balance">
              <span className="amount">{formatMoney(account.balance, account.currency, i18n.language)}</span>
            </p>
          )}
          {sent && (
            <p className="message" data-tone="success" ref={sentMessage} tabIndex={-1}>
              {t('payment.sent', {
                amount: formatMoney(sent.body.amount, sent.body.currency, i18n.language),
                from: sent.fromName,
                to: sent.toName,
              })}
            </p>
          )}
          {walking && account && (
            <p>
              <button
                type="button"
                className="secondary"
                onClick={() => {
                  setWalking(false);
                  heading.current?.focus();
                }}
              >
                {t('vaults.skip')}
              </button>
            </p>
          )}
          <div role="status">
            {!accounts && !isError && <p>{t('accounts.loading')}</p>}
            {isError && (
              <p className="message" data-tone="error">
                {accounts ? t('accounts.outOfDate') : t('accounts.unavailable')}
              </p>
            )}
            {accounts && !canShow3d() && <p className="message">{t('vaults.cannotShow')}</p>}
          </div>
          {isError && (
            <p>
              <button type="button" disabled={isFetching} onClick={() => void refetch()}>
                {t('accounts.retry')}
              </button>
            </p>
          )}
        </div>
      </div>
      {accountId ? (
        <div className="vault-panel">
          {account && (
            <nav className="actions" aria-label={t('vaults.pay')}>
              <Link className="button" to={`/pay-someone?vault=${account.id}`}>
                {t('accounts.paySomeone')}
              </Link>
              {accounts && accounts.length >= 2 && (
                <Link className="button secondary" to={`/move-money?vault=${account.id}`}>
                  {t('accounts.moveMoney')}
                </Link>
              )}
            </nav>
          )}
          <nav className="actions" aria-label={t('vaults.places')}>
            <Link to="/vaults">{t('vaults.backToHall')}</Link>
            <Link to={`/accounts/${accountId}`}>{t('vaults.openInBook')}</Link>
          </nav>
        </div>
      ) : (
        <nav className="vault-panel" aria-label={t('vaults.doors')}>
          {accounts && (
            <ul className="vault-doors" ref={doorList} onScroll={(event) => setAlong(scrolledAlong(event.currentTarget))}>
              {accounts.map(({ id, name, balance, currency }, door) => (
                <li key={id}>
                  <Link className="button secondary" to={`/vaults/${id}`} onClick={(event) => follow(event, door)} {...pointing(door)}>
                    <span>{name}</span> <span className="amount">{formatMoney(balance, currency, i18n.language)}</span>
                  </Link>
                </li>
              ))}
              <li>
                <Link className="button secondary" to="/accounts/new" {...pointing(accounts.length)}>
                  {t('accounts.open')}
                </Link>
              </li>
            </ul>
          )}
          <p>
            <Link to="/">{t('vaults.backToBook')}</Link>
          </p>
        </nav>
      )}
    </div>
  );
}

function scrolledAlong(list: HTMLElement | null) {
  const hidden = list ? list.scrollWidth - list.clientWidth : 0;
  return list && hidden > 0 ? list.scrollLeft / hidden : 0.5;
}
