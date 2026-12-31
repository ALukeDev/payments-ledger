import { redirect, useRouteLoaderData, type LoaderFunctionArgs } from 'react-router';
import { get, type GetResponse } from './api/client';

export type CurrentUser = GetResponse<'/users/me'>;

export const signedInRouteId = 'signed-in';

export class BankUnreachable extends Error {}

export async function requireUser({ request }: LoaderFunctionArgs): Promise<CurrentUser> {
  const result = await get('/users/me', { signal: request.signal });
  if (result.kind === 'ok') {
    return result.body;
  }
  if (result.kind === 'problem' && result.status === 401) {
    throw redirect('/login');
  }
  throw new BankUnreachable();
}

export function useCurrentUser(): CurrentUser {
  return useRouteLoaderData<CurrentUser>(signedInRouteId)!;
}
