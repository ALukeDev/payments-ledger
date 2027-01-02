import { useRef, useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, useLocation, useNavigate } from 'react-router';
import { post } from '../api/client';
import { problemMessage } from '../api/problems';
import { useDemo } from '../demo';
import { tellOtherTabs } from '../sessionChanges';
import { TryDemo } from './TryDemo';

export type LogInState = { loggedOut?: 'here' | 'everywhere' } | null;

export function LogInPage() {
  const { t } = useTranslation();
  const demo = useDemo();
  const navigate = useNavigate();
  const loggedOut = (useLocation().state as LogInState)?.loggedOut;
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [sending, setSending] = useState(false);
  const [error, setError] = useState('');
  const passwordInput = useRef<HTMLInputElement>(null);

  async function submit(event: FormEvent) {
    event.preventDefault();
    setSending(true);
    setError('');
    const result = await post('/sessions', { email, password });
    if (result.kind === 'ok') {
      tellOtherTabs();
      await navigate('/', { replace: true });
      return;
    }
    setSending(false);
    if (result.kind === 'no-reply') {
      setError(t('logIn.noReply'));
    } else if (result.problem.code === 'login_failed') {
      setPassword('');
      setError(t('logIn.failed'));
      passwordInput.current?.focus();
    } else {
      setError(problemMessage(t, result.problem));
    }
  }

  const loggedOutNotice = loggedOut && !error && (
    <p className="message" data-tone="success">
      {loggedOut === 'everywhere' ? t('logIn.loggedOutEverywhere') : t('logIn.loggedOut')}
    </p>
  );

  if (demo) {
    return (
      <>
        <h1>{t('demo.title')}</h1>
        {loggedOutNotice}
        <TryDemo />
      </>
    );
  }

  return (
    <>
      <h1>{t('logIn.title')}</h1>
      {loggedOutNotice}
      <form onSubmit={submit}>
        <div>
          <label htmlFor="email">{t('logIn.email')}</label>
          <input
            id="email"
            type="email"
            autoComplete="username"
            spellCheck={false}
            required
            maxLength={254}
            value={email}
            onChange={(event) => setEmail(event.target.value)}
          />
        </div>
        <div>
          <label htmlFor="password">{t('logIn.password')}</label>
          <input
            id="password"
            ref={passwordInput}
            type="password"
            autoComplete="current-password"
            required
            maxLength={128}
            value={password}
            onChange={(event) => setPassword(event.target.value)}
          />
        </div>
        <div role="status">{error && <p className="message" data-tone="error">{error}</p>}</div>
        <button type="submit" disabled={sending}>
          {sending ? t('logIn.sending') : t('logIn.submit')}
        </button>
      </form>
      <p>
        <Link to="/password-reset">{t('logIn.forgotPassword')}</Link>
      </p>
      <p>
        <Link to="/register">{t('logIn.createAccount')}</Link>
      </p>
    </>
  );
}
