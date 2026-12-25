import { describe, expect, it } from 'vitest';
import reducer, {
  addToBag, MAX_PER_PRODUCT, removeFromBag, selectBagCount, selectBagSubtotal, setQuantity, syncWithCatalog,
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
    bag = reducer(bag, setQuantity({ productId: 1, quantity: 0 }));
    expect(bag.items[0].quantity).toBe(1);
    bag = reducer(bag, setQuantity({ productId: 1, quantity: 99 }));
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
    bag = reducer(bag, removeFromBag(1));
    expect(bag.items.map((i) => i.productId)).toEqual([2]);
  });
});
