import { useQueryClient } from '@tanstack/react-query';
import { useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, useNavigate } from 'react-router';
import { post } from '../api/client';
import { problemMessage } from '../api/problems';
import { useCurrentUser } from '../auth';
import { accountsKey } from '../queries';
import type { AccountsState } from './AccountsPage';
import { Outcome } from './Outcome';

type Status = 'editing' | 'submitting' | 'unknown';

export function OpenAccountPage() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const user = useCurrentUser();
  const [name, setName] = useState('');
  const [status, setStatus] = useState<Status>('editing');
  const [error, setError] = useState('');

  async function submit(event: FormEvent) {
    event.preventDefault();
    const chosenName = name.trim();
    setStatus('submitting');
    setError('');
    const result = await post('/accounts', { type: 'current', name: chosenName });

    if (result.kind === 'ok') {
      queryClient.removeQueries({ queryKey: accountsKey });
      await navigate('/', { replace: true, state: { opened: chosenName, userId: user.id } satisfies AccountsState });
    } else if (result.kind === 'no-reply') {
      queryClient.removeQueries({ queryKey: accountsKey });
      setStatus('unknown');
    } else if (result.status === 401) {
      await navigate('/login', { replace: true });
    } else {
      setError(result.status === 400 ? t('openAccount.invalid') : problemMessage(t, result.problem));
      setStatus('editing');
    }
  }

  if (status === 'unknown') {
    return (
      <Outcome title={t('openAccount.unknownTitle')}>
        <p>{t('openAccount.unknown')}</p>
        <p className="actions">
          <Link className="button" to="/">
            {t('openAccount.checkAccounts')}
          </Link>
        </p>
      </Outcome>
    );
  }

  const submitting = status === 'submitting';
  return (
    <>
      <h1>{t('openAccount.title')}</h1>
      <form onSubmit={submit}>
        <div>
          <label htmlFor="account-name">{t('openAccount.name')}</label>
          <span className="hint" id="account-name-hint">
            {t('openAccount.nameHint')}
          </span>
          <input
            id="account-name"
            autoComplete="off"
            required
            maxLength={50}
            aria-describedby="account-name-hint"
            value={name}
            onChange={(event) => setName(event.target.value)}
          />
        </div>
        <div role="status">{error && <p className="message" data-tone="error">{error}</p>}</div>
        <button type="submit" disabled={submitting}>
          {submitting ? t('openAccount.submitting') : t('openAccount.submit')}
        </button>
      </form>
      <p>
        <Link to="/">{t('openAccount.back')}</Link>
      </p>
    </>
  );
}
