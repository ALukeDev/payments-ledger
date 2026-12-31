import { useLayoutEffect, useRef, type ReactNode } from 'react';

type Props = {
  title: string;
  tone?: 'success' | 'error';
  children: ReactNode;
};

export function Outcome({ title, tone, children }: Props) {
  const heading = useRef<HTMLHeadingElement>(null);
  useLayoutEffect(() => heading.current?.focus(), [title]);
  return (
    <>
      <h1 ref={heading} tabIndex={-1}>
        {title}
      </h1>
      <div className="message" data-tone={tone}>
        {children}
      </div>
    </>
  );
}
