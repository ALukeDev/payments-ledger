import { useState, type ReactNode } from 'react';
import { useCurrentUser } from '../auth';
import { PaymentProgress } from './PaymentProgress';
import { findPayment, savePayment, type PaymentDetails, type PendingPayment } from './pendingPayment';

type Props = { children: (send: (details: PaymentDetails) => boolean) => ReactNode };

export function PaymentFlow({ children }: Props) {
  const user = useCurrentUser();
  const [current, setCurrent] = useState<{ payment: PendingPayment; resumed: boolean } | null>(() => {
    const payment = findPayment(user.id);
    return payment && { payment, resumed: true };
  });

  function send(details: PaymentDetails): boolean {
    const payment = savePayment(user.id, details);
    if (payment !== null) {
      setCurrent({ payment, resumed: false });
    }
    return payment !== null;
  }

  if (current !== null) {
    return <PaymentProgress {...current} onStartAgain={() => setCurrent(null)} />;
  }
  return children(send);
}
