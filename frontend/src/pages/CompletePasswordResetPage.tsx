import { useRef, useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import { post } from '../api/client';
import { problemMessage } from '../api/problems';
import { useLinkToken } from '../linkToken';
import { tellOtherTabs } from '../sessionChanges';
import { NewPasswordField } from './NewPasswordField';
import { Outcome } from './Outcome';

type Status = 'editing' | 'submitting' | 'changed' | 'link-invalid' | 'maybe-changed';

export function CompletePasswordResetPage() {
  const { t } = useTranslation();
  const token = useLinkToken();
  if (token === null) {
    return (
      <Outcome title={t('completePasswordReset.missingTitle')} tone="error">
        <p>{t('completePasswordReset.missing')}</p>
        <RequestLinkOrLogIn />
      </Outcome>
    );
  }
  return <CompletePasswordReset key={token} token={token} />;
}

function CompletePasswordReset({ token }: { token: string }) {
  const { t } = useTranslation();
  const [password, setPassword] = useState('');
  const [status, setStatus] = useState<Status>('editing');
  const [error, setError] = useState('');
  const hadNoReply = useRef(false);
  const passwordInput = useRef<HTMLInputElement>(null);

  async function submit(event: FormEvent) {
    event.preventDefault();
    setStatus('submitting');
    setError('');
    const result = await post('/password-resets/complete', { token, password });

    if (result.kind === 'ok') {
      tellOtherTabs();
      setPassword('');
      setStatus('changed');
    } else if (result.kind === 'no-reply') {
      hadNoReply.current = true;
      setError(t('completePasswordReset.noReply'));
      setStatus('editing');
    } else if (result.problem.code === 'password_reset_link_invalid') {
      setPassword('');
      setStatus(hadNoReply.current ? 'maybe-changed' : 'link-invalid');
    } else if (result.problem.code === 'password_breached') {
      setPassword('');
      setError(problemMessage(t, result.problem));
      setStatus('editing');
      passwordInput.current?.focus();
    } else {
      setError(result.status === 400 ? t('completePasswordReset.invalid') : problemMessage(t, result.problem));
      setStatus('editing');
    }
  }

  if (status === 'changed') {
    return (
      <Outcome title={t('completePasswordReset.changedTitle')} tone="success">
        <p>{t('completePasswordReset.changed')}</p>
        <p className="actions">
          <Link className="button" to="/login">
            {t('completePasswordReset.logIn')}
          </Link>
        </p>
      </Outcome>
    );
  }
  if (status === 'link-invalid') {
    return (
      <Outcome title={t('completePasswordReset.linkInvalidTitle')} tone="error">
        <p>{t('completePasswordReset.linkInvalid')}</p>
        <RequestLinkOrLogIn />
      </Outcome>
    );
  }
  if (status === 'maybe-changed') {
    return (
      <Outcome title={t('completePasswordReset.maybeChangedTitle')}>
        <p>{t('completePasswordReset.maybeChanged')}</p>
        <p className="actions">
          <Link className="button" to="/login">
            {t('completePasswordReset.logIn')}
          </Link>
          <Link to="/password-reset">{t('completePasswordReset.requestLink')}</Link>
        </p>
      </Outcome>
    );
  }

  const submitting = status === 'submitting';
  return (
    <>
      <h1>{t('completePasswordReset.title')}</h1>
      <form onSubmit={submit}>
        <NewPasswordField
          ref={passwordInput}
          label={t('completePasswordReset.password')}
          value={password}
          onChange={setPassword}
        />
        <div role="status">{error && <p className="message" data-tone="error">{error}</p>}</div>
        <button type="submit" disabled={submitting}>
          {submitting ? t('completePasswordReset.submitting') : t('completePasswordReset.submit')}
        </button>
      </form>
    </>
  );
}

function RequestLinkOrLogIn() {
  const { t } = useTranslation();
  return (
    <p className="actions">
      <Link className="button" to="/password-reset">
        {t('completePasswordReset.requestLink')}
      </Link>
      <Link to="/login">{t('completePasswordReset.logIn')}</Link>
    </p>
  );
}
