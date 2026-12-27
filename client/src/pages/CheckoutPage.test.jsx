import { describe, expect, it, vi } from 'vitest';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Provider } from 'react-redux';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { makeStore } from '../app/store';
import CheckoutPage from './CheckoutPage';

const json = (body, status = 200) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });

const CONFIG = {
  enabled: false, publishableKey: null, currency: 'usd',
  shippingOptions: [{ id: 'STANDARD', label: 'Standard delivery', price: 0 }],
  cashOnDelivery: { enabled: true, fee: 2.5, maxOrderTotal: null },
};

/** Opens checkout with two tees in the bag; Stripe is not set up, only cash on delivery. */
function openCheckout({ signedIn }) {
  localStorage.setItem('bag', JSON.stringify({ items: [
    { productId: 7, name: 'Pocket tee', brand: 'Harbor', price: 20, imageUrl: null, stock: 5, available: true, quantity: 2 },
  ] }));
  if (signedIn) {
    localStorage.setItem('auth', JSON.stringify({
      token: 't', expiresAt: new Date(Date.now() + 3_600_000).toISOString(),
      user: { id: 1, username: 'ana', role: 'USER', email: 'ana@example.com', firstName: 'Ana', lastName: 'Diaz' },
    }));
  }
  const requests = [];
  vi.stubGlobal('fetch', vi.fn(async (request) => {
    const url = new URL(request.url);
    if (url.pathname === '/api/payment/payment/config') return json(CONFIG);
    if (url.pathname === '/api/payment/payment/discounts/check') {
      const body = await request.clone().json();
      requests.push({ check: body });
      return body.code === 'SAVE5'
        ? json({ code: 'SAVE5', label: '5.00 USD off', subtotal: 40, discount: 5 })
        : json({ error: 'This code is not valid.', details: { discountCode: 'This code is not valid.' } }, 422);
    }
    if (url.pathname === '/api/payment/payment/cash-on-delivery') {
      requests.push(await request.clone().json());
      return json({ orderId: 41, paymentMethod: 'CASH_ON_DELIVERY', paymentStatus: 'CASH_DUE', total: 42.5, currency: 'usd' }, 201);
    }
    return json([]);
  }));
  const router = createMemoryRouter([
    { path: '/checkout', element: <CheckoutPage /> },
    { path: '/order-confirmation', element: <p>confirmation page</p> },
    { path: '/bag', element: <p>bag page</p> },
  ], { initialEntries: ['/checkout'] });
  const store = makeStore();
  render(<Provider store={store}><RouterProvider router={router} /></Provider>);
  return { requests, store };
}

describe('cash on delivery checkout', () => {
  it('places the order without a card and adds the fee', async () => {
    const user = userEvent.setup();
    const { requests, store } = openCheckout({ signedIn: true });

    await screen.findByText('Cash on delivery');
    expect(screen.getByRole('radio', { name: /cash on delivery/i })).toBeChecked();
    expect(screen.getByText('Cash on delivery fee')).toBeInTheDocument();
    expect(screen.getByText('You pay $42.50 in cash when it arrives.')).toBeInTheDocument();

    await user.type(screen.getByLabelText('Phone'), '512-555-0100');
    await user.type(screen.getByLabelText('Address'), '1 Main St');
    await user.type(screen.getByLabelText('City'), 'Austin');
    await user.click(screen.getByRole('combobox', { name: 'State' }));
    await user.click(within(screen.getByRole('listbox')).getByText('Texas'));
    await user.type(screen.getByLabelText('ZIP code'), '73301');
    await user.click(screen.getByRole('button', { name: 'Place order' }));

    expect(await screen.findByText('confirmation page')).toBeInTheDocument();
    expect(requests).toEqual([{
      items: [{ productId: 7, quantity: 2 }],
      shippingOption: 'STANDARD',
      shippingAddress: {
        firstName: 'Ana', lastName: 'Diaz', email: 'ana@example.com', phoneNumber: '512-555-0100',
        addressLine1: '1 Main St', addressLine2: null, city: 'Austin', stateCode: 'TX', zipCode: '73301',
      },
      expectedTotal: 42.5,
      discountCode: null,
    }]);
    expect(store.getState().bag.items).toEqual([]);
  });

  it('applies a discount code to the items and sends it with the order', async () => {
    const user = userEvent.setup();
    const { requests } = openCheckout({ signedIn: true });
    await screen.findByText('Cash on delivery');

    await user.type(screen.getByLabelText('Discount code'), 'nope');
    await user.click(screen.getByRole('button', { name: 'Apply' }));
    expect(await screen.findByText('This code is not valid.')).toBeInTheDocument();

    await user.clear(screen.getByLabelText('Discount code'));
    await user.type(screen.getByLabelText('Discount code'), 'save5{Enter}'); // Enter applies, it does not place the order
    expect(await screen.findByText('Discount (SAVE5)')).toBeInTheDocument();
    expect(screen.getByText('5.00 USD off')).toBeInTheDocument();
    expect(screen.getByText('You pay $37.50 in cash when it arrives.')).toBeInTheDocument();
    expect(requests.at(-1)).toEqual({ check: { code: 'SAVE5', items: [{ productId: 7, quantity: 2 }], email: 'ana@example.com' } });

    await user.type(screen.getByLabelText('Phone'), '512-555-0100');
    await user.type(screen.getByLabelText('Address'), '1 Main St');
    await user.type(screen.getByLabelText('City'), 'Austin');
    await user.click(screen.getByRole('combobox', { name: 'State' }));
    await user.click(within(screen.getByRole('listbox')).getByText('Texas'));
    await user.type(screen.getByLabelText('ZIP code'), '73301');
    await user.click(screen.getByRole('button', { name: 'Place order' }));
    expect(await screen.findByText('confirmation page')).toBeInTheDocument();
    expect(requests.at(-1)).toMatchObject({ discountCode: 'SAVE5', expectedTotal: 37.5 });
  });

  it('asks guests to sign in first', async () => {
    openCheckout({ signedIn: false });
    expect(await screen.findByText('Sign in to pay with cash on delivery.', { selector: 'span' })).toBeInTheDocument();
    expect(screen.getByRole('radio', { name: /cash on delivery/i })).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Place order' })).toBeDisabled();
    expect(screen.getByRole('link', { name: 'Sign in to pay on delivery' })).toHaveAttribute('href', '/signin');
  });
});
