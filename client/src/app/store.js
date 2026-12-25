import { configureStore } from '@reduxjs/toolkit';
import authReducer, { persistAuth } from './authSlice';
import bagReducer, { persistBag } from './bagSlice';
import { api } from '../api/api';

export function makeStore() {
  const store = configureStore({
    reducer: {
      auth: authReducer,
      bag: bagReducer,
      [api.reducerPath]: api.reducer,
    },
    middleware: (getDefault) => getDefault().concat(api.middleware),
  });

  let last = {};
  store.subscribe(() => {
    const { auth, bag } = store.getState();
    if (auth !== last.auth) persistAuth(auth);
    if (bag !== last.bag) persistBag(bag);
    last = { auth, bag };
  });
  return store;
}
