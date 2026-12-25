import { describe, expect, it } from 'vitest';
import { render, screen } from '@testing-library/react';
import { Provider } from 'react-redux';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { makeStore } from '../app/store';
import { SignInPage } from './AuthPages';

function signedInAt(from) {
  localStorage.setItem('auth', JSON.stringify({
    token: 't', expiresAt: new Date(Date.now() + 3_600_000).toISOString(),
    user: { id: 1, username: 'ana', role: 'USER' },
  }));
  const router = createMemoryRouter([
    { path: '/signin', element: <SignInPage /> },
    { path: '/', element: <p>home page</p> },
    { path: '/orders', element: <p>orders page</p> },
  ], { initialEntries: [{ pathname: '/signin', state: { from } }] });
  render(<Provider store={makeStore()}><RouterProvider router={router} /></Provider>);
}

describe('after sign-in', () => {
  it('returns to the page that asked for sign-in', async () => {
    signedInAt('/orders');
    expect(await screen.findByText('orders page')).toBeInTheDocument();
  });

  it('never redirects to another site', async () => {
    signedInAt('//evil.example.com');
    expect(await screen.findByText('home page')).toBeInTheDocument();
  });
});
