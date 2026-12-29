import { describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { Provider } from 'react-redux';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { makeStore } from '../../app/store';
import OrderSummary from '../../components/OrderSummary';
import SellerLayout from './SellerLayout';
import { SellerOrderPage, SellerOrdersPage } from './SellerOrderPages';
import { SellerHomePage } from './SellerPages';
import ShippingLabel from './ShippingLabel';

const json = (body, status = 200) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });
const USER = { id: 7, username: 'noir', firstName: 'Nora', lastName: 'Ir', email: 'noir@example.test', role: 'USER' };
const SHOP = {
  id: 4, name: 'Noir Coffee', slug: 'noir-coffee', description: null, contactEmail: 'shop@example.test', status: 'APPROVED',
  statusNote: null, createdAt: '2026-12-20T10:00:00Z', decidedAt: '2026-12-21T10:00:00Z',
};
const COUNTS = { newOrders: 2, accepted: 1, packed: 0, shipped: 4, delivered: 9, closed: 1 };
const ROW = {
  id: 55, reference: '16-3', orderId: 16, packageNumber: 3, packageCount: 3, status: 'NEW', customer: 'Jane Doe',
  city: 'Austin', stateCode: 'TX', itemCount: 2, total: 36, paymentMethod: 'CASH_ON_DELIVERY', placedAt: '2026-12-28T10:00:00Z',
};
const ORDER = {
  ...ROW, paymentStatus: 'CASH_DUE', cashToCollect: 36.96, subtotal: 40, discount: 4, refunded: null, currency: 'usd',
  items: [{ productId: 2, productName: 'Pour-over Kettle', brand: 'Noir', imageUrl: null, unitPrice: 30, quantity: 1, lineTotal: 30, variantId: null, color: null, size: null },
    { productId: 4, productName: 'Coffee Beans', brand: 'Noir', imageUrl: null, unitPrice: 10, quantity: 1, lineTotal: 10, variantId: 41, color: null, size: '1 kg' }],
  shipTo: { firstName: 'Jane', lastName: 'Doe', email: 'jane@example.test', addressLine1: '1 Main St', addressLine2: null, city: 'Austin', stateCode: 'TX', zipCode: '73301', phoneNumber: '5125550100' },
  deliveryType: 'Standard delivery (5-7 business days)', carrier: null, trackingNumber: null, rejectReason: null,
  rejectedByStore: false, orderCancelReason: null, acceptedAt: null, packedAt: null, shippedAt: null, deliveredAt: null, closedAt: null,
};

function open(path, { order = ORDER } = {}) {
  localStorage.setItem('auth', JSON.stringify({ token: 't', expiresAt: new Date(Date.now() + 3_600_000).toISOString(), user: USER }));
  const posted = [];
  vi.stubGlobal('fetch', vi.fn(async (request) => {
    const url = new URL(request.url);
    if (request.method === 'POST') {
      posted.push({ path: url.pathname, body: await request.clone().text() });
      return json({ ...order, status: 'ACCEPTED', acceptedAt: '2026-12-28T11:00:00Z' });
    }
    if (url.pathname === '/api/seller/sellers/me') return json(SHOP);
    if (url.pathname === '/api/payment/seller/orders/counts') return json(COUNTS);
    if (url.pathname === '/api/payment/seller/orders') return json({ items: [ROW], total: 1, page: 0, size: 20 });
    if (url.pathname === '/api/payment/seller/orders/55') return json(order);
    if (url.pathname === '/api/payment/seller/sales') {
      return json({ days: 30, orders: 12, sales: 432.5, units: 20, customers: 8, currency: 'usd', counts: COUNTS });
    }
    if (url.pathname === '/api/catalog/seller/summary') return json({ products: 3, forSale: 3, hidden: 0, outOfStock: 0, lowStock: 0, lowStockThreshold: 5, unitsSold: 20 });
    return json({});
  }));
  const router = createMemoryRouter([
    { path: '/seller', element: <SellerLayout />, children: [
      { index: true, element: <SellerHomePage /> },
      { path: 'orders', element: <SellerOrdersPage /> },
      { path: 'orders/:id', element: <SellerOrderPage /> },
    ] },
    { path: '/seller/orders/:id/label', element: <ShippingLabel /> },
  ], { initialEntries: [path] });
  render(<Provider store={makeStore()}><RouterProvider router={router} /></Provider>);
  return posted;
}

describe("a seller's orders", () => {
  it('puts new orders on the dashboard and beside Orders', async () => {
    open('/seller');
    const nav = await screen.findByRole('navigation', { name: 'Seller' });
    expect(await within(nav).findByLabelText('2 waiting')).toBeInTheDocument();
    expect(await screen.findByRole('link', { name: /New orders\s*2/ })).toHaveAttribute('href', '/seller/orders');
    expect(screen.getByText('$432.50')).toBeInTheDocument();
    expect(await screen.findByRole('link', { name: '#16-3' })).toHaveAttribute('href', '/seller/orders/55');
  });

  it('lists what needs doing, with its place in the customer\'s order', async () => {
    open('/seller/orders');
    expect(await screen.findByText('#16-3', {}, { timeout: 5000 })).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'To do (3)' })).toHaveAttribute('aria-selected', 'true');
    expect(screen.getByText('Package 3 of 3')).toBeInTheDocument();
    expect(screen.getByText('Cash on delivery')).toBeInTheDocument();
  });

  it('shows where to send it and moves it along', async () => {
    const posted = open('/seller/orders/55');
    expect(await screen.findByText('1 Main St')).toBeInTheDocument();
    expect(screen.getByText('Your courier collects $36.96')).toBeInTheDocument();
    expect(screen.getByText(/the others come from other sellers/)).toBeInTheDocument();

    // rejecting needs a reason for the customer
    fireEvent.click(screen.getByRole('button', { name: 'Reject' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Reject order' }));
    expect(await within(dialog).findByText("Tell the customer why it can't be sent.")).toBeInTheDocument();
    expect(posted).toHaveLength(0);
    fireEvent.click(within(dialog).getByRole('button', { name: 'Keep it' }));

    fireEvent.click(screen.getByRole('button', { name: 'Accept order' }));
    await waitFor(() => expect(posted).toEqual([{ path: '/api/payment/seller/orders/55/accept', body: '{}' }]));
    expect(await screen.findByText('Order #16-3 accepted')).toBeInTheDocument();
  });

  it('asks for the courier before shipping', async () => {
    const posted = open('/seller/orders/55', { order: { ...ORDER, status: 'PACKED' } });
    fireEvent.click(await screen.findByRole('button', { name: 'Ship' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Mark shipped' }));
    expect(await within(dialog).findByText('Enter the courier.')).toBeInTheDocument();
    fireEvent.change(within(dialog).getByLabelText(/Courier/), { target: { value: 'TCS' } });
    fireEvent.change(within(dialog).getByLabelText(/Tracking number/), { target: { value: 'TCS-1' } });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Mark shipped' }));
    await waitFor(() => expect(posted).toEqual([{ path: '/api/payment/seller/orders/55/ship', body: '{"carrier":"TCS","trackingNumber":"TCS-1"}' }]));
  });

  it('prints a label with the address, the cash to collect and a barcode', async () => {
    open('/seller/orders/55/label');
    const label = await screen.findByRole('article', { name: 'Shipping label for order 16-3' });
    expect(within(label).getByRole('img', { name: 'Barcode 16-3' })).toBeInTheDocument();
    expect(within(label).getByText('Jane Doe')).toBeInTheDocument();
    expect(within(label).getByText('$36.96')).toBeInTheDocument();
    expect(within(label).getByText(/Coffee Beans \(1 kg\)/)).toBeInTheDocument();
  });
});

describe('an order with shops in it, for the customer', () => {
  it('is shown package by package, with who sends each', () => {
    const order = {
      orderId: 16, paymentStatus: 'CASH_DUE', paymentMethod: 'CASH_ON_DELIVERY', fulfillmentStatus: 'PROCESSING',
      items: [], subtotal: 70, discount: 0, deliveryCharge: 0, paymentFee: 0, total: 40, refunded: 0, currency: 'usd',
      shippingAddress: ORDER.shipTo, deliveryType: 'Standard delivery', carrier: null, trackingNumber: null,
      packages: [
        { id: 1, number: 1, seller: null, status: 'SHIPPED', carrier: 'UPS', trackingNumber: '1Z9', rejectReason: null, refunded: null,
          items: [{ productId: 1, productName: 'Linen Dress', brand: 'Acme', unitPrice: 40, quantity: 1, lineTotal: 40 }] },
        { id: 2, number: 2, seller: { id: 4, name: 'Noir Coffee', slug: 'noir-coffee' }, status: 'REJECTED', rejectReason: 'Out of stock',
          refunded: 30, items: [{ productId: 2, productName: 'Pour-over Kettle', brand: 'Noir', unitPrice: 30, quantity: 1, lineTotal: 30 }] },
      ],
    };
    const router = createMemoryRouter([{ path: '/', element: <OrderSummary order={order} /> }]);
    render(<RouterProvider router={router} />);
    const second = screen.getByRole('region', { name: 'Package 2 of 2' });
    expect(within(second).getByRole('link', { name: 'Noir Coffee' })).toHaveAttribute('href', '/shops/noir-coffee');
    expect(within(second).getByText("Can't be sent")).toBeInTheDocument();
    expect(within(second).getByText(/Noir Coffee couldn't send this: Out of stock\. \$30\.00 was taken off the total\./)).toBeInTheDocument();
    const first = screen.getByRole('region', { name: 'Package 1 of 2' });
    expect(within(first).getByText('1Z9', { exact: false })).toBeInTheDocument();
    expect(within(first).getByText('On its way')).toBeInTheDocument();
  });
});
