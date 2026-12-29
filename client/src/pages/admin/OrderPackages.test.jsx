import { afterEach, describe, expect, it, vi } from 'vitest';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Provider } from 'react-redux';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { makeStore } from '../../app/store';
import AdminOrderDetailPage from './OrderDetailPage';

const json = (body, status = 200) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });
const item = (productId, productName, unitPrice) => ({ productId, productName, brand: 'Acme', imageUrl: null, unitPrice, quantity: 1, lineTotal: unitPrice });
const ORDER = {
  orderId: 16, username: 'jane', email: 'jane@example.test', createdAt: '2026-12-28T10:00:00Z', paymentMethod: 'CASH_ON_DELIVERY',
  paymentStatus: 'CASH_DUE', fulfillmentStatus: 'PROCESSING', stockStatus: 'RESERVED', subtotal: 70, discount: 0, deliveryCharge: 0,
  paymentFee: 0, total: 70, refunded: 0, currency: 'usd', refunds: [], deliveryType: 'Standard delivery', carrier: null, trackingNumber: null,
  shippingAddress: { firstName: 'Jane', lastName: 'Doe', addressLine1: '1 Main St', city: 'Austin', stateCode: 'TX', zipCode: '73301', phoneNumber: '5125550100' },
  items: [item(1, 'Linen Dress', 40), item(2, 'Pour-over Kettle', 30)],
  packages: [
    { id: 11, number: 1, seller: null, status: 'ACCEPTED', subtotal: 40, discount: 0, carrier: null, trackingNumber: null, items: [item(1, 'Linen Dress', 40)] },
    { id: 12, number: 2, seller: { id: 4, name: 'Noir Coffee', slug: 'noir-coffee' }, status: 'NEW', subtotal: 30, discount: 0, carrier: null, trackingNumber: null,
      items: [item(2, 'Pour-over Kettle', 30)] },
  ],
};

function openOrder() {
  const calls = [];
  vi.stubGlobal('fetch', vi.fn(async (request) => {
    const url = new URL(request.url);
    if (request.method !== 'GET') {
      calls.push({ method: request.method, path: url.pathname, body: await request.clone().json() });
      return json(ORDER);
    }
    if (url.pathname === '/api/payment/admin/orders/16') return json(ORDER);
    return json({ items: [], total: 0, page: 0, size: 25 });
  }));
  const router = createMemoryRouter([{ path: '/admin/orders/:id', element: <AdminOrderDetailPage /> }], { initialEntries: ['/admin/orders/16'] });
  render(<Provider store={makeStore()}><RouterProvider router={router} /></Provider>);
  return calls;
}

afterEach(() => vi.unstubAllGlobals());

describe('an admin order with a shop in it', () => {
  it('lists each package with who sends it, and moves one along on its own', async () => {
    const calls = openOrder();
    const panel = await screen.findByRole('region', { name: 'Packages' }, { timeout: 5000 });
    expect(within(panel).getByRole('link', { name: 'Noir Coffee' })).toHaveAttribute('href', '/admin/sellers/4');
    expect(within(panel).getByText('1. The store')).toBeInTheDocument();

    const user = userEvent.setup();
    const [storeStep] = within(panel).getAllByRole('combobox', { name: 'Step' });
    await user.click(storeStep);
    await user.click(await screen.findByRole('option', { name: 'Shipped' }));
    await user.type(within(panel).getByRole('textbox', { name: 'Courier' }), 'UPS');
    await user.click(within(panel).getAllByRole('button', { name: 'Save' })[0]);
    await waitFor(() => expect(calls).toEqual([
      { method: 'PATCH', path: '/api/payment/admin/orders/16/packages/11', body: { status: 'SHIPPED', carrier: 'UPS', trackingNumber: '' } },
    ]));
  });

  it("takes a rejected shop's package off the cash bill, with a reason", async () => {
    const calls = openOrder();
    const panel = await screen.findByRole('region', { name: 'Packages' }, { timeout: 5000 });
    const user = userEvent.setup();
    await user.click(within(panel).getAllByRole('button', { name: 'Reject package' })[1]);
    const dialog = await screen.findByRole('dialog', { name: 'Reject package 2 from Noir Coffee?' });
    expect(within(dialog).getByText(/\$30\.00 comes off what the customer pays\. The rest of the order goes ahead\. The seller is emailed too\./)).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Reject package' }));
    expect(within(dialog).getByText("Tell the customer why it can't be sent.")).toBeInTheDocument();
    expect(calls).toHaveLength(0);
    await user.type(within(dialog).getByRole('textbox', { name: /Reason shown to the customer/ }), 'Sold out');
    await user.click(within(dialog).getByRole('button', { name: 'Reject package' }));
    await waitFor(() => expect(calls).toEqual([
      { method: 'POST', path: '/api/payment/admin/orders/16/packages/12/reject', body: { reason: 'Sold out' } },
    ]));
  });
});
