import { useRef, useState, type FormEvent, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { useNavigate } from 'react-router';
import { post } from '../api/client';
import { problemMessage } from '../api/problems';
import { useDemo } from '../demo';
import { formatMoney } from '../money';
import { formatSortCode, parseAccountNumber, parseSortCode } from '../payments/accountNumbers';
import { AccountsNeeded } from '../payments/AccountsNeeded';
import { parsePounds } from '../payments/amount';
import { BackLink, useVaultParam } from '../payments/BackLink';
import { ConfirmPayment } from '../payments/ConfirmPayment';
import { DetailList } from '../payments/DetailList';
import { AccountSelect, TextField } from '../payments/fields';
import { PaymentFlow } from '../payments/PaymentFlow';
import type { PaymentDetails } from '../payments/pendingPayment';
import type { Account } from '../queries';

export function PaySomeonePage() {
  const { t } = useTranslation();
  return (
    <PaymentFlow>
      {(send) => (
        <AccountsNeeded title={t('paySomeone.title')} atLeast={1} tooFew={t('paySomeone.needAccount')}>
          {(accounts, notice) => <PaySomeoneForm accounts={accounts} notice={notice} onSend={send} />}
        </AccountsNeeded>
      )}
    </PaymentFlow>
  );
}

type FormProps = {
  accounts: Account[];
  notice: ReactNode;
  onSend: (details: PaymentDetails) => boolean;
};

type Field = 'sortCode' | 'accountNumber' | 'amount';
type FormError = { field?: Field; message: string };
type ToConfirm = { details: PaymentDetails; sortCode: string; accountNumber: string; nameMatches: boolean };

function PaySomeoneForm({ accounts, notice, onSend }: FormProps) {
  const { t, i18n } = useTranslation();
  const navigate = useNavigate();
  const payee = useDemo()?.payee;
  const vault = useVaultParam();
  const [fromId, setFromId] = useState(() => accounts.find(({ id }) => id === vault)?.id ?? '');
  const [name, setName] = useState('');
  const [sortCode, setSortCode] = useState('');
  const [accountNumber, setAccountNumber] = useState('');
  const [amount, setAmount] = useState('');
  const [checking, setChecking] = useState(false);
  const [error, setError] = useState<FormError | null>(null);
  const [toConfirm, setToConfirm] = useState<ToConfirm | null>(null);
  const inputs = {
    sortCode: useRef<HTMLInputElement>(null),
    accountNumber: useRef<HTMLInputElement>(null),
    amount: useRef<HTMLInputElement>(null),
  };

  function refuse(field: Field, message: string) {
    setError({ field, message });
    inputs[field].current?.focus();
  }

  async function check(event: FormEvent) {
    event.preventDefault();
    const from = accounts.find((account) => account.id === fromId);
    const payee = { name: name.trim(), sortCode: parseSortCode(sortCode), accountNumber: parseAccountNumber(accountNumber) };
    const parsed = parsePounds(amount);
    if (!from) {
      return;
    }
    if (!payee.sortCode) {
      return refuse('sortCode', t('paySomeone.sortCodeInvalid'));
    }
    if (!payee.accountNumber) {
      return refuse('accountNumber', t('paySomeone.accountNumberInvalid'));
    }
    if ('problem' in parsed) {
      return refuse('amount', t(`payment.amountProblems.${parsed.problem}`));
    }
    const numbers = { sortCode: payee.sortCode, accountNumber: payee.accountNumber };
    if (accounts.some((own) => own.sortCode === numbers.sortCode && own.accountNumber === numbers.accountNumber)) {
      return refuse('accountNumber', t('paySomeone.ownAccount'));
    }

    setChecking(true);
    setError(null);
    const result = await post('/payees/check', { ...numbers, name: payee.name });
    if (result.kind === 'problem' && result.status === 401) {
      await navigate('/login', { replace: true });
      return;
    }
    setChecking(false);
    if (result.kind === 'no-reply') {
      setError({ message: t('paySomeone.noReply') });
    } else if (result.kind === 'problem') {
      if (result.problem.code === 'account_not_found') {
        refuse('accountNumber', t('paySomeone.notFound'));
      } else {
        setError({ message: problemMessage(t, result.problem) });
      }
    } else {
      setToConfirm({
        details: {
          body: {
            fromAccountId: from.id,
            toAccountId: result.body.accountId,
            amount: parsed.pence,
            currency: from.currency,
            payeeName: payee.name,
          },
          fromName: from.name,
          toName: payee.name,
          page: '/pay-someone',
          fromVault: vault !== null,
        },
        ...numbers,
        nameMatches: result.body.nameCheck === 'match',
      });
    }
  }

  if (toConfirm) {
    const { details } = toConfirm;
    return (
      <ConfirmPayment
        sendLabel={toConfirm.nameMatches ? t('paySomeone.send') : t('paySomeone.sendAnyway')}
        discouraged={!toConfirm.nameMatches}
        onSend={() => onSend(details)}
        onChange={() => setToConfirm(null)}
      >
        <DetailList
          rows={[
            {
              label: t('payment.amount'),
              value: formatMoney(details.body.amount, details.body.currency, i18n.language),
            },
            { label: t('payment.from'), value: details.fromName },
            { label: t('payment.to'), value: details.toName },
            { label: t('paySomeone.sortCode'), value: formatSortCode(toConfirm.sortCode) },
            { label: t('paySomeone.accountNumber'), value: toConfirm.accountNumber },
          ]}
        />
        {toConfirm.nameMatches ? (
          <p className="message" data-tone="success">
            {t('paySomeone.nameMatches')}
          </p>
        ) : (
          <div className="message" data-tone="error">
            <p className="message-title">{t('paySomeone.nameDoesNotMatchTitle')}</p>
            <p>{t('paySomeone.nameDoesNotMatch', { name: details.toName })}</p>
          </div>
        )}
      </ConfirmPayment>
    );
  }

  return (
    <>
      <h1>{t('paySomeone.title')}</h1>
      {notice}
      {payee && (
        <div className="message">
          <p>{t('demo.payee', { name: payee.name })}</p>
          <button
            type="button"
            className="secondary"
            onClick={() => {
              setName(payee.name);
              setSortCode(formatSortCode(payee.sortCode));
              setAccountNumber(payee.accountNumber);
            }}
          >
            {t('demo.usePayee', { name: payee.name })}
          </button>
        </div>
      )}
      <form onSubmit={(event) => void check(event)}>
        <AccountSelect id="from" label={t('payment.from')} accounts={accounts} value={fromId} onChange={setFromId} />
        <TextField
          id="name"
          label={t('paySomeone.name')}
          hint={t('paySomeone.nameHint')}
          maxLength={100}
          invalid={false}
          errorId="form-error"
          value={name}
          onChange={setName}
        />
        <TextField
          id="sort-code"
          ref={inputs.sortCode}
          label={t('paySomeone.sortCode')}
          hint={t('paySomeone.sortCodeHint')}
          inputMode="numeric"
          invalid={error?.field === 'sortCode'}
          errorId="form-error"
          value={sortCode}
          onChange={setSortCode}
        />
        <TextField
          id="account-number"
          ref={inputs.accountNumber}
          label={t('paySomeone.accountNumber')}
          hint={t('paySomeone.accountNumberHint')}
          inputMode="numeric"
          invalid={error?.field === 'accountNumber'}
          errorId="form-error"
          value={accountNumber}
          onChange={setAccountNumber}
        />
        <TextField
          id="amount"
          ref={inputs.amount}
          label={t('payment.amount')}
          hint={t('payment.amountHint')}
          inputMode="decimal"
          invalid={error?.field === 'amount'}
          errorId="form-error"
          value={amount}
          onChange={setAmount}
        />
        <div role="status" id="form-error">
          {error && (
            <p className="message" data-tone="error">
              {error.message}
            </p>
          )}
        </div>
        <button type="submit" disabled={checking}>
          {checking ? t('paySomeone.checking') : t('payment.continue')}
        </button>
      </form>
      <p>
        <BackLink vault={vault} />
      </p>
    </>
  );
}
