import { useEffect, useState } from 'react';
import { useLocation, useNavigate } from 'react-router';

function tokenFromHash(hash: string): string | null {
  return new URLSearchParams(hash.slice(1)).get('token') || null;
}

export function useLinkToken(): string | null {
  const location = useLocation();
  const navigate = useNavigate();
  const [token, setToken] = useState(() => tokenFromHash(location.hash));

  useEffect(() => {
    const linkToken = tokenFromHash(location.hash);
    if (linkToken !== null) {
      setToken(linkToken);
    }
    if (location.hash) {
      void navigate({ pathname: location.pathname, search: location.search }, { replace: true });
    }
  }, [location, navigate]);

  return token;
}
