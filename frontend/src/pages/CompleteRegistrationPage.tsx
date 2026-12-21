import { useEffect, useRef, useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, useLocation, useNavigate } from 'react-router';
import { post } from '../api/client';
import { problemMessage } from '../api/problems';
import { Outcome } from './Outcome';

type Status = 'editing' | 'submitting' | 'created' | 'link-invalid' | 'maybe-created';

function tokenFromHash(hash: string): string | null {
  return new URLSearchParams(hash.slice(1)).get('token') || null;
}

export function CompleteRegistrationPage() {
  const { t } = useTranslation();
  const location = useLocation();
  const navigate = useNavigate();
  const [token, setToken] = useState(() => tokenFromHash(location.hash));
  const [name, setName] = useState('');
  const [password, setPassword] = useState('');
  const [status, setStatus] = useState<Status>('editing');
  const [error, setError] = useState('');
  const hadNoReply = useRef(false);
  const passwordInput = useRef<HTMLInputElement>(null);

  useEffect(() => {
    const linkToken = tokenFromHash(location.hash);
    if (linkToken !== null && linkToken !== token) {
      setToken(linkToken);
      setStatus('editing');
      setError('');
      setPassword('');
      hadNoReply.current = false;
    }
    if (location.hash) {
      void navigate({ pathname: location.pathname, search: location.search }, { replace: true });
    }
  }, [location, navigate, token]);

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (token === null) {
      return;
    }
    setStatus('submitting');
    setError('');
    const result = await post('/registrations/complete', { token, name, password });

    if (result.kind === 'ok') {
      setPassword('');
      setStatus('created');
    } else if (result.kind === 'no-reply') {
      hadNoReply.current = true;
      setError(t('completeRegistration.noReply'));
      setStatus('editing');
    } else if (result.problem.code === 'registration_link_invalid') {
      setPassword('');
      setStatus(hadNoReply.current ? 'maybe-created' : 'link-invalid');
    } else if (result.problem.code === 'password_breached') {
      setPassword('');
      setError(problemMessage(t, result.problem));
      setStatus('editing');
      passwordInput.current?.focus();
    } else if (result.status === 400) {
      setError(t('completeRegistration.invalid'));
      setStatus('editing');
    } else {
      setError(problemMessage(t, result.problem));
      setStatus('editing');
    }
  }

  if (token === null) {
    return <LinkProblem title={t('completeRegistration.missingTitle')} body={t('completeRegistration.missing')} />;
  }
  if (status === 'link-invalid') {
    return (
      <LinkProblem title={t('completeRegistration.linkInvalidTitle')} body={t('completeRegistration.linkInvalid')} />
    );
  }
  if (status === 'maybe-created') {
    return (
      <Outcome title={t('completeRegistration.maybeCreatedTitle')}>
        <p>{t('completeRegistration.maybeCreated')}</p>
        <p className="actions">
          <Link className="button" to="/login">
            {t('completeRegistration.logIn')}
          </Link>
        </p>
      </Outcome>
    );
  }
  if (status === 'created') {
    return (
      <Outcome title={t('completeRegistration.createdTitle')} tone="success">
        <p>{t('completeRegistration.created')}</p>
        <p className="actions">
          <Link className="button" to="/login">
            {t('completeRegistration.logIn')}
          </Link>
        </p>
      </Outcome>
    );
  }

  const submitting = status === 'submitting';
  return (
    <>
      <h1>{t('completeRegistration.title')}</h1>
      <form onSubmit={submit}>
        <div>
          <label htmlFor="name">{t('completeRegistration.name')}</label>
          <input
            id="name"
            autoComplete="name"
            required
            maxLength={100}
            value={name}
            onChange={(event) => setName(event.target.value)}
          />
        </div>
        <div>
          <label htmlFor="password">{t('completeRegistration.password')}</label>
          <span className="hint" id="password-hint">
            {t('completeRegistration.passwordHint')}
          </span>
          <input
            id="password"
            ref={passwordInput}
            type="password"
            autoComplete="new-password"
            required
            minLength={15}
            maxLength={128}
            aria-describedby="password-hint"
            value={password}
            onChange={(event) => setPassword(event.target.value)}
          />
        </div>
        <div role="status">{error && <p className="message" data-tone="error">{error}</p>}</div>
        <button type="submit" disabled={submitting}>
          {submitting ? t('completeRegistration.submitting') : t('completeRegistration.submit')}
        </button>
      </form>
    </>
  );
}

function LinkProblem({ title, body }: { title: string; body: string }) {
  const { t } = useTranslation();
  return (
    <Outcome title={title} tone="error">
      <p>{body}</p>
      <p className="actions">
        <Link className="button" to="/register">
          {t('completeRegistration.requestLink')}
        </Link>
        <Link to="/login">{t('completeRegistration.logIn')}</Link>
      </p>
    </Outcome>
  );
}
