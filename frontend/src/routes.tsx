import { Navigate, type RouteObject } from 'react-router';
import { CompleteRegistrationPage } from './pages/CompleteRegistrationPage';
import { Layout } from './pages/Layout';
import { LogInPage } from './pages/LogInPage';
import { RequestLinkPage } from './pages/RequestLinkPage';

export const routes: RouteObject[] = [
  {
    element: <Layout />,
    children: [
      { index: true, element: <Navigate to="/register" replace /> },
      { path: 'register', element: <RequestLinkPage /> },
      { path: 'register/complete', element: <CompleteRegistrationPage /> },
      { path: 'login', element: <LogInPage /> },
    ],
  },
];
