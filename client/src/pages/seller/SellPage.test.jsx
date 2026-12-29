import { describe, expect, it, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Provider } from 'react-redux';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { makeStore } from '../../app/store';
import SellPage from './SellPage';

const json = (body, status = 200) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });
const USER = { id: 7, username: 'jane', firstName: 'Jane', lastName: 'Doe', email: 'jane@example.test', role: 'USER' };
const PENDING = {
  id: 4, name: 'Noir Coffee', slug: 'noir-coffee', description: 'Small-batch mugs.', contactEmail: 'shop@example.test',
  status: 'PENDING', statusNote: null, createdAt: '2026-12-20T10:00:00Z', decidedAt: null,
};

/** Opens /sell; `shop` is what GET /sellers/me answers first (null: not applied yet). */
function openSell({ signedIn = true, shop = null, after = PENDING } = {}) {
  if (signedIn) {
    localStorage.setItem('auth', JSON.stringify({ token: 't', expiresAt: new Date(Date.now() + 3_600_000).toISOString(), user: USER }));
  }
  const calls = [];
  let current = shop;
  vi.stubGlobal('fetch', vi.fn(async (request) => {
    const url = new URL(request.url);
    const body = ['POST', 'PUT'].includes(request.method) ? await request.clone().json() : undefined;
    calls.push({ method: request.method, path: url.pathname, body });
    if (url.pathname !== '/api/seller/sellers/me') return json({});
    if (request.method === 'GET') return current ? json(current) : json({ error: "You haven't applied to sell yet." }, 404);
    current = after;
    return json(after, request.method === 'POST' ? 201 : 200);
  }));
  const router = createMemoryRouter([
    { path: '/sell', element: <SellPage /> },
    { path: '/seller', element: <p>Seller dashboard</p> },
  ], { initialEntries: ['/sell'] });
  render(<Provider store={makeStore()}><RouterProvider router={router} /></Provider>);
  return calls;
}

describe('selling on the store', () => {
  it('asks visitors to sign in first', async () => {
    const calls = openSell({ signedIn: false });
    expect(screen.getByRole('heading', { name: 'Sign in to apply' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Sign in' })).toHaveAttribute('href', '/signin');
    expect(calls).toHaveLength(0);
  });

  it('checks the application, sends it tidied up, then shows it is waiting', async () => {
    const user = userEvent.setup({ delay: null });
    const calls = openSell();
    await user.click(await screen.findByRole('button', { name: 'Send application' }));
    expect(screen.getByText('Give your shop a name')).toBeInTheDocument();
    expect(screen.getByText('Enter an email for the store to reach you')).toBeInTheDocument();

    await user.type(screen.getByLabelText('Shop name'), '<Noir>');
    await user.type(screen.getByLabelText('Email for the store'), 'shop@example');
    await user.click(screen.getByRole('button', { name: 'Send application' }));
    expect(screen.getByText("Use letters, numbers, spaces and & ' . , - only")).toBeInTheDocument();
    expect(screen.getByText('Enter a valid email')).toBeInTheDocument();
    expect(calls.filter((c) => c.method === 'POST')).toHaveLength(0);

    await user.clear(screen.getByLabelText('Shop name'));
    await user.type(screen.getByLabelText('Shop name'), '  Noir   Coffee ');
    await user.type(screen.getByLabelText('About your shop (optional)'), '  Small-batch mugs. ');
    await user.type(screen.getByLabelText('Email for the store'), '.test ');
    await user.click(screen.getByRole('button', { name: 'Send application' }));

    expect(await screen.findByRole('heading', { name: 'Your application is with the store' })).toBeInTheDocument();
    expect(calls.find((c) => c.method === 'POST').body)
      .toEqual({ name: 'Noir Coffee', description: 'Small-batch mugs.', contactEmail: 'shop@example.test' });
    expect(screen.getByText(/We'll email shop@example.test when the store decides/)).toBeInTheDocument();
  });

  it('shows why an application was turned down and lets the seller send it again', async () => {
    const user = userEvent.setup({ delay: null });
    const calls = openSell({ shop: { ...PENDING, status: 'REJECTED', statusNote: 'Add what you sell' } });
    expect(await screen.findByText(/The store didn't approve your shop: Add what you sell/)).toBeInTheDocument();
    expect(screen.getByLabelText('Shop name')).toHaveValue('Noir Coffee');
    await user.click(screen.getByRole('button', { name: 'Send again' }));
    expect(await screen.findByRole('heading', { name: 'Your application is with the store' })).toBeInTheDocument();
    expect(calls.find((c) => c.method === 'POST').body.name).toBe('Noir Coffee');
  });

  it('sends open shops to their dashboard', async () => {
    openSell({ shop: { ...PENDING, status: 'APPROVED' } });
    expect(await screen.findByText('Seller dashboard')).toBeInTheDocument();
  });
});
