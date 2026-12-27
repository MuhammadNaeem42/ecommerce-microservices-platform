import { describe, expect, it, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import VariantPicker from './VariantPicker';
import { findVariant } from '../utils/variants';

const variants = [
  { id: 1, color: 'Black', size: 'S', stock: 0 },
  { id: 2, color: 'Black', size: 'M', stock: 3 },
  { id: 3, color: 'Sand', size: 'S', stock: 2 },
];

describe('VariantPicker', () => {
  it('finds the variant for a colour and size, and needs both when the product has both', () => {
    expect(findVariant(variants, 'Black', 'M').id).toBe(2);
    expect(findVariant(variants, 'Black', null)).toBeNull();
    expect(findVariant([{ id: 9, color: null, size: 'L', stock: 1 }], null, 'L').id).toBe(9);
  });

  it('shows sizes sold out in the chosen colour as unavailable, and reports choices', async () => {
    const onChange = vi.fn();
    render(<VariantPicker variants={variants} color="Black" size={null} onChange={onChange} error="Choose a size first." />);
    expect(screen.getByRole('button', { name: 'S, sold out' })).toBeDisabled();
    expect(screen.getByRole('alert')).toHaveTextContent('Choose a size first.');
    await userEvent.click(screen.getByRole('button', { name: 'M' }));
    expect(onChange).toHaveBeenLastCalledWith({ color: 'Black', size: 'M' });
    await userEvent.click(screen.getByRole('button', { name: 'Sand' }));
    expect(onChange).toHaveBeenLastCalledWith({ color: 'Sand', size: null });
  });

  it('offers a size in stock in some colour before a colour is chosen', () => {
    render(<VariantPicker variants={variants} color={null} size={null} onChange={() => {}} />);
    expect(screen.getByRole('button', { name: 'S' })).toBeEnabled();
  });
});
