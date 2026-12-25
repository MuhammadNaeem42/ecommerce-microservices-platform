import { describe, expect, it } from 'vitest';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import ProductCard from './ProductCard';

const renderCard = (overrides = {}) => render(
  <MemoryRouter>
    <ProductCard product={{ id: 7, name: 'Selvedge jeans', brand: 'Loom', price: 120, imageUrl: '/images/j.webp', stock: 10, inStock: true, ...overrides }} />
  </MemoryRouter>,
);

describe('ProductCard', () => {
  it('links to the product and shows brand, name, price and image', () => {
    renderCard();
    expect(screen.getByRole('link')).toHaveAttribute('href', '/products/7');
    expect(screen.getByText('Loom')).toBeInTheDocument();
    expect(screen.getByText('Selvedge jeans')).toBeInTheDocument();
    expect(screen.getByText('$120.00')).toBeInTheDocument();
    expect(screen.getByRole('img', { name: 'Selvedge jeans' })).toHaveAttribute('src', '/api/catalog/images/j.webp');
  });

  it('warns when stock is low and when sold out', () => {
    renderCard({ stock: 2 });
    expect(screen.getByText('Only 2 left')).toBeInTheDocument();
  });

  it('says sold out', () => {
    renderCard({ stock: 0, inStock: false });
    expect(screen.getByText('Sold out')).toBeInTheDocument();
    expect(screen.queryByText(/left/)).not.toBeInTheDocument();
  });
});
