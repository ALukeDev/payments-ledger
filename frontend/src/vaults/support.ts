import { useEffect, useState } from 'react';

let supported: boolean | undefined;

export function canShow3d(): boolean {
  supported ??= hasWebGl();
  return supported;
}

function hasWebGl() {
  if (typeof WebGL2RenderingContext === 'undefined') {
    return false;
  }
  const context = document.createElement('canvas').getContext('webgl2');
  context?.getExtension('WEBGL_lose_context')?.loseContext();
  return context !== null;
}

export const loadVaultsPage = () => import('./VaultsPage');

export function useVaultsReady(): boolean {
  const [ready, setReady] = useState(false);
  useEffect(() => {
    let watching = true;
    if (canShow3d()) {
      loadVaultsPage().then(
        () => watching && setReady(true),
        () => undefined,
      );
    }
    return () => {
      watching = false;
    };
  }, []);
  return ready;
}

const reducedMotion = '(prefers-reduced-motion: reduce)';

export function prefersReducedMotion(): boolean {
  return window.matchMedia?.(reducedMotion).matches ?? false;
}
