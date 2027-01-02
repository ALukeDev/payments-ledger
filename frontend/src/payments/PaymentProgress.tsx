import { useQueryClient } from '@tanstack/react-query';
import { useEffect, useLayoutEffect, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, useNavigate } from 'react-router';
import { formatMoney } from '../money';
import { EnterPasswordAgain } from '../pages/EnterPasswordAgain';
import { Outcome } from '../pages/Outcome';
import { accountsKey } from '../queries';
import { BackLink } from './BackLink';
import { forgetPayment, storePayment, type PendingPayment } from './pendingPayment';
import { sendPayment, type Answer } from './sendPayment';
import { rememberSent } from './sentPayment';

const retryDelays = [1_000, 2_000, 4_000, 8_000, 15_000];

type Progress = 'sending' | 'checking' | 'paused' | Exclude<Answer, 'unknown' | 'logged-out'>;

type Props = {
  payment: PendingPayment;
  resumed: boolean;
  onStartAgain: () => void;
};

export function PaymentProgress({ payment, resumed, onStartAgain }: Props) {
  const { t, i18n } = useTranslation();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [progress, setProgress] = useState<Progress>(resumed ? 'checking' : 'sending');
  const [round, setRound] = useState(0);
  const heading = useRef<HTMLHeadingElement>(null);
  useLayoutEffect(() => heading.current?.focus(), []);

  useEffect(() => {
    let watching = true;
    let timer = setTimeout(() => void attempt(0), 0);

    async function attempt(attempts: number) {
      const answer = await sendPayment(payment, resumed || round > 0 || attempts > 0);
      if (!watching) {
        return;
      }
      if (answer === 'logged-out') {
        await navigate('/login', { replace: true });
      } else if (answer === 'unknown') {
        const delay = retryDelays[attempts];
        setProgress(delay === undefined ? 'paused' : 'checking');
        if (delay !== undefined) {
          timer = setTimeout(() => void attempt(attempts + 1), delay);
        }
      } else {
        if (answer !== 'cannot-tell') {
          forgetPayment();
        }
        void queryClient.resetQueries({ queryKey: accountsKey });
        if (answer === 'sent' && payment.fromVault) {
          rememberSent(payment);
          await navigate(`/vaults/${payment.body.fromAccountId}`, { replace: true });
          return;
        }
        setProgress(answer);
      }
    }

    return () => {
      watching = false;
      clearTimeout(timer);
    };
  }, [payment, resumed, round, navigate, queryClient]);

  const names = {
    amount: formatMoney(payment.body.amount, payment.body.currency, i18n.language),
    from: payment.fromName,
    to: payment.toName,
  };

  if (progress === 'password-needed') {
    return (
      <EnterPasswordAgain
        cancelLabel={t('payment.doNotSend')}
        onCancel={onStartAgain}
        onAccepted={() => {
          if (!storePayment(payment)) {
            return t('payment.notSaved');
          }
          setProgress('sending');
          setRound(round + 1);
          return null;
        }}
      >
        <p>{t('payment.passwordNeeded', names)}</p>
      </EnterPasswordAgain>
    );
  }
  if (progress === 'sent') {
    return (
      <Outcome title={t('payment.sentTitle')} tone="success">
        <p>{t('payment.sent', names)}</p>
        <p className="actions">
          <Link className="button" to="/">
            {t('payment.backToAccounts')}
          </Link>
        </p>
      </Outcome>
    );
  }
  if (progress === 'insufficient-funds' || progress === 'rejected') {
    return (
      <Outcome title={t('payment.rejectedTitle')} tone="error">
        <p>{progress === 'rejected' ? t('payment.rejected') : t('payment.insufficientFunds', names)}</p>
        <p className="actions">
          <button type="button" onClick={onStartAgain}>
            {t('payment.startAgain')}
          </button>
          <BackLink vault={payment.fromVault ? payment.body.fromAccountId : null} />
        </p>
      </Outcome>
    );
  }
  if (progress === 'cannot-tell') {
    return (
      <Outcome title={t('payment.cannotTellTitle')} tone="error">
        <p>{t('payment.cannotTell', names)}</p>
        <p className="actions">
          <Link className="button" to={`/accounts/${payment.body.fromAccountId}`} onClick={forgetPayment}>
            {t('payment.checkHistory', names)}
          </Link>
        </p>
      </Outcome>
    );
  }

  return (
    <>
      <h1 ref={heading} tabIndex={-1}>
        {progress === 'sending' ? t('payment.sendingTitle') : t('payment.checkingTitle')}
      </h1>
      <div role="status">
        <p className="message">
          {progress === 'sending' && t('payment.sending', names)}
          {progress === 'checking' && t('payment.checking', names)}
          {progress === 'paused' && t('payment.paused', names)}
        </p>
      </div>
      {progress === 'paused' && (
        <p className="actions">
          <button
            type="button"
            onClick={() => {
              setProgress('checking');
              setRound(round + 1);
            }}
          >
            {t('payment.checkAgain')}
          </button>
        </p>
      )}
    </>
  );
}
