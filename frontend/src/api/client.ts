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

export async function post<P extends PostPath>(path: P, body: PostBody<P>): Promise<ApiResult<void>> {
  let response: Response;
  try {
    response = await fetch(`/api${path}`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', ...csrfHeader() },
      body: JSON.stringify(body),
      credentials: 'same-origin',
    });
  } catch {
    return { kind: 'no-reply' };
  }
  return toResult(response, async () => undefined);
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
