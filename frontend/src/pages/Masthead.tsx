import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { Outlet } from 'react-router';

export function Masthead({ children }: { children?: ReactNode }) {
  const { t } = useTranslation();
  return (
    <header className="masthead">
      <p className="brand">{t('app.name')}</p>
      {children}
    </header>
  );
}

export function LoggedOutLayout() {
  return (
    <>
      <Masthead />
      <Outlet />
    </>
  );
}
