import type { TFunction } from 'i18next';
import type { Problem, ProblemCode } from './client';

const translated = ['password_breached', 'too_many_attempts', 'demo_full'] as const satisfies readonly ProblemCode[];

export function problemMessage(t: TFunction, problem: Problem): string {
  const code = translated.find((known) => known === problem.code);
  return code ? t(`errors.${code}`) : t('errors.unexpected');
}
