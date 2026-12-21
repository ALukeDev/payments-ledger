import { useTranslation } from 'react-i18next';

export function LogInPage() {
  const { t } = useTranslation();
  return (
    <>
      <h1>{t('logIn.title')}</h1>
      <p>{t('logIn.comingSoon')}</p>
    </>
  );
}
