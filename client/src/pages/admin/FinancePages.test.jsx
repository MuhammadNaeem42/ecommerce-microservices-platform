import { afterEach, describe, expect, it, vi } from 'vitest';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Provider } from 'react-redux';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { makeStore } from '../../app/store';
import { AdminCommissionPage, AdminPayoutPage } from './FinancePages';

const json = (body, status = 200) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });
const PAYOUT = {
  id: 9, sellerId: 4, shopName: 'Noir Coffee', amount: 30, currency: 'usd', status: 'REQUESTED', accountTitle: 'Noir Coffee Ltd',
  bankName: 'City Bank', accountNumber: 'PK36SCBL0000001123456702', requestedAt: '2026-12-30T10:00:00Z', requestedBy: 'noir',
  decidedAt: null, decidedBy: null, transferReference: null, note: null,
};
const COMMISSION = {
  standard: { id: null, name: 'Standard', rate: 10, since: null },
  categories: [], sellers: [],
  history: [{ id: 1, at: '2026-12-29T10:00:00Z', scope: 'DEFAULT', targetId: null, name: 'Standard', rate: 10, by: null }],
};

function open(path, element, routePath) {
  const sent = [];
  vi.stubGlobal('fetch', vi.fn(async (request) => {
    const url = new URL(request.url);
    if (request.method !== 'GET') {
      const body = await request.clone().json();
      sent.push({ method: request.method, path: url.pathname, body });
      if (url.pathname.includes('/commission/')) return json(COMMISSION);
      return json({ ...PAYOUT, status: url.pathname.endsWith('/paid') ? 'PAID' : 'REJECTED' });
    }
    if (url.pathname === '/api/finance/admin/finance/payouts/9') return json(PAYOUT);
    if (url.pathname === '/api/finance/admin/finance/commission') return json(COMMISSION);
    if (url.pathname === '/api/catalog/admin/categories') return json([{ id: 31, name: 'Kitchen' }, { id: 32, name: 'Pantry' }]);
    if (url.pathname === '/api/seller/admin/sellers') return json({ items: [{ id: 4, name: 'Noir Coffee' }], total: 1, page: 0, size: 100 });
    return json({});
  }));
  const router = createMemoryRouter([{ path: routePath, element }], { initialEntries: [path] });
  render(<Provider store={makeStore()}><RouterProvider router={router} /></Provider>);
  return sent;
}

afterEach(() => vi.unstubAllGlobals());

describe('paying a shop', () => {
  it('shows where to send it and records the transfer with its reference', async () => {
    const sent = open('/admin/finance/payouts/9', <AdminPayoutPage />, '/admin/finance/payouts/:id');
    expect(await screen.findByText('PK36SCBL0000001123456702')).toBeInTheDocument();
    const user = userEvent.setup();
    await user.click(screen.getByRole('button', { name: 'Mark paid' }));
    const dialog = await screen.findByRole('dialog', { name: 'Record $30.00 as paid' });
    await user.click(within(dialog).getByRole('button', { name: 'Mark paid' }));
    expect(within(dialog).getByText("Enter the transfer's reference (3 to 100 characters).")).toBeInTheDocument();
    await user.type(within(dialog).getByRole('textbox', { name: /Transfer reference/ }), 'TRX-1');
    await user.click(within(dialog).getByRole('button', { name: 'Mark paid' }));
    await waitFor(() => expect(sent).toEqual([{ method: 'POST', path: '/api/finance/admin/finance/payouts/9/paid', body: { reference: 'TRX-1' } }]));
    expect(await screen.findByText('Payout #9 marked paid')).toBeInTheDocument();
  });

  it('needs a reason to reject', async () => {
    const sent = open('/admin/finance/payouts/9', <AdminPayoutPage />, '/admin/finance/payouts/:id');
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Reject' }));
    const dialog = await screen.findByRole('dialog', { name: 'Reject payout #9?' });
    await user.click(within(dialog).getByRole('button', { name: 'Reject payout' }));
    expect(within(dialog).getByText('Tell the shop why (3 to 500 characters).')).toBeInTheDocument();
    await user.type(within(dialog).getByRole('textbox', { name: /Reason shown to the shop/ }), 'Name does not match');
    await user.click(within(dialog).getByRole('button', { name: 'Reject payout' }));
    await waitFor(() => expect(sent).toEqual([{ method: 'POST', path: '/api/finance/admin/finance/payouts/9/reject', body: { reason: 'Name does not match' } }]));
  });
});

describe('commission rates', () => {
  it('sets a rate for a category, checking it is a percentage', async () => {
    const sent = open('/admin/finance/commission', <AdminCommissionPage />, '/admin/finance/commission');
    const section = await screen.findByRole('region', { name: 'By category' });
    expect(within(section).getByText('None: every category uses the standard rate.')).toBeInTheDocument();
    const user = userEvent.setup();
    await user.click(within(section).getByRole('combobox', { name: 'Category' }));
    await user.click(await screen.findByRole('option', { name: 'Kitchen' }));
    const rate = within(section).getByRole('textbox', { name: 'Rate' });
    await user.type(rate, '101');
    await user.click(within(section).getByRole('button', { name: 'Set rate' }));
    expect(within(section).getByText('A percentage from 0 to 100, at most 2 decimals.')).toBeInTheDocument();
    await user.clear(rate);
    await user.type(rate, '12.5');
    await user.click(within(section).getByRole('button', { name: 'Set rate' }));
    await waitFor(() => expect(sent).toEqual([{ method: 'PUT', path: '/api/finance/admin/finance/commission/categories/31',
      body: { rate: 12.5, name: 'Kitchen' } }]));
    expect(await screen.findByText('Kitchen: 12.5%')).toBeInTheDocument();
  });
});
