import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Provider } from 'react-redux';
import { makeStore } from '../../app/store';
import { setCredentials } from '../../app/authSlice';
import { filenameFrom } from '../../api/download';
import ExportOrdersDialog from './ExportOrdersDialog';

const NO_FILTERS = { q: '', paymentStatus: '', fulfillmentStatus: '', includeUnpaid: false };

function show({ filters = NO_FILTERS, response }) {
  const requests = [];
  vi.stubGlobal('fetch', vi.fn(async (url, init) => {
    requests.push({ url: new URL(url, 'http://localhost'), auth: init?.headers?.Authorization });
    return response();
  }));
  const store = makeStore();
  store.dispatch(setCredentials({ token: 'admin-token', expiresAt: '2099-01-01T00:00:00Z', user: { id: 1, role: 'ADMIN' } }));
  const onDone = vi.fn();
  render(<Provider store={store}><ExportOrdersDialog open filters={filters} onClose={() => {}} onDone={onDone} /></Provider>);
  return { requests, onDone };
}

const csv = (count, name = 'orders-from-2026-12-01-to-2026-12-29.csv') => new Response('\uFEFFOrder,Placed\r\n', {
  status: 200,
  headers: { 'Content-Type': 'text/csv', 'Content-Disposition': `attachment; filename="${name}"`, 'X-Order-Count': String(count) },
});

let clicked;
beforeEach(() => {
  clicked = [];
  URL.createObjectURL = vi.fn(() => 'blob:orders');
  URL.revokeObjectURL = vi.fn();
  vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function click() { clicked.push(this.download); });
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
  localStorage.clear();
});

describe('export orders', () => {
  it('downloads the orders of the chosen days with the page filters, signed in as the admin', async () => {
    const user = userEvent.setup({ delay: null });
    const { requests, onDone } = show({
      filters: { q: 'jane', paymentStatus: 'PAID', fulfillmentStatus: '', includeUnpaid: false },
      response: () => csv(12),
    });
    expect(screen.getByText(/Only orders matching "jane", payment paid/)).toBeInTheDocument();
    await user.clear(screen.getByLabelText('Placed from'));
    await user.type(screen.getByLabelText('Placed from'), '2026-12-01');
    await user.clear(screen.getByLabelText('to'));
    await user.type(screen.getByLabelText('to'), '2026-12-29');
    await user.click(screen.getByRole('button', { name: 'Download CSV' }));

    await vi.waitFor(() => expect(onDone).toHaveBeenCalledWith('Downloaded 12 orders.'));
    const { url, auth } = requests[0];
    expect(url.pathname).toBe('/api/payment/admin/orders/export');
    expect(Object.fromEntries(url.searchParams)).toMatchObject({
      kind: 'ORDERS', from: '2026-12-01', to: '2026-12-29', q: 'jane', paymentStatus: 'PAID',
    });
    expect(url.searchParams.get('timeZone')).toBeTruthy();
    expect(url.searchParams.has('fulfillmentStatus')).toBe(false);
    expect(auth).toBe('Bearer admin-token');
    expect(clicked).toEqual(['orders-from-2026-12-01-to-2026-12-29.csv']);
  });

  it('can export items sold for every day, and explains an empty file', async () => {
    const user = userEvent.setup({ delay: null });
    const { requests, onDone } = show({ response: () => csv(0, 'items-sold.csv') });
    await user.click(screen.getByLabelText(/Items sold/));
    await user.clear(screen.getByLabelText('Placed from'));
    await user.clear(screen.getByLabelText('to'));
    await user.click(screen.getByRole('button', { name: 'Download CSV' }));
    await vi.waitFor(() => expect(onDone).toHaveBeenCalledWith('Downloaded: no orders matched, so the file has only headings.'));
    expect(requests[0].url.searchParams.get('kind')).toBe('ITEMS');
    expect(requests[0].url.searchParams.has('from')).toBe(false);
    expect(requests[0].url.searchParams.has('to')).toBe(false);
  });

  it('will not run backwards, and shows what went wrong', async () => {
    const user = userEvent.setup({ delay: null });
    show({ response: () => new Response(JSON.stringify({ error: 'Unknown time zone.' }), { status: 400, headers: { 'Content-Type': 'application/json' } }) });
    await user.clear(screen.getByLabelText('Placed from'));
    await user.type(screen.getByLabelText('Placed from'), '2026-12-29');
    await user.clear(screen.getByLabelText('to'));
    await user.type(screen.getByLabelText('to'), '2026-12-01');
    expect(screen.getByText('Pick an end date after the start')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Download CSV' })).toBeDisabled();

    await user.clear(screen.getByLabelText('to'));
    await user.click(screen.getByRole('button', { name: 'Download CSV' }));
    expect(await screen.findByText('Unknown time zone.')).toBeInTheDocument();
    expect(clicked).toEqual([]);
  });

  it('reads the file name the server gives', () => {
    expect(filenameFrom('attachment; filename="orders.csv"', 'x.csv')).toBe('orders.csv');
    expect(filenameFrom("attachment; filename*=UTF-8''items%20sold.csv", 'x.csv')).toBe('items sold.csv');
    expect(filenameFrom(null, 'x.csv')).toBe('x.csv');
  });
});
