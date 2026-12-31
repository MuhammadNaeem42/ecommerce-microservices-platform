import { afterEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Provider } from 'react-redux';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { makeStore } from '../../app/store';
import ShopPage from '../ShopPage';
import { SellerDetailPage } from '../admin/SellersPage';
import SellerLayout from './SellerLayout';
import { SellerShopPage } from './SellerPages';

const json = (body, status = 200) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });
const USER = { id: 7, username: 'noir', firstName: 'Nora', lastName: 'Ir', email: 'noir@example.test', role: 'USER' };
const ID_DOC = { id: 31, kind: 'IDENTITY', name: 'id card.png', contentType: 'image/png', size: 2048, uploadedAt: '2026-12-30T10:00:00Z' };
const SHOP = {
  id: 4, name: 'Noir Coffee', slug: 'noir-coffee', description: 'Small-batch coffee gear.', contactEmail: 'shop@example.test',
  status: 'APPROVED', statusNote: null, createdAt: '2026-12-20T10:00:00Z', decidedAt: '2026-12-21T10:00:00Z', logoUrl: null,
  bannerUrl: null, shippingPolicy: null, returnPolicy: null, onHoliday: false, holidayBackOn: null, holidayMessage: null,
  verification: { status: 'NONE', note: null, decidedAt: null, documents: [] },
};

function render_(path, routes, handle) {
  localStorage.setItem('auth', JSON.stringify({ token: 't', expiresAt: new Date(Date.now() + 3_600_000).toISOString(), user: USER }));
  const sent = [];
  vi.stubGlobal('fetch', vi.fn(async (request) => {
    const url = new URL(request.url);
    if (request.method !== 'GET') {
      // jsdom's FormData doesn't survive Node's Request, so uploads are recorded without a body
      const text = await request.clone().text();
      let body;
      try { body = text ? JSON.parse(text) : null; } catch { body = 'upload'; }
      sent.push({ method: request.method, path: url.pathname, body });
    }
    return handle(url, request.method) ?? json({});
  }));
  const router = createMemoryRouter(routes, { initialEntries: [path] });
  render(<Provider store={makeStore()}><RouterProvider router={router} /></Provider>);
  return sent;
}

afterEach(() => vi.unstubAllGlobals());

describe("a shop's page", () => {
  it('shows its banner, logo, Verified badge, holiday and policies', async () => {
    const profile = {
      id: 4, name: 'Noir Coffee', slug: 'noir-coffee', description: 'Small-batch coffee gear.', since: '2026-12-21T10:00:00Z',
      logoUrl: '/images/logo.png', bannerUrl: '/images/banner.jpg', shippingPolicy: 'Sent within 2 days.', returnPolicy: null,
      verified: true, onHoliday: true, holidayBackOn: '2027-01-05', holidayMessage: 'Back after the holidays',
    };
    render_('/shops/noir-coffee', [{ path: '/shops/:slug', element: <ShopPage /> }], (url) => {
      if (url.pathname === '/api/seller/shops/noir-coffee') return json(profile);
      if (url.pathname === '/api/catalog/products') return json({ items: [], total: 0, page: 0, size: 24 });
      return null;
    });
    expect(await screen.findByText('Verified seller')).toBeInTheDocument();
    expect(screen.getByRole('img', { name: 'Noir Coffee logo' })).toHaveAttribute('src', '/api/catalog/images/logo.png');
    expect(screen.getByText(/Noir Coffee is on holiday until January 5, 2027, so its products are hidden for now\. "Back after the holidays"/))
      .toBeInTheDocument();
    expect(screen.queryByText('Nothing on sale right now')).not.toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Shop policies' })).toBeInTheDocument();
    expect(screen.getByText('Sent within 2 days.')).toBeInTheDocument();
  });
});

describe("the seller's shop settings", () => {
  function openSettings(initial) {
    let shop = initial;
    const sent = render_('/seller/shop', [
      { path: '/seller', element: <SellerLayout />, children: [{ path: 'shop', element: <SellerShopPage /> }] },
    ], (url, method) => {
      if (url.pathname === '/api/seller/sellers/me') return json(shop);
      if (url.pathname === '/api/seller/sellers/me/documents' && method === 'POST') {
        shop = { ...shop, verification: { ...shop.verification, documents: [ID_DOC] } };
        return json(ID_DOC, 201);
      }
      if (url.pathname === '/api/seller/sellers/me/verification') {
        shop = { ...shop, verification: { ...shop.verification, status: 'SUBMITTED' } };
        return json(shop);
      }
      if (url.pathname === '/api/seller/sellers/me/holiday' && method === 'PUT') {
        shop = { ...shop, onHoliday: true, holidayBackOn: '2027-01-05', holidayMessage: 'Back soon' };
        return json(shop);
      }
      return null;
    });
    return sent;
  }

  it('asks for an identity document, then sends the documents to the store', async () => {
    openSettings(SHOP);
    const section = await screen.findByRole('region', { name: 'Verification' });
    expect(within(section).getByText('Not verified')).toBeInTheDocument();
    expect(within(section).getByRole('button', { name: 'Send for checking' })).toBeDisabled();
    expect(within(section).getByText('Add an identity document first.')).toBeInTheDocument();
    expect(within(section).getByLabelText('Document file')).toHaveAttribute('accept', 'application/pdf,image/jpeg,image/png');
    vi.unstubAllGlobals();
  });

  it('sends the documents for checking, after which they are locked', async () => {
    const sent = openSettings({ ...SHOP, verification: { ...SHOP.verification, documents: [ID_DOC] } });
    const section = await screen.findByRole('region', { name: 'Verification' });
    expect(within(section).getByText(/id card\.png, 2 KB/)).toBeInTheDocument();
    expect(within(section).getByRole('button', { name: 'Remove id card.png' })).toBeInTheDocument();
    const user = userEvent.setup();
    await user.click(within(section).getByRole('button', { name: 'Send for checking' }));
    expect(await within(section).findByText('Being checked')).toBeInTheDocument();
    expect(sent).toContainEqual({ method: 'POST', path: '/api/seller/sellers/me/verification', body: null });
    expect(within(section).queryByRole('button', { name: 'Remove id card.png' })).not.toBeInTheDocument();
    expect(within(section).getByRole('button', { name: 'Open id card.png' })).toBeInTheDocument();
  });

  it('goes on holiday until a chosen day', async () => {
    const sent = openSettings(SHOP);
    const section = await screen.findByRole('form', { name: 'Holiday mode' });
    const user = userEvent.setup();
    fireEvent.change(within(section).getByLabelText('Back on (optional)'), { target: { value: '2027-01-05' } });
    await user.type(within(section).getByRole('textbox', { name: 'Message to shoppers (optional)' }), 'Back soon');
    await user.click(within(section).getByRole('button', { name: 'Go on holiday' }));
    await waitFor(() => expect(sent).toContainEqual({ method: 'PUT', path: '/api/seller/sellers/me/holiday',
      body: { backOn: '2027-01-05', message: 'Back soon' } }));
    expect(await screen.findByText(/Your shop is on holiday until January 5, 2027/)).toBeInTheDocument();
  });
});

describe("the store's check of a shop's documents", () => {
  it('opens the documents and verifies the shop', async () => {
    const admin = {
      ...SHOP, ownerUsername: 'noir', ownerUserId: 7, updatedAt: '2026-12-30T10:00:00Z', decidedBy: 'boss', catalogUpToDate: true,
      verification: { status: 'SUBMITTED', note: null, decidedAt: null, documents: [ID_DOC] }, verificationDecidedBy: null,
    };
    const sent = render_('/admin/sellers/4', [{ path: '/admin/sellers/:id', element: <SellerDetailPage /> }], (url) => {
      if (url.pathname === '/api/seller/admin/sellers/4') return json(admin);
      return null;
    });
    const section = await screen.findByRole('region', { name: 'Verification' });
    expect(within(section).getByRole('button', { name: 'Open id card.png' })).toBeInTheDocument();
    const user = userEvent.setup();
    await user.click(within(section).getByRole('button', { name: 'Verify' }));
    const dialog = await screen.findByRole('dialog', { name: 'Verify this shop?' });
    await user.click(within(dialog).getByRole('button', { name: 'Verify' }));
    await waitFor(() => expect(sent).toContainEqual({ method: 'POST', path: '/api/seller/admin/sellers/4/verify', body: {} }));
  });
});
