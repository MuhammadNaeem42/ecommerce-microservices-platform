import { describe, expect, it } from 'vitest';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Provider } from 'react-redux';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { makeStore } from '../../app/store';
import SearchBox from './SearchBox';

function renderSearch() {
  const router = createMemoryRouter([
    { path: '/', element: <SearchBox /> },
    { path: '/products', element: <p>results</p> },
  ]);
  render(<Provider store={makeStore()}><RouterProvider router={router} /></Provider>);
  return router;
}

describe('SearchBox', () => {
  it('is wired up as a search combobox', () => {
    renderSearch();
    expect(screen.getByRole('combobox', { name: 'Search the store' })).toBeInTheDocument();
  });

  it('opens the results for the typed text on Enter', async () => {
    const router = renderSearch();
    await userEvent.setup().type(screen.getByRole('combobox', { name: 'Search the store' }), 'denim jacket{Enter}');
    expect(router.state.location.pathname).toBe('/products');
    expect(new URLSearchParams(router.state.location.search).get('q')).toBe('denim jacket');
  });

  it('ignores an empty search', async () => {
    const router = renderSearch();
    await userEvent.setup().type(screen.getByRole('combobox', { name: 'Search the store' }), '   {Enter}');
    expect(router.state.location.pathname).toBe('/');
  });
});
