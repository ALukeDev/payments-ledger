import { QueryCache, QueryClient, useQuery } from '@tanstack/react-query';
import { get, type ApiResult, type GetResponse } from './api/client';

export type Account = GetResponse<'/accounts'>[number];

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
    queryFn: async ({ signal }) => bodyOf(await get('/accounts', signal)),
  });
}

function bodyOf<T>(result: ApiResult<T>): T {
  if (result.kind === 'ok') {
    return result.body;
  }
  throw new RequestFailed(result.kind === 'problem' ? result.status : null);
}
