import { afterEach, describe, expect, it, vi } from 'vitest';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Provider } from 'react-redux';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { makeStore } from '../app/store';
import OrdersPage, { OrderDetailPage } from './OrdersPage';

const json = (body, status = 200) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });
const USER = { id: 6, username: 'jane', firstName: 'Jane', lastName: 'Doe', email: 'jane@example.test', role: 'USER' };
const item = (productId, productName) => ({ productId, productName, brand: 'Acme', imageUrl: null, unitPrice: 20, quantity: 1, lineTotal: 20 });
const ORDER = {
  orderId: 16, createdAt: '2026-12-20T10:00:00Z', paymentStatus: 'PAID', paymentMethod: 'CASH_ON_DELIVERY', fulfillmentStatus: 'SHIPPED',
  items: [item(2, 'Linen Dress'), item(4, 'Pour-over Kettle'), item(3, 'Phone')], subtotal: 60, discount: 0, deliveryCharge: 0,
  paymentFee: 0, total: 60, refunded: 0, currency: 'usd', cancellable: false,
  shippingAddress: { firstName: 'Jane', lastName: 'Doe', addressLine1: '1 Main St', city: 'Austin', stateCode: 'TX', zipCode: '73301' },
  packages: [
    { id: 1, number: 1, seller: null, status: 'DELIVERED', items: [item(2, 'Linen Dress'), item(4, 'Pour-over Kettle')] },
    { id: 2, number: 2, seller: { id: 7, name: 'Noir Gadgets', slug: 'noir-gadgets' }, status: 'SHIPPED', items: [item(3, 'Phone')] },
  ],
};

function open(path = '/orders/16') {
  localStorage.setItem('auth', JSON.stringify({ token: 't', expiresAt: new Date(Date.now() + 3_600_000).toISOString(), user: USER }));
  const asked = [];
  vi.stubGlobal('fetch', vi.fn(async (request) => {
    const url = new URL(request.url);
    asked.push(url.pathname + url.search);
    if (url.pathname === '/api/payment/orders/16') return json(ORDER);
    if (url.pathname === '/api/payment/orders') return json([ORDER]);
    if (url.pathname === '/api/reviews/reviews/mine') return json([{ productId: 2, rating: 4, hidden: false }]);
    if (url.pathname === '/api/payment/orders/16/returns') return json({ items: [], returns: [], canReturn: false });
    return json({});
  }));
  const router = createMemoryRouter([
    { path: '/orders', element: <OrdersPage /> },
    { path: '/orders/:id', element: <OrderDetailPage /> },
  ], { initialEntries: [path] });
  render(<Provider store={makeStore()}><RouterProvider router={router} /></Provider>);
  return asked;
}

afterEach(() => vi.unstubAllGlobals());

describe('reviewing from an order', () => {
  it('offers a review for each delivered item, and shows the ones already written', async () => {
    const asked = open();
    const write = await screen.findByRole('link', { name: 'Write a review' }, { timeout: 15000 });
    expect(write).toHaveAttribute('href', '/products/4?review=1#reviews');
    expect(screen.getByRole('link', { name: 'Edit your review' })).toHaveAttribute('href', '/products/2?review=1#reviews');
    expect(screen.getByRole('img', { name: 'Your review: 4 out of 5' })).toBeInTheDocument();
    // the shop's package is still on its way: nothing to review yet
    const second = screen.getByRole('region', { name: 'Package 2 of 2' });
    expect(within(second).queryByRole('link', { name: /review/ })).not.toBeInTheDocument();
    expect(screen.getAllByRole('link', { name: 'Write a review' })).toHaveLength(1);
    expect(asked).toContain('/api/reviews/reviews/mine?productIds=2,4');
  });

  it('offers the same in the list of orders, once an order is opened', async () => {
    const asked = open('/orders');
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: /#16/ }, { timeout: 15000 }));
    expect(await screen.findByRole('link', { name: 'Write a review' })).toHaveAttribute('href', '/products/4?review=1#reviews');
    expect(screen.getByRole('link', { name: 'Edit your review' })).toBeInTheDocument();
    expect(asked.filter((a) => a.startsWith('/api/reviews/reviews/mine'))).toHaveLength(1);
  });
});
