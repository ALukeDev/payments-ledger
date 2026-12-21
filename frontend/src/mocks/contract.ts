import { HttpResponse } from 'msw';
import type { Problem, ProblemCode } from '../api/client';

export function problem(status: number, code: ProblemCode): HttpResponse<Problem> {
  return HttpResponse.json<Problem>(
    { status, code, detail: code },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  );
}
