import type { RouteObject } from 'react-router';
import { requireUser } from './auth';
import { CompletePasswordResetPage } from './pages/CompletePasswordResetPage';
import { CompleteRegistrationPage } from './pages/CompleteRegistrationPage';
import { ErrorPage } from './pages/ErrorPage';
import { HomePage } from './pages/HomePage';
import { Layout } from './pages/Layout';
import { LogInPage } from './pages/LogInPage';
import { RequestLinkPage } from './pages/RequestLinkPage';
import { RequestPasswordResetPage } from './pages/RequestPasswordResetPage';
import { SignedInLayout } from './pages/SignedInLayout';

export const routes: RouteObject[] = [
  {
    element: <Layout />,
    children: [
      { path: 'register', element: <RequestLinkPage /> },
      { path: 'register/complete', element: <CompleteRegistrationPage /> },
      { path: 'login', element: <LogInPage /> },
      { path: 'password-reset', element: <RequestPasswordResetPage /> },
      { path: 'password-reset/complete', element: <CompletePasswordResetPage /> },
      {
        id: 'signed-in',
        loader: requireUser,
        element: <SignedInLayout />,
        errorElement: <ErrorPage />,
        children: [{ index: true, element: <HomePage /> }],
      },
    ],
  },
];
