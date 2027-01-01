import { useTranslation } from 'react-i18next';
import { Outlet } from 'react-router';

export function Layout() {
  const { t } = useTranslation();
  return (
    <div className="sheet">
      <main>
        <Outlet />
      </main>
      <footer>{t('app.fictional')}</footer>
    </div>
  );
}
