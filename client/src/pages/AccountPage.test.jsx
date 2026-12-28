import { describe, expect, it, vi } from 'vitest';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Provider } from 'react-redux';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { makeStore } from '../app/store';
import AccountPage from './AccountPage';

const json = (body, status = 200) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });

const USER = {
  id: 1, username: 'ana', role: 'USER', email: 'ana@example.com', firstName: 'Ana', lastName: 'Diaz',
  googleAccount: false, hasPassword: true, passwordChangedAt: '2026-12-01T10:00:00Z',
};
const HOME = {
  id: 3, label: 'Home', firstName: 'Ana', lastName: 'Diaz', phoneNumber: '512-555-0100', addressLine1: '1 Main St',
  addressLine2: null, city: 'Austin', stateCode: 'TX', zipCode: '73301', isDefault: true,
};
const WORK = { ...HOME, id: 5, label: 'Work', addressLine1: '9 Office Rd', isDefault: false };

/** Opens the account page signed in; `answer` handles the account endpoints and records what was sent. */
function openAccount({ user = USER, addresses = [HOME, WORK], answer = () => null } = {}) {
  localStorage.setItem('auth', JSON.stringify({ token: 't', expiresAt: new Date(Date.now() + 3_600_000).toISOString(), user }));
  const calls = [];
  vi.stubGlobal('fetch', vi.fn(async (request) => {
    const url = new URL(request.url);
    const body = ['POST', 'PUT', 'PATCH'].includes(request.method) ? await request.clone().json() : undefined;
    if (url.pathname.startsWith('/api/auth/auth/')) calls.push({ method: request.method, path: url.pathname.replace('/api/auth/auth', ''), body });
    const answered = answer(request.method, url.pathname, body);
    if (answered) return answered;
    if (url.pathname === '/api/auth/auth/me/addresses' && request.method === 'GET') return json(addresses);
    return json({});
  }));
  const router = createMemoryRouter([{ path: '/account', element: <AccountPage /> }], { initialEntries: ['/account'] });
  const store = makeStore();
  render(<Provider store={store}><RouterProvider router={router} /></Provider>);
  return { calls, store };
}

describe('account page', () => {
  it('changes the name and keeps the new sign-in token', async () => {
    const user = userEvent.setup();
    const renamed = { ...USER, firstName: 'Anna' };
    const { calls, store } = openAccount({
      answer: (method, path) => (method === 'PATCH' && path === '/api/auth/auth/me'
        ? json({ token: 'new-token', expiresAt: new Date(Date.now() + 3_600_000).toISOString(), user: renamed }) : null),
    });

    const first = await screen.findByLabelText('First name');
    expect(screen.getByRole('button', { name: 'Save name' })).toBeDisabled();
    await user.clear(first);
    await user.type(first, ' Anna ');
    await user.click(screen.getByRole('button', { name: 'Save name' }));

    expect(await screen.findByText('Name saved')).toBeInTheDocument();
    expect(calls).toContainEqual({ method: 'PATCH', path: '/me', body: { firstName: 'Anna', lastName: 'Diaz' } });
    expect(store.getState().auth).toMatchObject({ token: 'new-token', user: { firstName: 'Anna' } });
  });

  it('shows the server saying the current password is wrong', async () => {
    const user = userEvent.setup();
    openAccount({
      answer: (method, path) => (path === '/api/auth/auth/me/password'
        ? json({ error: 'Check your current password.', details: { currentPassword: "That isn't your current password." } }, 400) : null),
    });

    await user.type(await screen.findByLabelText('Current password'), 'wrong one');
    await user.type(screen.getByLabelText('New password'), 'new password');
    await user.type(screen.getByLabelText('New password again'), 'new passwerd');
    await user.click(screen.getByRole('button', { name: 'Change password' }));
    expect(await screen.findByText("The passwords don't match")).toBeInTheDocument();

    await user.clear(screen.getByLabelText('New password again'));
    await user.type(screen.getByLabelText('New password again'), 'new password');
    await user.click(screen.getByRole('button', { name: 'Change password' }));
    expect(await screen.findByText("That isn't your current password.")).toBeInTheDocument();
  });

  it('offers Google customers an emailed link instead of a password form', async () => {
    const user = userEvent.setup();
    const { calls } = openAccount({
      user: { ...USER, googleAccount: true, hasPassword: false, passwordChangedAt: null },
      answer: (method, path) => (path === '/api/auth/auth/password/forgot' ? json({ message: 'sent' }, 202) : null),
    });

    expect(await screen.findByText(/You sign in with Google/)).toBeInTheDocument();
    expect(screen.queryByLabelText('Current password')).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Email me a link' }));
    expect(await screen.findByText(/We sent a link to ana@example.com/)).toBeInTheDocument();
    expect(calls).toContainEqual({ method: 'POST', path: '/password/forgot', body: { email: 'ana@example.com' } });
  });

  it('adds, moves the default between and deletes saved addresses', async () => {
    const user = userEvent.setup();
    const { calls } = openAccount({
      answer: (method, path, body) => {
        if (method === 'POST' && path === '/api/auth/auth/me/addresses') return json({ ...body, id: 8 }, 201);
        if (method === 'PUT') return json({ ...WORK, isDefault: true });
        if (method === 'DELETE') return new Response(null, { status: 204 });
        return null;
      },
    });

    const work = (await screen.findByText('Work')).closest('li');
    expect(within(screen.getByText('Home').closest('li')).getByText('Default')).toBeInTheDocument();
    await user.click(within(work).getByRole('button', { name: 'Make default' }));
    expect(await screen.findByText('Checkout now starts with this address')).toBeInTheDocument();
    expect(calls).toContainEqual(expect.objectContaining({ method: 'PUT', path: '/me/addresses/5', body: expect.objectContaining({ isDefault: true, label: 'Work' }) }));

    await user.click(screen.getByRole('button', { name: 'Add address' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByLabelText('First name')).toHaveValue('Ana');
    await user.type(within(dialog).getByLabelText('Name for this address (optional)'), 'Gym');
    await user.type(within(dialog).getByLabelText('Address'), '5 Lift St');
    await user.type(within(dialog).getByLabelText('City'), 'Austin');
    await user.click(within(dialog).getByRole('combobox', { name: 'State' }));
    await user.click(within(screen.getByRole('listbox')).getByText('Texas'));
    await user.type(within(dialog).getByLabelText('ZIP code'), '7330');
    await user.type(within(dialog).getByLabelText('Phone'), '512-555-0199');
    await user.click(within(dialog).getByRole('button', { name: 'Add address' }));
    expect(await within(dialog).findByText('Enter a valid ZIP code')).toBeInTheDocument();
    await user.type(within(dialog).getByLabelText('ZIP code'), '1');
    await user.click(within(dialog).getByRole('button', { name: 'Add address' }));
    expect(await screen.findByText('Address added')).toBeInTheDocument();
    expect(calls).toContainEqual({ method: 'POST', path: '/me/addresses', body: {
      firstName: 'Ana', lastName: 'Diaz', phoneNumber: '512-555-0199', addressLine1: '5 Lift St', addressLine2: null,
      city: 'Austin', stateCode: 'TX', zipCode: '73301', label: 'Gym', isDefault: false,
    } });

    await user.click(within(screen.getByText('Work').closest('li')).getByRole('button', { name: 'Delete' }));
    await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Delete address' }));
    expect(await screen.findByText('Address deleted')).toBeInTheDocument();
    expect(calls).toContainEqual({ method: 'DELETE', path: '/me/addresses/5', body: undefined });
  });
});
