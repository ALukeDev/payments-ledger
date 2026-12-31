import type { Ref } from 'react';
import { useTranslation } from 'react-i18next';

type Props = {
  ref: Ref<HTMLInputElement>;
  label: string;
  value: string;
  onChange: (value: string) => void;
};

export function NewPasswordField({ ref, label, value, onChange }: Props) {
  const { t } = useTranslation();
  return (
    <div>
      <label htmlFor="password">{label}</label>
      <span className="hint" id="password-hint">
        {t('newPassword.hint')}
      </span>
      <input
        id="password"
        ref={ref}
        type="password"
        autoComplete="new-password"
        required
        minLength={15}
        maxLength={128}
        aria-describedby="password-hint"
        value={value}
        onChange={(event) => onChange(event.target.value)}
      />
    </div>
  );
}
