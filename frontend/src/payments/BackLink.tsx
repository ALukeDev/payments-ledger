import { useTranslation } from 'react-i18next';
import { Link, useSearchParams } from 'react-router';

export function useVaultParam(): string | null {
  return useSearchParams()[0].get('vault');
}

export function BackLink({ vault, className }: { vault: string | null; className?: string }) {
  const { t } = useTranslation();
  return (
    <Link to={vault === null ? '/' : `/vaults/${encodeURIComponent(vault)}`} className={className}>
      {vault === null ? t('payment.backToAccounts') : t('payment.backToVault')}
    </Link>
  );
}
