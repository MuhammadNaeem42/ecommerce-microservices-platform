import { createSlice } from '@reduxjs/toolkit';

const STORAGE_KEY = 'bag';
export const MAX_PER_PRODUCT = 10;

function load() {
  try {
    const saved = JSON.parse(localStorage.getItem(STORAGE_KEY));
    if (Array.isArray(saved?.items)) return { items: saved.items };
  } catch {
    // ignore unreadable storage
  }
  return { items: [] };
}

const limit = (item) => Math.max(0, Math.min(MAX_PER_PRODUCT, item.stock ?? MAX_PER_PRODUCT));

/**
 * The bag keeps a snapshot of each product for display. Prices are re-read from the catalog on the bag
 * page and checkout always charges the catalog price, never this snapshot.
 */
const bagSlice = createSlice({
  name: 'bag',
  initialState: load,
  reducers: {
    addToBag: (state, { payload: { product, quantity = 1 } }) => {
      const existing = state.items.find((i) => i.productId === product.id);
      if (existing) {
        existing.quantity = Math.min(existing.quantity + quantity, limit(existing));
      } else {
        const item = {
          productId: product.id,
          name: product.name,
          brand: product.brand,
          price: Number(product.price),
          imageUrl: product.imageUrl,
          stock: product.stock,
          available: true,
        };
        item.quantity = Math.min(quantity, limit(item));
        if (item.quantity > 0) state.items.push(item);
      }
    },
    setQuantity: (state, { payload: { productId, quantity } }) => {
      const item = state.items.find((i) => i.productId === productId);
      if (item) item.quantity = Math.max(1, Math.min(quantity, limit(item)));
    },
    removeFromBag: (state, { payload: productId }) => {
      state.items = state.items.filter((i) => i.productId !== productId);
    },
    clearBag: (state) => {
      state.items = [];
    },
    /** Applies current catalog data (ProductSummary[]) to the bag. */
    syncWithCatalog: (state, { payload: summaries }) => {
      const byId = new Map(summaries.map((s) => [s.id, s]));
      for (const item of state.items) {
        const current = byId.get(item.productId);
        if (!current || !current.active) {
          item.available = false;
          continue;
        }
        item.available = current.stock > 0;
        item.name = current.name;
        item.brand = current.brand;
        item.price = Number(current.price);
        item.imageUrl = current.imageUrl;
        item.stock = current.stock;
        if (item.available) item.quantity = Math.max(1, Math.min(item.quantity, limit(item)));
      }
    },
  },
});

export const { addToBag, setQuantity, removeFromBag, clearBag, syncWithCatalog } = bagSlice.actions;
export default bagSlice.reducer;

export const selectBagItems = (state) => state.bag.items;
export const selectBagCount = (state) => state.bag.items.reduce((n, i) => n + i.quantity, 0);
export const selectBagSubtotal = (state) =>
  state.bag.items.filter((i) => i.available).reduce((sum, i) => sum + i.price * i.quantity, 0);

export function persistBag(bag) {
  localStorage.setItem(STORAGE_KEY, JSON.stringify({ items: bag.items }));
}
