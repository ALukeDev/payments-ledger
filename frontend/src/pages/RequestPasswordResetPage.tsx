import { useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import { post } from '../api/client';
import { problemMessage } from '../api/problems';
import { Outcome } from './Outcome';

export function RequestPasswordResetPage() {
  const { t } = useTranslation();
  const [email, setEmail] = useState('');
  const [sending, setSending] = useState(false);
  const [sentTo, setSentTo] = useState<string | null>(null);
  const [error, setError] = useState('');

  async function submit(event: FormEvent) {
    event.preventDefault();
    setSending(true);
    setError('');
    const result = await post('/password-resets', { email });
    setSending(false);
    if (result.kind === 'ok') {
      setSentTo(email);
    } else if (result.kind === 'no-reply') {
      setError(t('requestPasswordReset.noReply'));
    } else {
      setError(problemMessage(t, result.problem));
    }
  }

  if (sentTo !== null) {
    return (
      <Outcome title={t('requestPasswordReset.sentTitle')} tone="success">
        <p>{t('requestPasswordReset.sent', { email: sentTo })}</p>
        <p>{t('requestPasswordReset.notArrived')}</p>
        <p className="actions">
          <button type="button" onClick={() => setSentTo(null)}>
            {t('requestPasswordReset.tryAgain')}
          </button>
          <Link to="/login">{t('requestPasswordReset.backToLogIn')}</Link>
        </p>
      </Outcome>
    );
  }

  return (
    <>
      <h1>{t('requestPasswordReset.title')}</h1>
      <p>{t('requestPasswordReset.intro')}</p>
      <form onSubmit={submit}>
        <div>
          <label htmlFor="email">{t('requestPasswordReset.email')}</label>
          <input
            id="email"
            type="email"
            autoComplete="email"
            spellCheck={false}
            required
            maxLength={254}
            value={email}
            onChange={(event) => setEmail(event.target.value)}
          />
        </div>
        <div role="status">{error && <p className="message" data-tone="error">{error}</p>}</div>
        <button type="submit" disabled={sending}>
          {sending ? t('requestPasswordReset.sending') : t('requestPasswordReset.submit')}
        </button>
      </form>
      <p>
        <Link to="/login">{t('requestPasswordReset.backToLogIn')}</Link>
      </p>
    </>
  );
}
