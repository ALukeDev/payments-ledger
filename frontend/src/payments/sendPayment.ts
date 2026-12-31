import { post } from '../api/client';
import { isSafeToSend, type PendingPayment } from './pendingPayment';

export type Answer =
  | 'sent'
  | 'insufficient-funds'
  | 'rejected'
  | 'password-needed'
  | 'logged-out'
  | 'unknown'
  | 'cannot-tell';

const replyTimeout = 15_000;

export async function sendPayment(payment: PendingPayment, mayHaveBeenSent: boolean): Promise<Answer> {
  if (!isSafeToSend(payment)) {
    return 'cannot-tell';
  }
  const result = await post('/transfers', payment.body, {
    headers: { 'Idempotency-Key': payment.key },
    timeout: replyTimeout,
  });
  if (result.kind === 'ok') {
    return 'sent';
  }
  if (result.kind === 'no-reply') {
    return 'unknown';
  }
  switch (result.status) {
    case 401:
      return 'logged-out';
    case 403:
      return result.problem.code === 'reauthentication_required' ? 'password-needed' : 'unknown';
    case 429:
      return 'unknown';
    default:
      if (result.problem.code === 'insufficient_funds') {
        return 'insufficient-funds';
      }
      return mayHaveBeenSent ? 'cannot-tell' : 'rejected';
  }
}
