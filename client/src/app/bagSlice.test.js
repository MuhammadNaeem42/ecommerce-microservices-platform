import { describe, expect, it, vi } from 'vitest';
import reducer, {
  addToBag, MAX_PER_PRODUCT, removeFromBag, selectBagCount, selectBagSubtotal, setQuantity, syncWithCatalog, variantLabel,
} from './bagSlice';

const product = (overrides = {}) => ({ id: 1, name: 'Raw denim jacket', brand: 'Loom', price: '89.50', imageUrl: '/images/a.webp', stock: 4, ...overrides });
const empty = { items: [] };
const state = (bag) => ({ bag });

describe('bag', () => {
  it('adds a product once and merges repeat adds', () => {
    let bag = reducer(empty, addToBag({ product: product(), quantity: 1 }));
    bag = reducer(bag, addToBag({ product: product(), quantity: 2 }));
    expect(bag.items).toHaveLength(1);
    expect(bag.items[0]).toMatchObject({ productId: 1, quantity: 3, price: 89.5, available: true });
  });

  it('never holds more than the stock or the per-product limit', () => {
    let bag = reducer(empty, addToBag({ product: product({ stock: 4 }), quantity: 9 }));
    expect(bag.items[0].quantity).toBe(4);
    bag = reducer(empty, addToBag({ product: product({ stock: 500 }), quantity: 50 }));
    expect(bag.items[0].quantity).toBe(MAX_PER_PRODUCT);
  });

  it('does not add a sold-out product', () => {
    const bag = reducer(empty, addToBag({ product: product({ stock: 0 }) }));
    expect(bag.items).toHaveLength(0);
  });

  it('keeps quantities between 1 and the limit', () => {
    let bag = reducer(empty, addToBag({ product: product() }));
    bag = reducer(bag, setQuantity({ key: '1', quantity: 0 }));
    expect(bag.items[0].quantity).toBe(1);
    bag = reducer(bag, setQuantity({ key: '1', quantity: 99 }));
    expect(bag.items[0].quantity).toBe(4);
  });

  it('applies current catalog prices and stock, and flags removed or sold-out products', () => {
    let bag = reducer(empty, addToBag({ product: product(), quantity: 4 }));
    bag = reducer(bag, addToBag({ product: product({ id: 2, name: 'Tee', price: 20 }) }));
    bag = reducer(bag, addToBag({ product: product({ id: 3, name: 'Cap', price: 15 }) }));
    bag = reducer(bag, syncWithCatalog([
      { id: 1, name: 'Raw denim jacket', brand: 'Loom', price: 79, imageUrl: null, stock: 2, active: true },
      { id: 2, name: 'Tee', brand: 'Loom', price: 20, imageUrl: null, stock: 0, active: true },
      // id 3 was deleted from the catalog
    ]));
    const [jacket, tee, cap] = bag.items;
    expect(jacket).toMatchObject({ price: 79, quantity: 2, available: true });
    expect(tee.available).toBe(false);
    expect(cap.available).toBe(false);
    expect(selectBagSubtotal(state(bag))).toBe(158);
  });

  it('counts items and removes them', () => {
    let bag = reducer(empty, addToBag({ product: product(), quantity: 2 }));
    bag = reducer(bag, addToBag({ product: product({ id: 2 }) }));
    expect(selectBagCount(state(bag))).toBe(3);
    bag = reducer(bag, removeFromBag('1'));
    expect(bag.items.map((i) => i.productId)).toEqual([2]);
  });

  const tee = product({ id: 5, name: 'Cotton tee', price: 20, stock: 5 });
  const black = (size, stock, id) => ({ id, color: 'Black', size, stock });

  it('keeps each size on its own line, limited by that size\'s stock', () => {
    let bag = reducer(empty, addToBag({ product: tee, variant: black('M', 2, 51), quantity: 1 }));
    bag = reducer(bag, addToBag({ product: tee, variant: black('L', 3, 52), quantity: 1 }));
    bag = reducer(bag, addToBag({ product: tee, variant: black('M', 2, 51), quantity: 5 }));
    expect(bag.items.map((i) => [i.key, i.quantity])).toEqual([['5:51', 2], ['5:52', 1]]);
    expect(variantLabel(bag.items[0])).toBe('Black, M');
    bag = reducer(bag, setQuantity({ key: '5:52', quantity: 3 }));
    bag = reducer(bag, removeFromBag('5:51'));
    expect(bag.items).toMatchObject([{ key: '5:52', size: 'L', quantity: 3 }]);
  });

  it('asks to choose again when a size is removed or a product gains sizes', () => {
    let bag = reducer(empty, addToBag({ product: tee, variant: black('M', 2, 51) }));
    bag = reducer(bag, addToBag({ product: tee, variant: black('L', 3, 52), quantity: 3 }));
    bag = reducer(bag, addToBag({ product: product({ id: 6, name: 'Cap' }) }));
    bag = reducer(bag, syncWithCatalog([
      { ...tee, active: true, variants: [black('L', 1, 52)] },
      { id: 6, name: 'Cap', price: 15, stock: 4, active: true, variants: [black('One size', 4, 61)] },
    ]));
    const [m, l, cap] = bag.items;
    expect(m).toMatchObject({ available: false, needsOption: true });
    expect(l).toMatchObject({ available: true, needsOption: false, quantity: 1, stock: 1 });
    expect(cap).toMatchObject({ available: false, needsOption: true });
    expect(selectBagSubtotal(state(bag))).toBe(20);
  });

  it('loads bags saved before sizes existed', async () => {
    localStorage.setItem('bag', JSON.stringify({ items: [{ productId: 3, name: 'Cap', price: 15, quantity: 2, available: true }] }));
    vi.resetModules();
    const fresh = (await import('./bagSlice')).default;
    const bag = fresh(undefined, { type: 'init' });
    expect(bag.items[0]).toMatchObject({ key: '3', variantId: null, quantity: 2 });
    localStorage.removeItem('bag');
  });
});
