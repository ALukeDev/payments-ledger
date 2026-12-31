import { QueryCache, QueryClient, useInfiniteQuery, useQuery } from '@tanstack/react-query';
import { get, type ApiResult, type GetResponse } from './api/client';

export type Account = GetResponse<'/accounts'>[number];
export type Entry = GetResponse<'/accounts/{id}/entries'>['entries'][number];

class RequestFailed extends Error {
  constructor(readonly status: number | null) {
    super();
  }
}

export const accountsKey = ['accounts'] as const;

export function createQueryClient(onLoggedOut: () => void): QueryClient {
  return new QueryClient({
    queryCache: new QueryCache({
      onError: (error) => {
        if (error instanceof RequestFailed && error.status === 401) {
          onLoggedOut();
        }
      },
    }),
    defaultOptions: { queries: { retry: false, refetchOnReconnect: false, networkMode: 'always' } },
  });
}

export function useAccounts() {
  return useQuery({
    queryKey: accountsKey,
    queryFn: async ({ signal }) => bodyOf(await get('/accounts', { signal })),
  });
}

export function useAccount(id: string) {
  return useQuery({
    queryKey: [...accountsKey, id],
    queryFn: async ({ signal }) => bodyOf(await get('/accounts/{id}', { path: { id }, signal })),
  });
}

export function useEntries(accountId: string) {
  return useInfiniteQuery({
    queryKey: [...accountsKey, accountId, 'entries'],
    queryFn: async ({ pageParam, signal }) =>
      bodyOf(
        await get('/accounts/{id}/entries', {
          path: { id: accountId },
          query: pageParam === null ? {} : { before: pageParam },
          signal,
        }),
      ),
    initialPageParam: null as string | null,
    getNextPageParam: (page) => page.nextBefore,
  });
}

export function isAccountMissing(error: Error | null): boolean {
  return error instanceof RequestFailed && (error.status === 404 || error.status === 400);
}

function bodyOf<T>(result: ApiResult<T>): T {
  if (result.kind === 'ok') {
    return result.body;
  }
  throw new RequestFailed(result.kind === 'problem' ? result.status : null);
}
