import { useQueryClient } from '@tanstack/react-query';
import { useRef, useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, Navigate, useNavigate, useParams } from 'react-router';
import { post } from '../api/client';
import { problemMessage } from '../api/problems';
import { useCurrentUser } from '../auth';
import { parsePounds } from '../payments/amount';
import { TextField } from '../payments/fields';
import { accountsKey, isAccountMissing, useAccount } from '../queries';
import type { AccountState } from './AccountPage';
import { Outcome } from './Outcome';

type Status = 'editing' | 'submitting' | 'unknown';

const maximumPence = 1_000_000;

export function AddTestMoneyPage() {
  const { accountId = '' } = useParams();
  return <AddTestMoney key={accountId} accountId={accountId} />;
}

function AddTestMoney({ accountId }: { accountId: string }) {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const user = useCurrentUser();
  const account = useAccount(accountId);
  const [amount, setAmount] = useState('');
  const [status, setStatus] = useState<Status>('editing');
  const [error, setError] = useState('');
  const amountInput = useRef<HTMLInputElement>(null);
  const accountPage = `/accounts/${encodeURIComponent(accountId)}`;

  async function submit(event: FormEvent) {
    event.preventDefault();
    const parsed = parsePounds(amount, maximumPence);
    if ('problem' in parsed) {
      setError(t(`addTestMoney.amountProblems.${parsed.problem}`));
      amountInput.current?.focus();
      return;
    }
    setStatus('submitting');
    setError('');
    const result = await post('/accounts/{id}/test-deposits', { amount: parsed.pence }, { path: { id: accountId } });

    if (result.kind === 'ok') {
      queryClient.removeQueries({ queryKey: accountsKey });
      await navigate(accountPage, {
        replace: true,
        state: { added: parsed.pence, userId: user.id } satisfies AccountState,
      });
    } else if (result.kind === 'no-reply') {
      queryClient.removeQueries({ queryKey: accountsKey });
      setStatus('unknown');
    } else if (result.status === 401) {
      await navigate('/login', { replace: true });
    } else {
      setError(
        result.status === 404 && !result.problem.code ? t('addTestMoney.turnedOff') : problemMessage(t, result.problem),
      );
      setStatus('editing');
    }
  }

  if (status === 'unknown') {
    return (
      <Outcome title={t('addTestMoney.unknownTitle')}>
        <p>{t('addTestMoney.unknown')}</p>
        <p className="actions">
          <Link className="button" to={accountPage} replace>
            {t('addTestMoney.checkHistory')}
          </Link>
        </p>
      </Outcome>
    );
  }
  if (isAccountMissing(account.error)) {
    return <Navigate to={accountPage} replace />;
  }

  const submitting = status === 'submitting';
  return (
    <>
      <h1>{t('addTestMoney.title')}</h1>
      <p>{account.data ? t('addTestMoney.intro', { name: account.data.name }) : t('addTestMoney.introUnnamed')}</p>
      <form onSubmit={submit}>
        <TextField
          id="amount"
          ref={amountInput}
          label={t('payment.amount')}
          hint={t('addTestMoney.amountHint')}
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
        <button type="submit" disabled={submitting}>
          {submitting ? t('addTestMoney.submitting') : t('addTestMoney.submit')}
        </button>
      </form>
      <p>
        <Link to={accountPage}>{t('addTestMoney.back')}</Link>
      </p>
    </>
  );
}
