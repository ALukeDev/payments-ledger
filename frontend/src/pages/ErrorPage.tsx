import { useTranslation } from 'react-i18next';
import { useRevalidator } from 'react-router';
import { Masthead } from './Masthead';
import { Outcome } from './Outcome';

export function ErrorPage() {
  const { t } = useTranslation();
  const revalidator = useRevalidator();
  return (
    <>
      <Masthead />
      <Outcome title={t('errorPage.title')} tone="error">
        <p>{t('errorPage.body')}</p>
        <p className="actions">
          <button type="button" onClick={() => void revalidator.revalidate()}>
            {t('errorPage.retry')}
          </button>
        </p>
      </Outcome>
    </>
  );
}
