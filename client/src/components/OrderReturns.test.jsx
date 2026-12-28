import { afterEach, describe, expect, it, vi } from 'vitest';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Provider } from 'react-redux';
import { MemoryRouter } from 'react-router';
import { makeStore } from '../app/store';
import OrderReturns from './OrderReturns';

const json = (body, status = 200) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });

const ORDER = { orderId: 12, fulfillmentStatus: 'DELIVERED', paymentMethod: 'CARD', currency: 'usd' };
const DRESS = {
  orderItemId: 101, productName: 'Linen Dress', brand: 'Acme', imageUrl: null, option: null, unitPrice: 40, ordered: 2, returnable: 2,
};
const TEE = { ...DRESS, orderItemId: 102, productName: 'Cotton Tee', option: 'Black, M', unitPrice: 20, ordered: 1, returnable: 1 };
const OPEN = { canReturn: true, unavailableReason: null, returnBy: '2027-01-27T10:00:00Z', windowDays: 30, items: [DRESS, TEE], returns: [] };

function show(order, { returns = OPEN, answer = () => null } = {}) {
  const calls = [];
  let current = returns;
  vi.stubGlobal('fetch', vi.fn(async (request) => {
    const url = new URL(request.url);
    const body = request.method === 'POST' && request.headers.get('Content-Type') ? await request.clone().json() : undefined;
    if (request.method !== 'GET') calls.push({ method: request.method, path: url.pathname, body });
    const answered = answer(request.method, url.pathname, body);
    if (answered) {
      if (answered.next) current = answered.next;
      return answered.response;
    }
    if (url.pathname === `/api/payment/orders/${order.orderId}/returns`) return json(current);
    return json({});
  }));
  render(<Provider store={makeStore()}><MemoryRouter><OrderReturns order={order} /></MemoryRouter></Provider>);
  return calls;
}

afterEach(() => vi.unstubAllGlobals());

describe('order returns', () => {
  it('is not shown before the order is delivered', () => {
    const calls = show({ ...ORDER, fulfillmentStatus: 'SHIPPED' });
    expect(screen.queryByRole('heading', { name: 'Returns' })).not.toBeInTheDocument();
    expect(fetch).not.toHaveBeenCalled();
    expect(calls).toHaveLength(0);
  });

  it('asks for the items and a reason, then sends the request', async () => {
    const user = userEvent.setup({ delay: null });
    const requested = {
      id: 7, orderId: 12, status: 'REQUESTED', reason: 'DOES_NOT_FIT', customerNote: 'Too long', storeNote: null,
      items: [{ orderItemId: 101, productName: 'Linen Dress', option: null, unitPrice: 40, quantity: 2 }],
      refund: null, restock: 'NOT_REQUESTED', createdAt: '2026-12-28T10:00:00Z',
    };
    const calls = show(ORDER, {
      answer: (method, path) => (method === 'POST' && path === '/api/payment/orders/12/returns'
        ? {
          response: json(requested, 201),
          next: { ...OPEN, canReturn: false, unavailableReason: 'A return for this order is already in progress.', returns: [requested] },
        } : null),
    });

    expect(await screen.findByText(/You can return items until/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Return items' }));
    const dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: 'Request return' }));
    expect(within(dialog).getByText('Choose at least one item to return')).toBeInTheDocument();
    expect(within(dialog).getByText('Choose a reason')).toBeInTheDocument();
    expect(calls).toHaveLength(0);

    await user.click(within(dialog).getByRole('checkbox', { name: /Linen Dress/ }));
    await user.click(within(dialog).getByRole('combobox', { name: 'How many' }));
    await user.click(await screen.findByRole('option', { name: '2' }));
    await user.click(within(dialog).getByRole('combobox', { name: /Reason/ }));
    await user.click(await screen.findByRole('option', { name: "Doesn't fit" }));
    await user.type(within(dialog).getByLabelText(/Anything the store should know/), ' Too long ');
    await user.click(within(dialog).getByRole('button', { name: 'Request return' }));

    expect(await screen.findByText(/Return requested/)).toBeInTheDocument();
    expect(calls).toEqual([{
      method: 'POST', path: '/api/payment/orders/12/returns',
      body: { items: [{ orderItemId: 101, quantity: 2 }], reason: 'DOES_NOT_FIT', note: 'Too long' },
    }]);
    expect(await screen.findByText('Waiting for the store')).toBeInTheDocument();
    expect(screen.getByText('A return for this order is already in progress.')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Return items' })).not.toBeInTheDocument();
  });

  it("shows the store's answer and lets the customer withdraw an approved return", async () => {
    const user = userEvent.setup({ delay: null });
    const approved = {
      id: 7, orderId: 12, status: 'APPROVED', reason: 'DAMAGED', customerNote: null, storeNote: 'Post it to 1 Store St.',
      items: [{ orderItemId: 102, productName: 'Cotton Tee', option: 'Black, M', unitPrice: 20, quantity: 1 }],
      refund: null, restock: 'NOT_REQUESTED', createdAt: '2026-12-28T10:00:00Z',
    };
    const calls = show(ORDER, {
      returns: { ...OPEN, canReturn: false, unavailableReason: 'A return for this order is already in progress.', returns: [approved] },
      answer: (method, path) => (path === '/api/payment/orders/12/returns/7/withdraw'
        ? { response: json({ ...approved, status: 'WITHDRAWN' }), next: { ...OPEN, returns: [{ ...approved, status: 'WITHDRAWN' }] } } : null),
    });

    expect(await screen.findByText('Approved: send the items back')).toBeInTheDocument();
    expect(screen.getByText('1 × Cotton Tee (Black, M)')).toBeInTheDocument();
    expect(screen.getByText('Post it to 1 Store St.')).toBeInTheDocument();
    expect(screen.getByText('Arrived damaged')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Withdraw return' }));
    expect(screen.getByText('Keep the items and close this return?')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Withdraw return' }));
    expect(await screen.findByText('Withdrawn')).toBeInTheDocument();
    expect(calls).toEqual([{ method: 'POST', path: '/api/payment/orders/12/returns/7/withdraw', body: undefined }]);
    expect(screen.getByRole('button', { name: 'Return items' })).toBeInTheDocument();
  });

  it('tells cash customers how a refund reaches them', async () => {
    const refunded = {
      id: 9, orderId: 12, status: 'REFUNDED', reason: 'CHANGED_MIND', customerNote: null, storeNote: null,
      items: [{ orderItemId: 101, productName: 'Linen Dress', option: null, unitPrice: 40, quantity: 1 }],
      refund: 40, restock: 'DONE', createdAt: '2026-12-28T10:00:00Z', refundedAt: '2026-12-29T10:00:00Z',
    };
    show({ ...ORDER, paymentMethod: 'CASH_ON_DELIVERY' }, { returns: { ...OPEN, returns: [refunded] } });
    expect(await screen.findByText('$40.00 is paid back to you in cash or by bank transfer.')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Withdraw return' })).not.toBeInTheDocument();
  });
});
