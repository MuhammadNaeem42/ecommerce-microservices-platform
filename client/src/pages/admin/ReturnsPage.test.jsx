import { afterEach, describe, expect, it, vi } from 'vitest';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Provider } from 'react-redux';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { makeStore } from '../../app/store';
import { ReturnDetailPage } from './ReturnsPage';

const json = (body, status = 200) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });

const DETAILS = {
  id: 7, orderId: 12, status: 'REQUESTED', reason: 'DOES_NOT_FIT', customerNote: 'Too long', storeNote: null,
  items: [{ orderItemId: 101, productName: 'Linen Dress', brand: 'Acme', imageUrl: null, option: 'Black, M', unitPrice: 40, quantity: 1 }],
  refund: null, restock: 'NOT_REQUESTED', createdAt: '2026-12-28T10:00:00Z', decidedAt: null, refundedAt: null,
};
const RETURN = {
  details: DETAILS, customer: 'Jane Doe', email: 'jane@example.com', username: 'jane', paymentMethod: 'CARD',
  paymentStatus: 'PAID', orderTotal: 65, refundable: 65, suggestedRefund: 36, currency: 'usd', decidedBy: null,
};

function openReturn(answer) {
  const calls = [];
  let current = RETURN;
  vi.stubGlobal('fetch', vi.fn(async (request) => {
    const url = new URL(request.url);
    if (request.method === 'POST') {
      const body = await request.clone().json();
      calls.push({ path: url.pathname, body });
      const result = answer(url.pathname, body, current);
      if (result.ok !== false) current = result.next ?? current;
      return result.response;
    }
    if (url.pathname === '/api/payment/admin/returns/7') return json(current);
    return json({ items: [], total: 0, page: 0, size: 25 });
  }));
  const router = createMemoryRouter([{ path: '/admin/returns/:id', element: <ReturnDetailPage /> }], { initialEntries: ['/admin/returns/7'] });
  render(<Provider store={makeStore()}><RouterProvider router={router} /></Provider>);
  return calls;
}

afterEach(() => vi.unstubAllGlobals());

describe('admin return', () => {
  it('approves with instructions, then refunds the suggested amount and restocks', async () => {
    const user = userEvent.setup({ delay: null });
    const calls = openReturn((path, body, current) => {
      if (path.endsWith('/approve')) {
        const next = { ...current, decidedBy: 'admin', details: { ...current.details, status: 'APPROVED', storeNote: body.note, decidedAt: '2026-12-28T11:00:00Z' } };
        return { response: json(next), next };
      }
      const next = { ...current, details: { ...current.details, status: 'REFUNDED', refund: body.amount, restock: 'DONE', refundedAt: '2026-12-29T11:00:00Z' } };
      return { response: json(next), next };
    });

    expect(await screen.findByText('New request')).toBeInTheDocument();
    expect(screen.getByText('Too long')).toBeInTheDocument();
    expect(screen.getByText('$36.00')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Refund' })).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Approve' }));
    const approve = await screen.findByRole('dialog');
    await user.type(within(approve).getByLabelText(/How to send the items back/), 'Post it to 1 Store St.');
    await user.click(within(approve).getByRole('button', { name: 'Approve return' }));
    expect(await screen.findByText('Return approved, the customer is emailed')).toBeInTheDocument();
    expect(await screen.findByText('Post it to 1 Store St.')).toBeInTheDocument();

    await user.click(await screen.findByRole('button', { name: 'Refund' }));
    const refund = await screen.findByRole('dialog');
    expect(within(refund).getByLabelText('Amount')).toHaveValue('36.00');
    expect(within(refund).getByRole('checkbox', { name: 'Put the items back in stock' })).toBeChecked();
    await user.clear(within(refund).getByLabelText('Amount'));
    await user.type(within(refund).getByLabelText('Amount'), '70');
    await user.click(within(refund).getByRole('button', { name: /^Refund/ }));
    expect(within(refund).getByText('Enter an amount from 0 to 65.00')).toBeInTheDocument();
    await user.clear(within(refund).getByLabelText('Amount'));
    await user.type(within(refund).getByLabelText('Amount'), '30.50');
    await user.click(within(refund).getByRole('button', { name: 'Refund $30.50' }));

    expect(await screen.findByText('Refunded: $30.50')).toBeInTheDocument();
    expect(await screen.findByText('Back in stock')).toBeInTheDocument();
    expect(calls).toEqual([
      { path: '/api/payment/admin/returns/7/approve', body: { note: 'Post it to 1 Store St.' } },
      { path: '/api/payment/admin/returns/7/refund', body: { amount: 30.5, restock: true } },
    ]);
  });

  it('needs a reason to reject', async () => {
    const user = userEvent.setup({ delay: null });
    const calls = openReturn((path, body, current) => {
      const next = { ...current, details: { ...current.details, status: 'REJECTED', storeNote: body.note } };
      return { response: json(next), next };
    });

    await user.click(await screen.findByRole('button', { name: 'Reject' }));
    const dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: 'Reject return' }));
    expect(within(dialog).getByText('Tell the customer why')).toBeInTheDocument();
    expect(calls).toHaveLength(0);

    await user.type(within(dialog).getByLabelText(/Reason shown to the customer/), 'Worn items cannot come back.');
    await user.click(within(dialog).getByRole('button', { name: 'Reject return' }));
    expect(await screen.findByText('Rejected')).toBeInTheDocument();
    expect(screen.getByText('Why it was rejected')).toBeInTheDocument();
    expect(calls).toEqual([{ path: '/api/payment/admin/returns/7/reject', body: { note: 'Worn items cannot come back.' } }]);
  });
});
