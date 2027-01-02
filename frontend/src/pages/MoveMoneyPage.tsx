import { useRef, useState, type FormEvent, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { formatMoney } from '../money';
import { AccountsNeeded } from '../payments/AccountsNeeded';
import { parsePounds } from '../payments/amount';
import { BackLink, useVaultParam } from '../payments/BackLink';
import { ConfirmPayment } from '../payments/ConfirmPayment';
import { DetailList } from '../payments/DetailList';
import { AccountSelect, TextField } from '../payments/fields';
import { PaymentFlow } from '../payments/PaymentFlow';
import type { PaymentDetails } from '../payments/pendingPayment';
import type { Account } from '../queries';

export function MoveMoneyPage() {
  const { t } = useTranslation();
  return (
    <PaymentFlow>
      {(send) => (
        <AccountsNeeded title={t('moveMoney.title')} atLeast={2} tooFew={t('moveMoney.needTwoAccounts')}>
          {(accounts, notice) => <MoveMoneyForm accounts={accounts} notice={notice} onSend={send} />}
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

function MoveMoneyForm({ accounts, notice, onSend }: FormProps) {
  const { t, i18n } = useTranslation();
  const vault = useVaultParam();
  const [fromId, setFromId] = useState(() => accounts.find(({ id }) => id === vault)?.id ?? '');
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
      setError(t(`payment.amountProblems.${parsed.problem}`));
      amountInput.current?.focus();
      return;
    }
    if (from && to) {
      setError('');
      setToConfirm({
        body: { fromAccountId: from.id, toAccountId: to.id, amount: parsed.pence, currency: from.currency },
        fromName: from.name,
        toName: to.name,
        page: '/move-money',
        fromVault: vault !== null,
      });
    }
  }

  if (toConfirm) {
    return (
      <ConfirmPayment
        sendLabel={t('moveMoney.send')}
        onSend={() => onSend(toConfirm)}
        onChange={() => setToConfirm(null)}
      >
        <DetailList
          rows={[
            {
              label: t('payment.amount'),
              value: formatMoney(toConfirm.body.amount, toConfirm.body.currency, i18n.language),
            },
            { label: t('payment.from'), value: toConfirm.fromName },
            { label: t('payment.to'), value: toConfirm.toName },
          ]}
        />
      </ConfirmPayment>
    );
  }

  return (
    <>
      <h1>{t('moveMoney.title')}</h1>
      {notice}
      <form onSubmit={check}>
        <AccountSelect
          id="from"
          label={t('payment.from')}
          accounts={accounts}
          value={fromId}
          onChange={(id) => {
            setFromId(id);
            if (id === toId) {
              setToId('');
            }
          }}
        />
        <AccountSelect
          id="to"
          label={t('payment.to')}
          accounts={accounts.filter((account) => account.id !== fromId)}
          value={toId}
          onChange={setToId}
        />
        <TextField
          id="amount"
          ref={amountInput}
          label={t('payment.amount')}
          hint={t('payment.amountHint')}
          inputMode="decimal"
          invalid={error !== ''}
          errorId="form-error"
          value={amount}
          onChange={setAmount}
        />
        <div role="status" id="form-error">
          {error && (
            <p className="message" data-tone="error">
              {error}
            </p>
          )}
        </div>
        <button type="submit">{t('payment.continue')}</button>
      </form>
      <p>
        <BackLink vault={vault} />
      </p>
    </>
  );
}
