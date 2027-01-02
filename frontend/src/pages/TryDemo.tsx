import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useNavigate } from 'react-router';
import { post } from '../api/client';
import { problemMessage } from '../api/problems';
import { tellOtherTabs } from '../sessionChanges';

export function TryDemo() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const [starting, setStarting] = useState(false);
  const [error, setError] = useState('');

  async function start() {
    setStarting(true);
    setError('');
    const result = await post('/demo-users', {});
    if (result.kind === 'ok') {
      tellOtherTabs();
      await navigate('/', { replace: true });
      return;
    }
    setStarting(false);
    setError(result.kind === 'no-reply' ? t('demo.noReply') : problemMessage(t, result.problem));
  }

  return (
    <>
      <p>{t('demo.intro')}</p>
      <p>{t('demo.lasts')}</p>
      <div role="status">{error && <p className="message" data-tone="error">{error}</p>}</div>
      <button type="button" disabled={starting} onClick={() => void start()}>
        {starting ? t('demo.starting') : t('demo.start')}
      </button>
    </>
  );
}
