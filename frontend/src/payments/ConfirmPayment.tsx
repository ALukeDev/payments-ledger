import { useLayoutEffect, useRef, useState, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';

type Props = {
  children: ReactNode;
  sendLabel: string;
  discouraged?: boolean;
  onSend: () => boolean;
  onChange: () => void;
};

export function ConfirmPayment({ children, sendLabel, discouraged = false, onSend, onChange }: Props) {
  const { t } = useTranslation();
  const heading = useRef<HTMLHeadingElement>(null);
  const [notSaved, setNotSaved] = useState(false);
  useLayoutEffect(() => heading.current?.focus(), []);

  const change = (
    <button type="button" className={discouraged ? undefined : 'secondary'} onClick={onChange}>
      {t('payment.change')}
    </button>
  );
  return (
    <>
      <h1 ref={heading} tabIndex={-1}>
        {t('payment.confirmTitle')}
      </h1>
      {children}
      <div role="status">
        {notSaved && (
          <p className="message" data-tone="error">
            {t('payment.notSaved')}
          </p>
        )}
      </div>
      <p className="actions">
        {discouraged && change}
        <button type="button" className={discouraged ? 'secondary' : undefined} onClick={() => setNotSaved(!onSend())}>
          {sendLabel}
        </button>
        {!discouraged && change}
      </p>
    </>
  );
}
