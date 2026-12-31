import type { Ref } from 'react';
import { useTranslation } from 'react-i18next';
import { formatMoney } from '../money';
import type { Account } from '../queries';

type AccountSelectProps = {
  id: string;
  label: string;
  accounts: Account[];
  value: string;
  onChange: (id: string) => void;
};

export function AccountSelect({ id, label, accounts, value, onChange }: AccountSelectProps) {
  const { t, i18n } = useTranslation();
  return (
    <div>
      <label htmlFor={id}>{label}</label>
      <select id={id} required value={value} onChange={(event) => onChange(event.target.value)}>
        <option value="">{t('payment.choose')}</option>
        {accounts.map((account) => (
          <option key={account.id} value={account.id}>
            {t('payment.accountOption', {
              name: account.name,
              balance: formatMoney(account.balance, account.currency, i18n.language),
            })}
          </option>
        ))}
      </select>
    </div>
  );
}

type TextFieldProps = {
  id: string;
  label: string;
  hint?: string;
  inputMode?: 'text' | 'numeric' | 'decimal';
  maxLength?: number;
  invalid: boolean;
  errorId: string;
  ref?: Ref<HTMLInputElement>;
  value: string;
  onChange: (value: string) => void;
};

export function TextField({ id, label, hint, inputMode, maxLength, invalid, errorId, ref, value, onChange }: TextFieldProps) {
  const describedBy = [hint && `${id}-hint`, invalid && errorId].filter(Boolean).join(' ');
  return (
    <div>
      <label htmlFor={id}>{label}</label>
      {hint && (
        <span className="hint" id={`${id}-hint`}>
          {hint}
        </span>
      )}
      <input
        id={id}
        ref={ref}
        inputMode={inputMode}
        maxLength={maxLength}
        autoComplete="off"
        required
        aria-describedby={describedBy || undefined}
        aria-invalid={invalid}
        value={value}
        onChange={(event) => onChange(event.target.value)}
      />
    </div>
  );
}
