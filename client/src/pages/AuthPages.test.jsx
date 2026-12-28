import { describe, expect, it, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Provider } from 'react-redux';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { makeStore } from '../app/store';
import { ForgotPasswordPage, ResetPasswordPage, SignInPage } from './AuthPages';

const json = (body, status = 200) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });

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

/** Answers the password endpoints with the given handler and records what was sent. */
function stubAuth(answer) {
  const requests = [];
  vi.stubGlobal('fetch', vi.fn(async (request) => {
    const url = new URL(request.url);
    if (url.pathname.startsWith('/api/auth/auth/password/')) {
      const body = await request.clone().json();
      requests.push({ path: url.pathname, body });
      return answer(url.pathname, body);
    }
    return json([]);
  }));
  return requests;
}

function open(path, element) {
  const router = createMemoryRouter([
    { path: path.split('?')[0], element },
    { path: '/', element: <p>home page</p> },
    { path: '/forgot-password', element: <p>forgot page</p> },
  ], { initialEntries: [path] });
  const store = makeStore();
  render(<Provider store={store}><RouterProvider router={router} /></Provider>);
  return { router, store };
}

describe('forgot password', () => {
  it('asks for a link and says the same thing whether or not the email has an account', async () => {
    const user = userEvent.setup();
    const message = "If an account uses that email, we've sent it a link to choose a new password.";
    const requests = stubAuth(() => json({ message }, 202));
    open('/forgot-password', <ForgotPasswordPage />);

    await user.type(screen.getByLabelText('Email'), '  ana@example.com ');
    await user.click(screen.getByRole('button', { name: 'Send reset link' }));

    expect(await screen.findByRole('heading', { name: 'Check your email' })).toBeInTheDocument();
    expect(screen.getByText(message)).toBeInTheDocument();
    expect(screen.getByText('ana@example.com')).toBeInTheDocument();
    expect(requests).toEqual([{ path: '/api/auth/auth/password/forgot', body: { email: 'ana@example.com' } }]);
  });

  it('explains when there were too many tries', async () => {
    const user = userEvent.setup();
    stubAuth(() => new Response('', { status: 429 }));
    open('/forgot-password', <ForgotPasswordPage />);

    await user.type(screen.getByLabelText('Email'), 'ana@example.com');
    await user.click(screen.getByRole('button', { name: 'Send reset link' }));

    expect(await screen.findByText('Too many tries. Wait a minute, then try again.')).toBeInTheDocument();
  });
});

describe('reset password', () => {
  const signedIn = {
    token: 'jwt', expiresAt: new Date(Date.now() + 3_600_000).toISOString(),
    user: { id: 1, username: 'ana', role: 'USER', email: 'ana@example.com', firstName: 'Ana', lastName: 'Diaz' },
  };

  it('saves the new password, signs in and drops the token from the address', async () => {
    const user = userEvent.setup();
    const requests = stubAuth(() => json(signedIn));
    const { router, store } = open('/reset-password?token=secret-token', <ResetPasswordPage />);

    await screen.findByRole('heading', { name: 'Choose a new password' });
    expect(router.state.location.search).toBe('');

    await user.type(screen.getByLabelText('New password'), 'new-password-1');
    await user.type(screen.getByLabelText('New password again'), 'new-password-2');
    await user.click(screen.getByRole('button', { name: 'Save new password' }));
    expect(await screen.findByText("The passwords don't match")).toBeInTheDocument();
    expect(requests).toEqual([]);

    await user.clear(screen.getByLabelText('New password again'));
    await user.type(screen.getByLabelText('New password again'), 'new-password-1');
    await user.click(screen.getByRole('button', { name: 'Save new password' }));

    expect(await screen.findByText('home page')).toBeInTheDocument();
    expect(requests).toEqual([{ path: '/api/auth/auth/password/reset', body: { token: 'secret-token', password: 'new-password-1' } }]);
    expect(store.getState().auth.user.username).toBe('ana');
  });

  it('offers a new link when this one has expired', async () => {
    const user = userEvent.setup();
    const error = 'This link has expired or was already used. Ask for a new one.';
    stubAuth(() => json({ error }, 400));
    open('/reset-password?token=old-token', <ResetPasswordPage />);

    await user.type(await screen.findByLabelText('New password'), 'new-password-1');
    await user.type(screen.getByLabelText('New password again'), 'new-password-1');
    await user.click(screen.getByRole('button', { name: 'Save new password' }));

    expect(await screen.findByText(error)).toBeInTheDocument();
    await user.click(screen.getByRole('link', { name: 'New link' }));
    expect(await screen.findByText('forgot page')).toBeInTheDocument();
  });

  it('asks for the email link again when the address has no token', async () => {
    open('/reset-password', <ResetPasswordPage />);
    expect(await screen.findByRole('heading', { name: 'Reset link incomplete' })).toBeInTheDocument();
  });
});
