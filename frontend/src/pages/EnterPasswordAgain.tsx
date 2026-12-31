import { useLayoutEffect, useRef, useState, type FormEvent, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { useNavigate } from 'react-router';
import { post } from '../api/client';
import { problemMessage } from '../api/problems';

type Props = {
  children: ReactNode;
  cancelLabel: string;
  onAccepted: () => string | null;
  onCancel: () => void;
};

export function EnterPasswordAgain({ children, cancelLabel, onAccepted, onCancel }: Props) {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const [password, setPassword] = useState('');
  const [sending, setSending] = useState(false);
  const [error, setError] = useState('');
  const heading = useRef<HTMLHeadingElement>(null);
  const passwordInput = useRef<HTMLInputElement>(null);
  useLayoutEffect(() => heading.current?.focus(), []);

  async function submit(event: FormEvent) {
    event.preventDefault();
    setSending(true);
    setError('');
    const result = await post('/sessions/current/reauthentication', { password });
    if (result.kind === 'problem' && result.status === 401) {
      await navigate('/login', { replace: true });
      return;
    }
    setSending(false);
    if (result.kind === 'ok') {
      setError(onAccepted() ?? '');
    } else if (result.kind === 'no-reply') {
      setError(t('enterPassword.noReply'));
    } else if (result.problem.code === 'password_incorrect') {
      setPassword('');
      setError(t('enterPassword.incorrect'));
      passwordInput.current?.focus();
    } else {
      setError(problemMessage(t, result.problem));
    }
  }

  return (
    <>
      <h1 ref={heading} tabIndex={-1}>
        {t('enterPassword.title')}
      </h1>
      {children}
      <form onSubmit={submit}>
        <div>
          <label htmlFor="password">{t('enterPassword.password')}</label>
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
        <div className="actions">
          <button type="submit" disabled={sending}>
            {sending ? t('enterPassword.sending') : t('enterPassword.submit')}
          </button>
          <button type="button" className="secondary" disabled={sending} onClick={onCancel}>
            {cancelLabel}
          </button>
        </div>
      </form>
    </>
  );
}
