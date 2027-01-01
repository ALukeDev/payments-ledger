import type { RouteObject } from 'react-router';
import { requireUser, signedInRouteId } from './auth';
import { AccountPage } from './pages/AccountPage';
import { AccountsPage } from './pages/AccountsPage';
import { AddTestMoneyPage } from './pages/AddTestMoneyPage';
import { CompletePasswordResetPage } from './pages/CompletePasswordResetPage';
import { CompleteRegistrationPage } from './pages/CompleteRegistrationPage';
import { ErrorPage } from './pages/ErrorPage';
import { Layout, vaultsHandle } from './pages/Layout';
import { LogInPage } from './pages/LogInPage';
import { LoggedOutLayout } from './pages/Masthead';
import { MoveMoneyPage } from './pages/MoveMoneyPage';
import { OpenAccountPage } from './pages/OpenAccountPage';
import { PaySomeonePage } from './pages/PaySomeonePage';
import { RequestLinkPage } from './pages/RequestLinkPage';
import { RequestPasswordResetPage } from './pages/RequestPasswordResetPage';
import { SignedInLayout } from './pages/SignedInLayout';
import { loadVaultsPage } from './vaults/support';

export const routes: RouteObject[] = [
  {
    element: <Layout />,
    children: [
      {
        element: <LoggedOutLayout />,
        children: [
          { path: 'register', element: <RequestLinkPage /> },
          { path: 'register/complete', element: <CompleteRegistrationPage /> },
          { path: 'login', element: <LogInPage /> },
          { path: 'password-reset', element: <RequestPasswordResetPage /> },
          { path: 'password-reset/complete', element: <CompletePasswordResetPage /> },
        ],
      },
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
          {
            path: 'vaults/:accountId?',
            handle: vaultsHandle,
            lazy: async () => ({ Component: (await loadVaultsPage()).VaultsPage }),
          },
          { path: 'accounts/:accountId/add-test-money', element: <AddTestMoneyPage /> },
        ],
      },
    ],
  },
];
