import { createSlice } from '@reduxjs/toolkit';

const STORAGE_KEY = 'auth';

function load() {
  try {
    const saved = JSON.parse(localStorage.getItem(STORAGE_KEY));
    if (saved?.token && new Date(saved.expiresAt) > new Date()) return saved;
  } catch {
    // ignore unreadable storage
  }
  return { token: null, expiresAt: null, user: null };
}

const authSlice = createSlice({
  name: 'auth',
  initialState: load,
  reducers: {
    setCredentials: (_state, { payload }) => ({ token: payload.token, expiresAt: payload.expiresAt, user: payload.user }),
    userUpdated: (state, { payload }) => {
      state.user = payload;
    },
    signedOut: () => ({ token: null, expiresAt: null, user: null }),
  },
});

export const { setCredentials, userUpdated, signedOut } = authSlice.actions;
export default authSlice.reducer;

export const selectUser = (state) => state.auth.user;
export const selectIsAdmin = (state) => state.auth.user?.role === 'ADMIN';

export function persistAuth(auth) {
  if (auth.token) localStorage.setItem(STORAGE_KEY, JSON.stringify(auth));
  else localStorage.removeItem(STORAGE_KEY);
}
