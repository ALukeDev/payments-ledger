import type { RouteObject } from 'react-router';
import { requireUser, signedInRouteId } from './auth';
import { AccountPage } from './pages/AccountPage';
import { AccountsPage } from './pages/AccountsPage';
import { CompletePasswordResetPage } from './pages/CompletePasswordResetPage';
import { CompleteRegistrationPage } from './pages/CompleteRegistrationPage';
import { ErrorPage } from './pages/ErrorPage';
import { Layout } from './pages/Layout';
import { LogInPage } from './pages/LogInPage';
import { MoveMoneyPage } from './pages/MoveMoneyPage';
import { OpenAccountPage } from './pages/OpenAccountPage';
import { PaySomeonePage } from './pages/PaySomeonePage';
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
        id: signedInRouteId,
        loader: requireUser,
        element: <SignedInLayout />,
        errorElement: <ErrorPage />,
        children: [
          { index: true, element: <AccountsPage /> },
          { path: 'move-money', element: <MoveMoneyPage /> },
          { path: 'pay-someone', element: <PaySomeonePage /> },
          { path: 'accounts/new', element: <OpenAccountPage /> },
          { path: 'accounts/:accountId', element: <AccountPage /> },
        ],
      },
    ],
  },
];
