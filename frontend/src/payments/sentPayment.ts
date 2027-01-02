import type { PaymentDetails } from './pendingPayment';

let latest: PaymentDetails | null = null;

export function rememberSent(payment: PaymentDetails): void {
  latest = payment;
}

export function sentFrom(accountId: string | undefined): PaymentDetails | null {
  return latest?.body.fromAccountId === accountId ? latest : null;
}

export function forgetSent(): void {
  latest = null;
}
