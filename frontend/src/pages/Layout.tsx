import { useTranslation } from 'react-i18next';
import { Outlet, useMatches } from 'react-router';

export const vaultsHandle = 'vaults';

export function Layout() {
  const { t } = useTranslation();
  const inVaults = useMatches().some(({ handle }) => handle === vaultsHandle);
  return (
    <div className={inVaults ? 'vaults' : 'sheet'}>
      <main>
        <Outlet />
      </main>
      <footer>{t('app.fictional')}</footer>
    </div>
  );
}
