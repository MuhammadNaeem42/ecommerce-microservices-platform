import { afterEach, describe, expect, it, vi } from 'vitest';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Provider } from 'react-redux';
import { MemoryRouter } from 'react-router';
import { makeStore } from '../app/store';
import TrackOrderPage from './TrackOrderPage';

const json = (body, status = 200) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });

const SHIPPED = {
  orderId: 42, paymentStatus: 'PAID', paymentMethod: 'CARD', fulfillmentStatus: 'SHIPPED',
  items: [{ productName: 'Linen Dress', brand: 'Acme', imageUrl: null, option: 'Blue, M', quantity: 2 }],
  total: 80, refunded: 0, currency: 'usd', deliveryType: 'Standard delivery (5-7 business days)', city: 'Austin', stateCode: 'TX',
  carrier: 'UPS', trackingNumber: '1Z999', cancelReason: null, createdAt: '2026-12-20T10:00:00Z', paidAt: '2026-12-20T10:00:00Z',
  shippedAt: '2026-12-22T10:00:00Z', deliveredAt: null, cancelledAt: null, accountOrder: false,
};

function show(url, answer) {
  const calls = [];
  vi.stubGlobal('fetch', vi.fn(async (request) => {
    const body = await request.clone().json();
    calls.push({ method: request.method, path: new URL(request.url).pathname, body });
    return answer(body);
  }));
  render(<Provider store={makeStore()}><MemoryRouter initialEntries={[url]}><TrackOrderPage /></MemoryRouter></Provider>);
  return calls;
}

afterEach(() => vi.unstubAllGlobals());

describe('track an order', () => {
  it('asks for both the order number and the email before looking', async () => {
    const user = userEvent.setup({ delay: null });
    const calls = show('/track-order', () => json(SHIPPED));
    await user.click(screen.getByRole('button', { name: 'Track order' }));
    expect(screen.getByText('Enter your order number')).toBeInTheDocument();
    expect(screen.getByText('Enter the email you ordered with')).toBeInTheDocument();
    expect(calls).toHaveLength(0);
  });

  it('shows where the order is, from the number in the link and the email', async () => {
    const user = userEvent.setup({ delay: null });
    const calls = show('/track-order?order=42', () => json(SHIPPED));
    expect(screen.getByLabelText('Order number')).toHaveValue('42');
    await user.type(screen.getByLabelText('Email'), ' Ann@Example.com ');
    await user.click(screen.getByRole('button', { name: 'Track order' }));

    const order = await screen.findByRole('region', { name: 'Order #42' });
    expect(calls).toEqual([{ method: 'POST', path: '/api/payment/orders/track', body: { orderNumber: 42, email: 'Ann@Example.com' } }]);
    expect(within(order).getByText('Shipped')).toBeInTheDocument();
    expect(within(order).getByText('UPS 1Z999')).toBeInTheDocument();
    expect(within(order).getByText('Linen Dress')).toBeInTheDocument();
    expect(within(order).getByText('Blue, M, Qty 2')).toBeInTheDocument();
    expect(within(order).getByText('Austin, TX')).toBeInTheDocument();
    expect(within(order).getByText('Standard delivery (5-7 business days)')).toBeInTheDocument();
    expect(within(order).queryByRole('button', { name: 'Sign in' })).not.toBeInTheDocument();
  });

  it('says plainly when nothing matches', async () => {
    const user = userEvent.setup({ delay: null });
    show('/track-order', () => json({ error: "We couldn't find an order with that number and email. Check both and try again." }, 404));
    await user.type(screen.getByLabelText('Order number'), '#7');
    await user.type(screen.getByLabelText('Email'), 'ann@example.com');
    await user.click(screen.getByRole('button', { name: 'Track order' }));
    expect(await screen.findByText(/couldn't find an order with that number and email/)).toBeInTheDocument();
  });

  it('points account holders to sign in, and explains a cancelled cash order', async () => {
    const user = userEvent.setup({ delay: null });
    show('/track-order?order=9', () => json({
      ...SHIPPED, orderId: 9, paymentMethod: 'CASH_ON_DELIVERY', paymentStatus: 'CASH_DUE', fulfillmentStatus: 'CANCELLED',
      cancelReason: 'Cancelled by the customer', cancelledAt: '2026-12-21T10:00:00Z', accountOrder: true,
    }));
    await user.type(screen.getByLabelText('Email'), 'ann@example.com');
    await user.click(screen.getByRole('button', { name: 'Track order' }));
    const order = await screen.findByRole('region', { name: 'Order #9' });
    expect(within(order).getByText(/Cancelled on .*Reason: Cancelled by the customer\. Nothing is due\./)).toBeInTheDocument();
    expect(within(order).queryByText(/paid in cash/)).not.toBeInTheDocument();
    expect(within(order).getByRole('link', { name: 'Sign in' })).toHaveAttribute('href', '/signin');
  });
});
