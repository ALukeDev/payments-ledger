import { useEffect, useRef, useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import { useCurrentUser } from '../auth';
import { formatMoney } from '../money';
import { parsePounds } from '../payments/amount';
import { PaymentProgress } from '../payments/PaymentProgress';
import { findPayment, savePayment, type PaymentDetails, type PendingPayment } from '../payments/pendingPayment';
import { useAccounts, type Account } from '../queries';

export function MoveMoneyPage() {
  const user = useCurrentUser();
  const [current, setCurrent] = useState<{ payment: PendingPayment; resumed: boolean } | null>(() => {
    const payment = findPayment(user.id);
    return payment && { payment, resumed: true };
  });

  function send(details: PaymentDetails): boolean {
    const payment = savePayment(user.id, details);
    if (payment !== null) {
      setCurrent({ payment, resumed: false });
    }
    return payment !== null;
  }

  if (current !== null) {
    return <PaymentProgress {...current} onStartAgain={() => setCurrent(null)} />;
  }
  return <ChooseAccounts onSend={send} />;
}

function ChooseAccounts({ onSend }: { onSend: (details: PaymentDetails) => boolean }) {
  const { t } = useTranslation();
  const { data: accounts, isError, isFetching, refetch } = useAccounts();

  if (accounts && accounts.length >= 2) {
    return <PaymentForm accounts={accounts} outOfDate={isError} onSend={onSend} />;
  }
  return (
    <>
      <h1>{t('moveMoney.title')}</h1>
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
          <p>{t('moveMoney.needTwoAccounts')}</p>
          <p>
            <Link className="button" to="/accounts/new">
              {t('accounts.open')}
            </Link>
          </p>
        </>
      )}
      <p>
        <Link to="/">{t('payment.backToAccounts')}</Link>
      </p>
    </>
  );
}

type FormProps = {
  accounts: Account[];
  outOfDate: boolean;
  onSend: (details: PaymentDetails) => boolean;
};

function PaymentForm({ accounts, outOfDate, onSend }: FormProps) {
  const { t, i18n } = useTranslation();
  const [fromId, setFromId] = useState('');
  const [toId, setToId] = useState('');
  const [amount, setAmount] = useState('');
  const [error, setError] = useState('');
  const [toConfirm, setToConfirm] = useState<PaymentDetails | null>(null);
  const amountInput = useRef<HTMLInputElement>(null);

  function check(event: FormEvent) {
    event.preventDefault();
    const from = accounts.find((account) => account.id === fromId);
    const to = accounts.find((account) => account.id === toId);
    const parsed = parsePounds(amount);
    if ('problem' in parsed) {
      setError(t(`moveMoney.amountProblems.${parsed.problem}`));
      amountInput.current?.focus();
      return;
    }
    if (from && to) {
      setError('');
      setToConfirm({
        body: { fromAccountId: from.id, toAccountId: to.id, amount: parsed.pence, currency: from.currency },
        fromName: from.name,
        toName: to.name,
      });
    }
  }

  if (toConfirm) {
    return <Confirm details={toConfirm} onSend={onSend} onChange={() => setToConfirm(null)} />;
  }

  const option = (account: Account) => (
    <option key={account.id} value={account.id}>
      {t('moveMoney.accountOption', {
        name: account.name,
        balance: formatMoney(account.balance, account.currency, i18n.language),
      })}
    </option>
  );
  return (
    <>
      <h1>{t('moveMoney.title')}</h1>
      <div role="status">
        {outOfDate && (
          <p className="message" data-tone="error">
            {t('accounts.outOfDate')}
          </p>
        )}
      </div>
      <form onSubmit={check}>
        <div>
          <label htmlFor="from">{t('moveMoney.from')}</label>
          <select
            id="from"
            required
            value={fromId}
            onChange={(event) => {
              setFromId(event.target.value);
              if (event.target.value === toId) {
                setToId('');
              }
            }}
          >
            <option value="">{t('moveMoney.choose')}</option>
            {accounts.map(option)}
          </select>
        </div>
        <div>
          <label htmlFor="to">{t('moveMoney.to')}</label>
          <select id="to" required value={toId} onChange={(event) => setToId(event.target.value)}>
            <option value="">{t('moveMoney.choose')}</option>
            {accounts.filter((account) => account.id !== fromId).map(option)}
          </select>
        </div>
        <div>
          <label htmlFor="amount">{t('moveMoney.amount')}</label>
          <span className="hint" id="amount-hint">
            {t('moveMoney.amountHint')}
          </span>
          <input
            id="amount"
            ref={amountInput}
            inputMode="decimal"
            autoComplete="off"
            required
            aria-describedby="amount-hint amount-error"
            aria-invalid={error !== ''}
            value={amount}
            onChange={(event) => setAmount(event.target.value)}
          />
        </div>
        <div role="status" id="amount-error">
          {error && (
            <p className="message" data-tone="error">
              {error}
            </p>
          )}
        </div>
        <button type="submit">{t('moveMoney.continue')}</button>
      </form>
      <p>
        <Link to="/">{t('payment.backToAccounts')}</Link>
      </p>
    </>
  );
}

type ConfirmProps = {
  details: PaymentDetails;
  onSend: (details: PaymentDetails) => boolean;
  onChange: () => void;
};

function Confirm({ details, onSend, onChange }: ConfirmProps) {
  const { t, i18n } = useTranslation();
  const heading = useRef<HTMLHeadingElement>(null);
  const [notSaved, setNotSaved] = useState(false);
  useEffect(() => heading.current?.focus(), []);

  return (
    <>
      <h1 ref={heading} tabIndex={-1}>
        {t('moveMoney.confirmTitle')}
      </h1>
      <p>
        {t('moveMoney.confirm', {
          amount: formatMoney(details.body.amount, details.body.currency, i18n.language),
          from: details.fromName,
          to: details.toName,
        })}
      </p>
      <div role="status">
        {notSaved && (
          <p className="message" data-tone="error">
            {t('moveMoney.notSaved')}
          </p>
        )}
      </div>
      <p className="actions">
        <button type="button" onClick={() => setNotSaved(!onSend(details))}>
          {t('moveMoney.send')}
        </button>
        <button type="button" className="secondary" onClick={onChange}>
          {t('moveMoney.change')}
        </button>
      </p>
    </>
  );
}
