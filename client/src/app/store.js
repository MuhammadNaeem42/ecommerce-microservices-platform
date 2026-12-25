import { configureStore } from '@reduxjs/toolkit';
import authReducer, { persistAuth } from './authSlice';
import bagReducer, { persistBag } from './bagSlice';
import recentlyViewedReducer, { persistRecentlyViewed } from './recentlyViewedSlice';
import { api } from '../api/api';

export function makeStore() {
  const store = configureStore({
    reducer: {
      auth: authReducer,
      bag: bagReducer,
      recentlyViewed: recentlyViewedReducer,
      [api.reducerPath]: api.reducer,
    },
    middleware: (getDefault) => getDefault().concat(api.middleware),
  });

  let last = {};
  store.subscribe(() => {
    const { auth, bag, recentlyViewed } = store.getState();
    if (auth !== last.auth) persistAuth(auth);
    if (bag !== last.bag) persistBag(bag);
    if (recentlyViewed !== last.recentlyViewed) persistRecentlyViewed(recentlyViewed);
    last = { auth, bag, recentlyViewed };
  });
  return store;
}
