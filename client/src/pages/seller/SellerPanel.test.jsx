import { describe, expect, it, vi } from 'vitest';
import { render, screen, within } from '@testing-library/react';
import { Provider } from 'react-redux';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { makeStore } from '../../app/store';
import SellerLayout from './SellerLayout';
import { SellerHomePage, SellerProductsPage } from './SellerPages';

const json = (body, status = 200) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });
const USER = { id: 7, username: 'jane', firstName: 'Jane', lastName: 'Doe', email: 'jane@example.test', role: 'USER' };
const SHOP = {
  id: 4, name: 'Noir Coffee', slug: 'noir-coffee', description: null, contactEmail: 'shop@example.test', status: 'APPROVED',
  statusNote: null, createdAt: '2026-12-20T10:00:00Z', decidedAt: '2026-12-21T10:00:00Z',
};
const SUMMARY = { products: 3, forSale: 2, hidden: 1, outOfStock: 1, lowStock: 1, lowStockThreshold: 5, unitsSold: 7 };
const ROW = {
  id: 31, name: 'Linen Mug', brand: 'Acme', department: 'Home', category: 'Mugs', price: 24.5, stock: 0, soldCount: 7,
  active: true, imageUrl: null, updatedAt: '2026-12-22T10:00:00Z', seller: 'Noir Coffee',
};

function openPanel(path, { shop = SHOP, summary = SUMMARY } = {}) {
  localStorage.setItem('auth', JSON.stringify({ token: 't', expiresAt: new Date(Date.now() + 3_600_000).toISOString(), user: USER }));
  const asked = [];
  vi.stubGlobal('fetch', vi.fn(async (request) => {
    const url = new URL(request.url);
    asked.push(url.pathname + url.search);
    if (url.pathname === '/api/seller/sellers/me') return shop ? json(shop) : json({ error: 'none' }, 404);
    if (url.pathname === '/api/catalog/seller/summary') return json(summary);
    if (url.pathname === '/api/catalog/seller/products') return json({ items: [ROW], total: 1, page: 0, size: 20 });
    return json({});
  }));
  const router = createMemoryRouter([
    { path: '/seller', element: <SellerLayout />, children: [
      { index: true, element: <SellerHomePage /> },
      { path: 'products', element: <SellerProductsPage /> },
    ] },
    { path: '/sell', element: <p>Apply page</p> },
  ], { initialEntries: [path] });
  render(<Provider store={makeStore()}><RouterProvider router={router} /></Provider>);
  return asked;
}

describe('the seller panel', () => {
  it('is only for shops the store has approved', async () => {
    openPanel('/seller', { shop: { ...SHOP, status: 'PENDING' } });
    expect(await screen.findByText('Apply page')).toBeInTheDocument();
  });

  it("shows the seller their own shop's figures and what is running low", async () => {
    const asked = openPanel('/seller');
    const nav = await screen.findByRole('navigation', { name: 'Seller' });
    expect(within(nav).getByRole('link', { name: 'Products' })).toHaveAttribute('href', '/seller/products');
    expect(screen.getAllByText('Noir Coffee')[0]).toBeInTheDocument();
    expect(screen.getAllByText('Seller on Storefront')[0]).toBeInTheDocument();
    expect(await screen.findByText('Linen Mug')).toBeInTheDocument();
    expect(screen.getByText('Sold out', { selector: 'td' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /For sale\s*2/ })).toHaveAttribute('href', '/seller/products?status=active');
    expect(screen.getByRole('link', { name: 'Add product' })).not.toHaveAttribute('aria-disabled');
    expect(asked).toContain('/api/catalog/seller/products?active=true&maxStock=5&size=8');
  });

  it('tells a suspended seller why, and stops them adding products', async () => {
    openPanel('/seller/products', { shop: { ...SHOP, status: 'SUSPENDED', statusNote: 'Orders not shipped' } });
    expect(await screen.findByText(/The store has paused your shop: Orders not shipped/)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Add product' })).toHaveAttribute('aria-disabled', 'true');
    expect(await screen.findByText('Linen Mug')).toBeInTheDocument();
  });
});
