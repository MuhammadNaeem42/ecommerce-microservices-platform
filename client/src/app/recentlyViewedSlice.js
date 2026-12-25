import { createSlice } from '@reduxjs/toolkit';

const STORAGE_KEY = 'recentlyViewed';
export const MAX_RECENTLY_VIEWED = 20;

function load() {
  try {
    const saved = JSON.parse(localStorage.getItem(STORAGE_KEY));
    if (Array.isArray(saved?.ids)) return { ids: saved.ids.filter(Number.isInteger).slice(0, MAX_RECENTLY_VIEWED) };
  } catch {
    // ignore unreadable storage
  }
  return { ids: [] };
}

/** Product ids the shopper opened, newest first. Kept on this device only. */
const recentlyViewedSlice = createSlice({
  name: 'recentlyViewed',
  initialState: load,
  reducers: {
    productViewed: (state, { payload: id }) => {
      state.ids = [id, ...state.ids.filter((x) => x !== id)].slice(0, MAX_RECENTLY_VIEWED);
    },
    clearRecentlyViewed: (state) => {
      state.ids = [];
    },
  },
});

export const { productViewed, clearRecentlyViewed } = recentlyViewedSlice.actions;
export default recentlyViewedSlice.reducer;

export const selectRecentlyViewed = (state) => state.recentlyViewed.ids;

export function persistRecentlyViewed(recentlyViewed) {
  localStorage.setItem(STORAGE_KEY, JSON.stringify({ ids: recentlyViewed.ids }));
}
