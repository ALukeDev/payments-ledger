import { useState, type FormEvent } from 'react';
import { Trans, useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import { post } from '../api/client';
import { problemMessage } from '../api/problems';
import { Outcome } from './Outcome';

export function RequestLinkPage() {
  const { t } = useTranslation();
  const [email, setEmail] = useState('');
  const [sending, setSending] = useState(false);
  const [sentTo, setSentTo] = useState<string | null>(null);
  const [error, setError] = useState('');

  async function submit(event: FormEvent) {
    event.preventDefault();
    setSending(true);
    setError('');
    const result = await post('/registrations', { email });
    setSending(false);
    if (result.kind === 'ok') {
      setSentTo(email);
    } else if (result.kind === 'no-reply') {
      setError(t('requestLink.noReply'));
    } else {
      setError(problemMessage(t, result.problem));
    }
  }

  if (sentTo !== null) {
    return (
      <Outcome title={t('requestLink.sentTitle')} tone="success">
        <p>{t('requestLink.sent', { email: sentTo })}</p>
      </Outcome>
    );
  }

  return (
    <>
      <h1>{t('requestLink.title')}</h1>
      <p>{t('requestLink.intro')}</p>
      <form onSubmit={submit}>
        <div>
          <label htmlFor="email">{t('requestLink.email')}</label>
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
          {sending ? t('requestLink.sending') : t('requestLink.submit')}
        </button>
      </form>
      <p>
        <Trans i18nKey="requestLink.haveAccount" components={[<Link to="/login" />]} />
      </p>
    </>
  );
}
