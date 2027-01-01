import type { components, paths } from './schema';

export type Problem = components['schemas']['Problem'];
export type ProblemCode = components['schemas']['ProblemCode'];

export type ApiResult<T> =
  | { kind: 'ok'; status: number; body: T }
  | { kind: 'problem'; status: number; problem: Problem }
  | { kind: 'no-reply' };

type JsonBody<Operation> = Operation extends {
  requestBody: { content: { 'application/json': infer Body } };
}
  ? Body
  : never;

type PostPath = {
  [P in keyof paths]: JsonBody<paths[P]['post']> extends never ? never : P;
}[keyof paths];

export type PostBody<P extends PostPath> = JsonBody<paths[P]['post']>;

export type PostResponse<P extends PostPath> = paths[P]['post'] extends {
  responses: { 200: { content: { 'application/json': infer Body } } };
}
  ? Body
  : void;

type PostOptions<P extends PostPath> = paths[P]['post'] extends { parameters: { header: infer Headers } }
  ? [options: { headers: Headers & Record<string, string>; timeout?: number; path?: never }]
  : paths[P]['post'] extends { parameters: { path: infer Values } }
    ? [options: { headers?: never; timeout?: number; path: Values }]
    : [options?: { headers?: never; timeout?: number; path?: never }];

type GetPath = {
  [P in keyof paths]: paths[P]['get'] extends { responses: { 200: unknown } } ? P : never;
}[keyof paths];

type PathOption<P extends GetPath> = paths[P]['get'] extends { parameters: { path: infer Values } }
  ? { path: Values }
  : unknown;

type QueryOption<P extends GetPath> = paths[P]['get'] extends { parameters: { query?: infer Values } }
  ? { query?: Values }
  : unknown;

type GetOptions<P extends GetPath> = { signal?: AbortSignal } & PathOption<P> & QueryOption<P>;

type DeletePath = {
  [P in keyof paths]: paths[P]['delete'] extends { responses: unknown } ? P : never;
}[keyof paths];

export type GetResponse<P extends GetPath> = paths[P]['get'] extends {
  responses: { 200: { content: { 'application/json': infer Body } } };
}
  ? Body
  : never;

export function post<P extends PostPath>(
  path: P,
  body: PostBody<P>,
  ...[options]: PostOptions<P>
): Promise<ApiResult<PostResponse<P>>> {
  return send(
    fillIn(path, options?.path as UntypedOptions['path']),
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', ...csrfHeader(), ...options?.headers },
      body: JSON.stringify(body),
      signal: options?.timeout ? AbortSignal.timeout(options.timeout) : null,
    },
    async (response) => (response.status === 200 ? response.json() : undefined) as PostResponse<P>,
  );
}

export function get<P extends GetPath>(path: P, options: GetOptions<P>): Promise<ApiResult<GetResponse<P>>> {
  const { signal, path: pathValues, query } = options as UntypedOptions;
  return send(
    fillIn(path, pathValues, query),
    { method: 'GET', headers: { Accept: 'application/json' }, signal: signal ?? null },
    (response) => response.json(),
  );
}

export function del(path: DeletePath): Promise<ApiResult<void>> {
  return send(path, { method: 'DELETE', headers: csrfHeader() });
}

type UntypedOptions = {
  signal?: AbortSignal;
  path?: Record<string, string>;
  query?: Record<string, string | number>;
};

function fillIn(path: string, pathValues: UntypedOptions['path'] = {}, query: UntypedOptions['query'] = {}): string {
  const filled = path.replace(/{(\w+)}/g, (_, name: string) => encodeURIComponent(pathValues[name] ?? ''));
  const search = new URLSearchParams(Object.entries(query).map(([name, value]) => [name, String(value)]));
  return search.size > 0 ? `${filled}?${search}` : filled;
}

async function send<T = void>(
  path: string,
  init: RequestInit,
  readBody: (response: Response) => Promise<T> = async () => undefined as T,
): Promise<ApiResult<T>> {
  try {
    const response = await fetch(`/api${path}`, { ...init, credentials: 'same-origin' });
    return await toResult(response, () => readBody(response));
  } catch (error) {
    if (init.signal?.aborted && (init.signal.reason as Error).name !== 'TimeoutError') {
      throw error;
    }
    return { kind: 'no-reply' };
  }
}

async function toResult<T>(response: Response, readBody: () => Promise<T>): Promise<ApiResult<T>> {
  if (response.status >= 500) {
    return { kind: 'no-reply' };
  }
  if (response.ok) {
    return { kind: 'ok', status: response.status, body: await readBody() };
  }
  return { kind: 'problem', status: response.status, problem: await readProblem(response) };
}

async function readProblem(response: Response): Promise<Problem> {
  try {
    return (await response.json()) as Problem;
  } catch {
    return { status: response.status };
  }
}

function csrfHeader(): Record<string, string> {
  const token = document.cookie
    .split('; ')
    .find((cookie) => cookie.startsWith('XSRF-TOKEN='))
    ?.slice('XSRF-TOKEN='.length);
  return token ? { 'X-XSRF-TOKEN': decodeURIComponent(token) } : {};
}
