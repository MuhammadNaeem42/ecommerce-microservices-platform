import { afterEach, describe, expect, it, vi } from 'vitest';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Provider } from 'react-redux';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { makeStore } from '../../app/store';
import SellerLayout from './SellerLayout';
import SellerFinancePage from './SellerFinancePage';

const json = (body, status = 200) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });
const USER = { id: 7, username: 'noir', firstName: 'Nora', lastName: 'Ir', email: 'noir@example.test', role: 'USER' };
const SHOP = { id: 4, name: 'Noir Coffee', slug: 'noir-coffee', status: 'APPROVED', contactEmail: 'shop@example.test' };
const ACCOUNT = { accountTitle: 'Noir Coffee Ltd', bankName: 'City Bank', accountNumber: '•••• 6702', updatedAt: '2026-12-20T10:00:00Z' };
const WALLET = {
  sellerId: 4, shopName: 'Noir Coffee', shopStatus: 'APPROVED', currency: 'usd', available: 50, pending: -4.5, balance: 45.5,
  nextRelease: '2027-01-29T10:00:00Z', heldByReturns: 0, paidOut: 120, openPayout: null, minimumPayout: 10,
  bankAccount: ACCOUNT, payoutBlocked: null, bankDetailsAvailable: true,
};
const RATES = { standard: 10, shop: null, categories: [{ id: 31, name: 'Kitchen', rate: 15, since: '2026-12-29T10:00:00Z' }] };
const ENTRIES = {
  items: [
    { id: 3, createdAt: '2026-12-30T10:00:00Z', type: 'CASH_COLLECTED', typeLabel: 'Cash collected by your courier', amount: -30,
      currency: 'usd', orderReference: '102', description: 'Cash your courier collected for order #102', available: false,
      availableOn: '2027-01-29T10:00:00Z', held: false },
    { id: 1, createdAt: '2026-11-20T10:00:00Z', type: 'SALE', typeLabel: 'Sale', amount: 50, currency: 'usd', orderReference: '101',
      description: 'Order #101: 1 × Pour-over Kettle', available: true, availableOn: '2026-12-20T10:00:00Z', held: false },
  ],
  total: 2, page: 0, size: 25,
};
const STATEMENT = {
  sellerId: 4, shopName: 'Noir Coffee', month: '2026-12', timeZone: 'UTC', currency: 'usd', opening: 50, closing: 45.5,
  totals: [{ type: 'SALE', label: 'Sale', amount: 30 }, { type: 'COMMISSION', label: 'Commission', amount: -4.5 },
    { type: 'CASH_COLLECTED', label: 'Cash collected by your courier', amount: -30 }], lines: [],
};

function open(wallet = WALLET) {
  localStorage.setItem('auth', JSON.stringify({ token: 't', expiresAt: new Date(Date.now() + 3_600_000).toISOString(), user: USER }));
  const sent = [];
  vi.stubGlobal('fetch', vi.fn(async (request) => {
    const url = new URL(request.url);
    if (request.method !== 'GET') {
      const body = await request.clone().json();
      sent.push({ method: request.method, path: url.pathname, body });
      if (url.pathname.endsWith('/bank-account')) return json({ ...ACCOUNT, accountNumber: '•••• 4321' });
      return json({ id: 9, amount: body.amount, currency: 'usd', status: 'REQUESTED' }, 201);
    }
    if (url.pathname === '/api/seller/sellers/me') return json(SHOP);
    if (url.pathname === '/api/finance/seller/finance') return json({ wallet, rates: RATES });
    if (url.pathname === '/api/finance/seller/finance/entries') return json(ENTRIES);
    if (url.pathname === '/api/finance/seller/finance/statement') return json(STATEMENT);
    if (url.pathname === '/api/finance/seller/finance/payouts') return json({ items: [], total: 0, page: 0, size: 20 });
    return json({});
  }));
  const router = createMemoryRouter([
    { path: '/seller', element: <SellerLayout />, children: [{ path: 'finance', element: <SellerFinancePage /> }] },
  ], { initialEntries: ['/seller/finance'] });
  render(<Provider store={makeStore()}><RouterProvider router={router} /></Provider>);
  return sent;
}

afterEach(() => vi.unstubAllGlobals());

describe("a seller's money", () => {
  it('shows what can be paid out, what waits for the return window, and why', async () => {
    open();
    const nav = await screen.findByRole('navigation', { name: 'Seller' });
    expect(within(nav).getByRole('link', { name: 'Finance' })).toHaveAttribute('href', '/seller/finance');
    const tile = (await screen.findByText('Available to pay out')).parentElement;
    expect(within(tile).getByText('$50.00')).toBeInTheDocument();
    expect(screen.getByText('Until the return window ends: next on Jan 29, 2027')).toBeInTheDocument();
    expect(await screen.findByText('Cash your courier collected for order #102')).toBeInTheDocument();
    expect(screen.getByText('On hold until Jan 29, 2027')).toBeInTheDocument();
    expect(screen.getByText('Kitchen: 15%')).toBeInTheDocument();
    expect(await screen.findByText('Balance at the end of December 2026')).toBeInTheDocument();
  });

  it('asks for a payout within the available balance', async () => {
    const sent = open();
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Request payout' }));
    const dialog = await screen.findByRole('dialog', { name: 'Request a payout' });
    expect(within(dialog).getByText(/City Bank •••• 6702 \(Noir Coffee Ltd\)/)).toBeInTheDocument();
    const amount = within(dialog).getByRole('textbox', { name: 'Amount (USD)' });
    expect(amount).toHaveValue('50.00');
    await user.clear(amount);
    await user.type(amount, '60');
    await user.click(within(dialog).getByRole('button', { name: 'Request payout' }));
    expect(within(dialog).getByText('You can ask for at most $50.00.')).toBeInTheDocument();
    expect(sent).toHaveLength(0);
    await user.clear(amount);
    await user.type(amount, '30');
    await user.click(within(dialog).getByRole('button', { name: 'Request payout' }));
    await waitFor(() => expect(sent).toEqual([{ method: 'POST', path: '/api/finance/seller/finance/payouts', body: { amount: 30 } }]));
    expect(await screen.findByText('Payout of $30.00 requested')).toBeInTheDocument();
  });

  it('needs a bank account first, kept as the seller typed it only once', async () => {
    const sent = open({ ...WALLET, bankAccount: null, payoutBlocked: 'Add your bank account first.' });
    const user = userEvent.setup();
    expect(await screen.findByText('Add your bank account first.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Request payout' })).toBeDisabled();
    await user.click(screen.getByRole('button', { name: 'Add bank account' }));
    const dialog = await screen.findByRole('dialog', { name: 'Add your bank account' });
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    expect(within(dialog).getByText('Enter the name on the account.')).toBeInTheDocument();
    await user.type(within(dialog).getByRole('textbox', { name: /Name on the account/ }), 'Noir Coffee Ltd');
    await user.type(within(dialog).getByRole('textbox', { name: /Bank/ }), 'City Bank');
    await user.type(within(dialog).getByRole('textbox', { name: /Account number or IBAN/ }), 'GB33 BUKB 2020 1555 5554 321');
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    await waitFor(() => expect(sent).toEqual([{ method: 'PUT', path: '/api/finance/seller/finance/bank-account',
      body: { accountTitle: 'Noir Coffee Ltd', bankName: 'City Bank', accountNumber: 'GB33 BUKB 2020 1555 5554 321' } }]));
    expect(await screen.findByText('Bank account saved')).toBeInTheDocument();
  });

  it('says plainly when the shop owes the store', async () => {
    open({ ...WALLET, available: -4.5, payoutBlocked: 'You can ask for a payout once $10.00 is available.' });
    const tile = (await screen.findByText('You owe the store')).parentElement;
    expect(within(tile).getByText('$4.50')).toBeInTheDocument();
  });
});
