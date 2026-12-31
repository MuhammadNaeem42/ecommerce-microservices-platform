import { afterEach, describe, expect, it, vi } from 'vitest';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Provider } from 'react-redux';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { makeStore } from '../../app/store';
import ProductFormPage from './ProductFormPage';

const json = (body, status = 200) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });
const PRODUCT = {
  id: 7, name: 'Phone case', description: '', brandId: 5, departmentId: 1, categoryId: 12, price: 10, stock: 3,
  images: ['https://cdn.example.com/a.jpg'], active: true, variants: [], soldCount: 0, createdAt: '2026-12-20T10:00:00Z',
  seller: null, waitingForStock: 0,
};
const TAXONOMY = {
  departments: [{ id: 1, name: 'Women' }, { id: 2, name: 'Electronics' }],
  categories: [{ id: 10, name: 'Jeans', departmentIds: [1] }, { id: 11, name: 'Phones', departmentIds: [2] },
    { id: 12, name: 'Gifts', departmentIds: [] }],
  brands: [{ id: 5, name: 'Acme' }],
};

function open() {
  const sent = [];
  vi.stubGlobal('fetch', vi.fn(async (request) => {
    const url = new URL(request.url);
    if (request.method === 'PUT') {
      const body = await request.clone().json();
      sent.push(body);
      return json({ ...PRODUCT, ...body, brandId: 6 });
    }
    if (url.pathname === '/api/catalog/admin/products/7') return json(PRODUCT);
    const kind = url.pathname.split('/').pop();
    if (TAXONOMY[kind]) return json(TAXONOMY[kind]);
    return json({});
  }));
  const router = createMemoryRouter([{ path: '/admin/products/:id', element: <ProductFormPage /> }], { initialEntries: ['/admin/products/7'] });
  render(<Provider store={makeStore()}><RouterProvider router={router} /></Provider>);
  return sent;
}

afterEach(() => vi.unstubAllGlobals());

describe('the product form, for every kind of product', () => {
  it("offers the department's categories and takes a new brand by name", async () => {
    const sent = open();
    const user = userEvent.setup();
    const category = await screen.findByRole('combobox', { name: 'Category' });
    await waitFor(() => expect(category).toHaveTextContent('Gifts'));
    await user.click(category);
    let options = (await screen.findAllByRole('option')).map((o) => o.textContent);
    expect(options).toEqual(['Jeans', 'Gifts']);
    await user.keyboard('{Escape}');

    await user.click(screen.getByRole('combobox', { name: 'Department' }));
    await user.click(await screen.findByRole('option', { name: 'Electronics' }));
    expect(screen.getByRole('combobox', { name: 'Category' })).toHaveTextContent('Gifts'); // offered everywhere: kept
    await user.click(screen.getByRole('combobox', { name: 'Category' }));
    options = (await screen.findAllByRole('option')).map((o) => o.textContent);
    expect(options).toEqual(['Phones', 'Gifts']);
    await user.click(screen.getByRole('option', { name: 'Phones' }));

    const brand = screen.getByRole('combobox', { name: 'Brand' });
    await user.clear(brand);
    await user.type(brand, 'Nokia');
    await user.tab();
    await user.click(screen.getByRole('button', { name: 'Save changes' }));
    await waitFor(() => expect(sent).toHaveLength(1));
    expect(sent[0]).toMatchObject({ departmentId: 2, categoryId: 11, brandId: null, brandName: 'Nokia' });
    expect(await screen.findByText('Product saved')).toBeInTheDocument();
  });

  it('clears a category that the new department does not have', async () => {
    open();
    const user = userEvent.setup();
    await user.click(await screen.findByRole('combobox', { name: 'Department' }));
    await user.click(await screen.findByRole('option', { name: 'Electronics' }));
    await user.click(screen.getByRole('combobox', { name: 'Category' }));
    await user.click(await screen.findByRole('option', { name: 'Phones' }));
    await user.click(screen.getByRole('combobox', { name: 'Department' }));
    await user.click(await screen.findByRole('option', { name: 'Women' }));
    await waitFor(() => expect(screen.getByRole('combobox', { name: 'Category' })).not.toHaveTextContent('Phones'));
    await user.click(screen.getByRole('button', { name: 'Save changes' }));
    const form = screen.getByRole('combobox', { name: 'Category' }).closest('.MuiFormControl-root');
    expect(await within(form).findByText('Choose a category')).toBeInTheDocument();
  });
});
