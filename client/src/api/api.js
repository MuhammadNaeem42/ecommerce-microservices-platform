import { createApi, fetchBaseQuery } from '@reduxjs/toolkit/query/react';
import { signedOut } from '../app/authSlice';

const rawBaseQuery = fetchBaseQuery({
  baseUrl: '/api',
  prepareHeaders: (headers, { getState }) => {
    const token = getState().auth.token;
    if (token) headers.set('Authorization', `Bearer ${token}`);
    return headers;
  },
});

/** A 401 on a request that carried a token means the session ended: sign out locally. */
const baseQuery = async (args, apiContext, extraOptions) => {
  const hadToken = Boolean(apiContext.getState().auth.token);
  const result = await rawBaseQuery(args, apiContext, extraOptions);
  if (result.error?.status === 401 && hadToken) {
    apiContext.dispatch(signedOut());
  }
  return result;
};

export const api = createApi({
  reducerPath: 'api',
  baseQuery,
  tagTypes: ['Catalog', 'Taxonomy', 'AdminProducts', 'Banners', 'Orders', 'AdminOrders', 'Users', 'Me', 'Wishlist',
    'Reviews', 'AdminReviews', 'Discounts', 'Emails', 'Addresses', 'Returns', 'AdminReturns',
    'MyShop', 'Shops', 'SellerProducts', 'AdminSellers', 'SellerOrders', 'Finance', 'AdminFinance'],
  endpoints: () => ({}),
});

/** The message to show for a failed request. */
export function errorMessage(error, fallback = 'Something went wrong. Try again.') {
  if (!error) return null;
  if (typeof error.data?.error === 'string') return error.data.error;
  if (error.status === 'FETCH_ERROR') return 'The store could not be reached. Check your connection and try again.';
  if (error.status === 403) return 'You do not have permission to do that.';
  if (error.status === 401) return 'Sign in to continue.';
  if (typeof error.status === 'number' && error.status >= 500) return 'The server had a problem. Try again in a moment.';
  return fallback;
}

/** Field errors from a 400 response: { fieldName: message }. */
export function fieldErrors(error) {
  return error?.data?.details ?? {};
}

export function toQuery(params) {
  const search = new URLSearchParams();
  Object.entries(params ?? {}).forEach(([key, value]) => {
    if (value !== undefined && value !== null && value !== '') search.set(key, String(value));
  });
  const text = search.toString();
  return text ? `?${text}` : '';
}
