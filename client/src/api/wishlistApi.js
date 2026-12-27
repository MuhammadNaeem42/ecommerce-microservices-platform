import { api } from './api';

/** Saved products of the signed-in customer (wishlist-service). */
export const wishlistApi = api.injectEndpoints({
  endpoints: (build) => ({
    getWishlist: build.query({ query: () => 'wishlist/items', providesTags: ['Wishlist'] }),
    /** product: the card to show straight away; the list is updated before the server answers. */
    addToWishlist: build.mutation({
      query: ({ product }) => ({ url: `wishlist/items/${product.id}`, method: 'PUT' }),
      async onQueryStarted({ product }, { dispatch, queryFulfilled }) {
        const patch = dispatch(wishlistApi.util.updateQueryData('getWishlist', undefined, (list) => {
          if (!list.some((p) => p.id === product.id)) list.unshift(product);
        }));
        try { await queryFulfilled; } catch { patch.undo(); }
      },
      invalidatesTags: (_r, error) => (error ? ['Wishlist'] : []),
    }),
    removeFromWishlist: build.mutation({
      query: (productId) => ({ url: `wishlist/items/${productId}`, method: 'DELETE' }),
      async onQueryStarted(productId, { dispatch, queryFulfilled }) {
        const patch = dispatch(wishlistApi.util.updateQueryData('getWishlist', undefined,
          (list) => list.filter((p) => p.id !== productId)));
        try { await queryFulfilled; } catch { patch.undo(); }
      },
    }),
  }),
});

export const { useGetWishlistQuery, useAddToWishlistMutation, useRemoveFromWishlistMutation } = wishlistApi;
