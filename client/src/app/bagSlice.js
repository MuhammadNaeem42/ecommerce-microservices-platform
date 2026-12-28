import { createSlice } from '@reduxjs/toolkit';

const STORAGE_KEY = 'bag';
export const MAX_PER_PRODUCT = 10;

/** One line per product, or per colour/size of a product that comes in several. */
export const bagKey = (productId, variantId) => (variantId ? `${productId}:${variantId}` : String(productId));

/** "Black, M", "M", "Black", or '' for a product sold as one item. */
export const variantLabel = (v) => [v?.color, v?.size].filter(Boolean).join(', ');

function load() {
  try {
    const saved = JSON.parse(localStorage.getItem(STORAGE_KEY));
    if (Array.isArray(saved?.items)) {
      // bags saved before sizes and colours existed have no key: each line is the plain product
      return { items: saved.items.map((i) => ({ variantId: null, ...i, key: i.key ?? bagKey(i.productId, i.variantId) })) };
    }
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
    /** variant: the chosen colour/size ({ id, color, size, stock }), for products that have them. */
    addToBag: (state, { payload: { product, variant = null, quantity = 1 } }) => {
      const key = bagKey(product.id, variant?.id);
      const existing = state.items.find((i) => i.key === key);
      if (existing) {
        existing.quantity = Math.min(existing.quantity + quantity, limit(existing));
      } else {
        const item = {
          key,
          productId: product.id,
          variantId: variant?.id ?? null,
          color: variant?.color ?? null,
          size: variant?.size ?? null,
          name: product.name,
          brand: product.brand,
          price: Number(product.price),
          imageUrl: product.imageUrl,
          stock: variant ? variant.stock : product.stock,
          available: true,
          needsOption: false,
        };
        item.quantity = Math.min(quantity, limit(item));
        if (item.quantity > 0) state.items.push(item);
      }
    },
    setQuantity: (state, { payload: { key, quantity } }) => {
      const item = state.items.find((i) => i.key === key);
      if (item) item.quantity = Math.max(1, Math.min(quantity, limit(item)));
    },
    removeFromBag: (state, { payload: key }) => {
      state.items = state.items.filter((i) => i.key !== key);
    },
    clearBag: (state) => {
      state.items = [];
    },
    /**
     * Applies current catalog data (ProductSummary[]) to the bag. A line whose colour/size was removed, or a
     * product that now comes in sizes, is flagged needsOption: the shopper chooses again on the product page.
     */
    syncWithCatalog: (state, { payload: summaries }) => {
      const byId = new Map(summaries.map((s) => [s.id, s]));
      for (const item of state.items) {
        const current = byId.get(item.productId);
        item.needsOption = false;
        if (!current || !current.active) {
          item.available = false;
          continue;
        }
        const variants = current.variants ?? [];
        const variant = item.variantId ? variants.find((v) => v.id === item.variantId) : null;
        if (variants.length ? !variant : item.variantId) {
          item.available = false;
          item.needsOption = true;
          continue;
        }
        item.stock = variant ? variant.stock : current.stock;
        if (variant) {
          item.color = variant.color;
          item.size = variant.size;
        }
        item.available = item.stock > 0;
        item.name = current.name;
        item.brand = current.brand;
        item.price = Number(current.price);
        item.imageUrl = current.imageUrl;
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
