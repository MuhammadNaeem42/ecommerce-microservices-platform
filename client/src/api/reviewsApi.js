import { api, toQuery } from './api';

/** Ratings and reviews (review-service). Saving one also updates the product's rating in the catalog. */
export const reviewsApi = api.injectEndpoints({
  endpoints: (build) => ({
    getReviews: build.query({
      query: ({ productId, ...params }) => `reviews/products/${productId}/reviews${toQuery(params)}`,
      providesTags: (_r, _e, { productId }) => [{ type: 'Reviews', id: productId }],
    }),
    /** The signed-in customer's reviews of some products (their orders page). */
    getMyReviews: build.query({
      query: (productIds) => `reviews/reviews/mine?productIds=${productIds.join(',')}`,
      providesTags: ['Reviews'],
    }),
    getMyReview: build.query({
      query: (productId) => `reviews/products/${productId}/reviews/mine`,
      providesTags: (_r, _e, productId) => [{ type: 'Reviews', id: `mine-${productId}` }],
    }),
    saveReview: build.mutation({
      query: ({ productId, body }) => ({ url: `reviews/products/${productId}/reviews/mine`, method: 'PUT', body }),
      invalidatesTags: (_r, _e, { productId }) => [{ type: 'Reviews', id: productId },
        { type: 'Reviews', id: `mine-${productId}` }, 'Catalog', 'AdminReviews'],
    }),
    deleteMyReview: build.mutation({
      query: (productId) => ({ url: `reviews/products/${productId}/reviews/mine`, method: 'DELETE' }),
      invalidatesTags: (_r, _e, productId) => [{ type: 'Reviews', id: productId },
        { type: 'Reviews', id: `mine-${productId}` }, 'Catalog', 'AdminReviews'],
    }),

    // ---- administration ----
    getAdminReviews: build.query({
      query: (params) => `reviews/admin/reviews${toQuery(params)}`,
      providesTags: ['AdminReviews'],
    }),
    setReviewHidden: build.mutation({
      query: ({ id, hidden }) => ({ url: `reviews/admin/reviews/${id}`, method: 'PATCH', body: { hidden } }),
      invalidatesTags: ['AdminReviews', 'Reviews', 'Catalog'],
    }),
    deleteReview: build.mutation({
      query: (id) => ({ url: `reviews/admin/reviews/${id}`, method: 'DELETE' }),
      invalidatesTags: ['AdminReviews', 'Reviews', 'Catalog'],
    }),
  }),
});

export const {
  useGetReviewsQuery, useGetMyReviewQuery, useGetMyReviewsQuery, useSaveReviewMutation, useDeleteMyReviewMutation,
  useGetAdminReviewsQuery, useSetReviewHiddenMutation, useDeleteReviewMutation,
} = reviewsApi;
