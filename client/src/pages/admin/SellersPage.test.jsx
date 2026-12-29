import { describe, expect, it, vi } from 'vitest';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Provider } from 'react-redux';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { makeStore } from '../../app/store';
import { SellerDetailPage } from './SellersPage';

const json = (body, status = 200) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });
const SHOP = {
  id: 5, name: 'Noir Coffee', slug: 'noir-coffee', description: 'Small-batch mugs.', ownerUsername: 'jane', ownerUserId: 7,
  contactEmail: 'shop@example.test', status: 'PENDING', statusNote: null, createdAt: '2026-12-20T10:00:00Z',
  updatedAt: '2026-12-20T10:00:00Z', decidedAt: null, decidedBy: null, catalogUpToDate: true,
};

function openShop(shop = SHOP) {
  const calls = [];
  let current = shop;
  vi.stubGlobal('fetch', vi.fn(async (request) => {
    const url = new URL(request.url);
    if (request.method === 'POST') {
      const body = await request.clone().json();
      calls.push({ path: url.pathname, body });
      const action = url.pathname.split('/').pop();
      const status = { approve: 'APPROVED', reject: 'REJECTED', suspend: 'SUSPENDED', reinstate: 'APPROVED' }[action];
      current = { ...current, status, statusNote: body.reason ?? null, decidedAt: '2026-12-21T10:00:00Z', decidedBy: 'boss' };
      return json(current);
    }
    return url.pathname === '/api/seller/admin/sellers/5' ? json(current) : json({});
  }));
  const router = createMemoryRouter([{ path: '/admin/sellers/:id', element: <SellerDetailPage /> }], { initialEntries: ['/admin/sellers/5'] });
  render(<Provider store={makeStore()}><RouterProvider router={router} /></Provider>);
  return calls;
}

describe('deciding on a seller', () => {
  it('needs a reason to reject, and sends it', async () => {
    const user = userEvent.setup({ delay: null });
    const calls = openShop();
    await user.click(await screen.findByRole('button', { name: 'Reject' }));
    const dialog = screen.getByRole('dialog', { name: 'Reject this application?' });
    await user.click(within(dialog).getByRole('button', { name: 'Reject' }));
    expect(within(dialog).getByText('Tell the seller why')).toBeInTheDocument();
    expect(calls).toHaveLength(0);

    await user.type(within(dialog).getByLabelText(/Reason/), '  Add what you sell ');
    await user.click(within(dialog).getByRole('button', { name: 'Reject' }));
    expect(await screen.findByText('Application rejected')).toBeInTheDocument();
    expect(calls).toEqual([{ path: '/api/seller/admin/sellers/5/reject', body: { reason: 'Add what you sell' } }]);
    expect(await screen.findByText('Reason given: Add what you sell')).toBeInTheDocument();
  });

  it('approves without a reason, then offers to suspend', async () => {
    const user = userEvent.setup({ delay: null });
    const calls = openShop();
    await user.click(await screen.findByRole('button', { name: 'Approve' }));
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Approve' }));
    expect(await screen.findByText('Shop approved')).toBeInTheDocument();
    expect(calls).toEqual([{ path: '/api/seller/admin/sellers/5/approve', body: {} }]);
    expect(await screen.findByRole('button', { name: 'Suspend' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Open the shop page' })).toHaveAttribute('href', '/shops/noir-coffee');
  });
});
