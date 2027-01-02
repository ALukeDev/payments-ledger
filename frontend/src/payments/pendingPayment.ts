import { useSyncExternalStore } from 'react';
import type { PostBody } from '../api/client';

export type PaymentDetails = {
  body: PostBody<'/transfers'>;
  fromName: string;
  toName: string;
  page: '/move-money' | '/pay-someone';
  fromVault: boolean;
};

export type PendingPayment = PaymentDetails & {
  userId: string;
  key: string;
  createdAt: number;
};

const storageKey = 'pendingPayment';
const retryLimit = 12 * 60 * 60 * 1000;
const listeners = new Set<() => void>();

export function savePayment(userId: string, details: PaymentDetails): PendingPayment | null {
  const payment = { ...details, userId, key: crypto.randomUUID(), createdAt: Date.now() };
  return storePayment(payment) ? payment : null;
}

export function storePayment(payment: PendingPayment): boolean {
  try {
    sessionStorage.setItem(storageKey, JSON.stringify(payment));
  } catch {
    return false;
  }
  notify();
  return true;
}

export function findPayment(userId: string): PendingPayment | null {
  const saved = sessionStorage.getItem(storageKey);
  if (saved === null) {
    return null;
  }
  const payment = { page: '/move-money', fromVault: false, ...JSON.parse(saved) } as PendingPayment;
  if (payment.userId !== userId) {
    sessionStorage.removeItem(storageKey);
    return null;
  }
  return payment;
}

export function forgetPayment(): void {
  sessionStorage.removeItem(storageKey);
  notify();
}

export function usePendingPaymentPage(userId: string): PaymentDetails['page'] | null {
  return useSyncExternalStore(subscribe, () => findPayment(userId)?.page ?? null);
}

function subscribe(listener: () => void): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

function notify(): void {
  listeners.forEach((listener) => listener());
}

export function isSafeToSend(payment: PendingPayment): boolean {
  const age = Date.now() - payment.createdAt;
  return age >= 0 && age < retryLimit;
}
