import { afterEach, describe, expect, it, vi } from 'vitest';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Provider } from 'react-redux';
import { makeStore } from '../app/store';
import { setCredentials } from '../app/authSlice';
import BackInStockForm from './BackInStockForm';

const json = (body, status = 200) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });

const SM = { id: 11, color: null, size: 'S', stock: 0 };
const MD = { id: 12, color: null, size: 'M', stock: 3 };
const LG = { id: 13, color: null, size: 'L', stock: 0 };

function show({ product, variants, user, answer = () => json({ alreadyWaiting: false }, 202) }) {
  const calls = [];
  vi.stubGlobal('fetch', vi.fn(async (request) => {
    calls.push({ path: new URL(request.url).pathname, body: await request.clone().json() });
    return answer();
  }));
  const store = makeStore();
  if (user) store.dispatch(setCredentials({ token: 't', expiresAt: '2099-01-01T00:00:00Z', user }));
  render(<Provider store={store}><BackInStockForm product={product} variants={variants} /></Provider>);
  return calls;
}

afterEach(() => {
  vi.unstubAllGlobals();
  localStorage.clear();
});

describe('email me when it is back', () => {
  it('signs a sold-out product up for one email, with the shopper\'s email filled in', async () => {
    const user = userEvent.setup({ delay: null });
    const calls = show({ product: { id: 5, inStock: false }, variants: [], user: { id: 1, email: 'ann@example.com', role: 'CUSTOMER' } });
    expect(screen.queryByRole('combobox')).not.toBeInTheDocument();
    expect(screen.getByLabelText('Email')).toHaveValue('ann@example.com');
    await user.click(screen.getByRole('button', { name: "Email me when it's back" }));
    expect(await screen.findByText("We'll email ann@example.com when it is back. Just once.")).toBeInTheDocument();
    expect(calls).toEqual([{ path: '/api/catalog/stock-alerts', body: { productId: 5, variantId: null, email: 'ann@example.com' } }]);
  });

  it('offers only the sold-out sizes when the rest are in stock, and needs one chosen', async () => {
    const user = userEvent.setup({ delay: null });
    const calls = show({ product: { id: 5, inStock: true }, variants: [SM, MD, LG], answer: () => json({ alreadyWaiting: true }, 202) });
    await user.type(screen.getByLabelText('Email'), 'guest@example.com');
    await user.click(screen.getByRole('button', { name: "Email me when it's back" }));
    expect(screen.getByText('Choose one')).toBeInTheDocument();
    expect(calls).toHaveLength(0);

    await user.click(screen.getByRole('combobox', { name: 'Size' }));
    const options = within(screen.getByRole('listbox')).getAllByRole('option').map((o) => o.textContent);
    expect(options).toEqual(['S', 'L']);
    await user.click(screen.getByRole('option', { name: 'L' }));
    await user.click(screen.getByRole('button', { name: "Email me when it's back" }));
    expect(await screen.findByText(/You're already on the list/)).toHaveTextContent("We'll email guest@example.com when L is back");
    expect(calls[0].body).toEqual({ productId: 5, variantId: 13, email: 'guest@example.com' });
  });

  it('shows the reason when the store turns it down', async () => {
    const user = userEvent.setup({ delay: null });
    show({
      product: { id: 5, inStock: false }, variants: [{ ...SM, color: 'Blue' }],
      answer: () => json({ error: "It's in stock now. Reload the page to buy it." }, 409),
    });
    await user.click(screen.getByRole('combobox', { name: 'Size' }));
    expect(within(screen.getByRole('listbox')).getAllByRole('option').map((o) => o.textContent)).toEqual(['Any', 'Blue, S']);
    await user.keyboard('{Escape}');
    await user.type(screen.getByLabelText('Email'), 'guest@example.com');
    await user.click(screen.getByRole('button', { name: "Email me when it's back" }));
    expect(await screen.findByText("It's in stock now. Reload the page to buy it.")).toBeInTheDocument();
  });
});
