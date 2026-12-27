import { api, toQuery } from './api';

const path = (kind) => `catalog/admin/${kind}`;

export const catalogApi = api.injectEndpoints({
  endpoints: (build) => ({
    // ---- storefront ----
    getHome: build.query({ query: () => 'catalog/home', providesTags: ['Catalog'] }),
    getNavigation: build.query({ query: () => 'catalog/navigation', providesTags: ['Catalog'] }),
    getProducts: build.query({ query: (params) => `catalog/products${toQuery(params)}`, providesTags: ['Catalog'] }),
    getFilters: build.query({ query: (params) => `catalog/filters${toQuery(params)}`, providesTags: ['Catalog'] }),
    getProduct: build.query({ query: (id) => `catalog/products/${id}`, providesTags: ['Catalog'] }),
    lookupProducts: build.query({
      query: (ids) => `catalog/products/lookup?ids=${ids.join(',')}`,
      keepUnusedDataFor: 0,
    }),
    /** Current data for product shelves (recently viewed, bought together); cached like other catalog reads. */
    getProductCards: build.query({
      query: (ids) => `catalog/products/lookup?ids=${ids.join(',')}`,
      providesTags: ['Catalog'],
    }),
    getRecommendations: build.query({
      query: ({ basedOn, exclude = [], limit }) =>
        `catalog/recommendations${toQuery({ basedOn: basedOn.join(','), exclude: exclude.join(','), limit })}`,
      providesTags: ['Catalog'],
    }),

    // ---- saved products (signed-in customers) ----
    getWishlist: build.query({ query: () => 'catalog/wishlist', providesTags: ['Wishlist'] }),
    /** product: the card to show straight away; the list is updated before the server answers. */
    addToWishlist: build.mutation({
      query: ({ product }) => ({ url: `catalog/wishlist/${product.id}`, method: 'PUT' }),
      async onQueryStarted({ product }, { dispatch, queryFulfilled }) {
        const patch = dispatch(catalogApi.util.updateQueryData('getWishlist', undefined, (list) => {
          if (!list.some((p) => p.id === product.id)) list.unshift(product);
        }));
        try { await queryFulfilled; } catch { patch.undo(); }
      },
      invalidatesTags: (_r, error) => (error ? ['Wishlist'] : []),
    }),
    removeFromWishlist: build.mutation({
      query: (productId) => ({ url: `catalog/wishlist/${productId}`, method: 'DELETE' }),
      async onQueryStarted(productId, { dispatch, queryFulfilled }) {
        const patch = dispatch(catalogApi.util.updateQueryData('getWishlist', undefined,
          (list) => list.filter((p) => p.id !== productId)));
        try { await queryFulfilled; } catch { patch.undo(); }
      },
    }),

    // ---- reviews ----
    getReviews: build.query({
      query: ({ productId, ...params }) => `catalog/products/${productId}/reviews${toQuery(params)}`,
      providesTags: (_r, _e, { productId }) => [{ type: 'Reviews', id: productId }],
    }),
    getMyReview: build.query({
      query: (productId) => `catalog/products/${productId}/reviews/mine`,
      providesTags: (_r, _e, productId) => [{ type: 'Reviews', id: `mine-${productId}` }],
    }),
    saveReview: build.mutation({
      query: ({ productId, body }) => ({ url: `catalog/products/${productId}/reviews/mine`, method: 'PUT', body }),
      invalidatesTags: (_r, _e, { productId }) => [{ type: 'Reviews', id: productId },
        { type: 'Reviews', id: `mine-${productId}` }, 'Catalog', 'AdminReviews'],
    }),
    deleteMyReview: build.mutation({
      query: (productId) => ({ url: `catalog/products/${productId}/reviews/mine`, method: 'DELETE' }),
      invalidatesTags: (_r, _e, productId) => [{ type: 'Reviews', id: productId },
        { type: 'Reviews', id: `mine-${productId}` }, 'Catalog', 'AdminReviews'],
    }),

    // ---- administration ----
    getAdminReviews: build.query({
      query: (params) => `catalog/admin/reviews${toQuery(params)}`,
      providesTags: ['AdminReviews'],
    }),
    setReviewHidden: build.mutation({
      query: ({ id, hidden }) => ({ url: `catalog/admin/reviews/${id}`, method: 'PATCH', body: { hidden } }),
      invalidatesTags: ['AdminReviews', 'Reviews', 'Catalog'],
    }),
    deleteReview: build.mutation({
      query: (id) => ({ url: `catalog/admin/reviews/${id}`, method: 'DELETE' }),
      invalidatesTags: ['AdminReviews', 'Reviews', 'Catalog'],
    }),
    getTaxonomy: build.query({
      query: (kind) => path(kind),
      providesTags: (_r, _e, kind) => [{ type: 'Taxonomy', id: kind }],
    }),
    saveTaxonomy: build.mutation({
      query: ({ kind, id, body }) => ({ url: id ? `${path(kind)}/${id}` : path(kind), method: id ? 'PUT' : 'POST', body }),
      invalidatesTags: (_r, _e, { kind }) => [{ type: 'Taxonomy', id: kind }, 'Catalog', 'AdminProducts'],
    }),
    deleteTaxonomy: build.mutation({
      query: ({ kind, id }) => ({ url: `${path(kind)}/${id}`, method: 'DELETE' }),
      invalidatesTags: (_r, _e, { kind }) => [{ type: 'Taxonomy', id: kind }, 'Catalog'],
    }),
    getAdminProducts: build.query({
      query: (params) => `catalog/admin/products${toQuery(params)}`,
      providesTags: ['AdminProducts'],
    }),
    getAdminProduct: build.query({
      query: (id) => `catalog/admin/products/${id}`,
      providesTags: (_r, _e, id) => [{ type: 'AdminProducts', id }],
    }),
    saveProduct: build.mutation({
      query: ({ id, body }) => ({
        url: id ? `catalog/admin/products/${id}` : 'catalog/admin/products',
        method: id ? 'PUT' : 'POST',
        body,
      }),
      invalidatesTags: ['AdminProducts', 'Catalog', 'Wishlist', { type: 'Taxonomy', id: 'brands' },
        { type: 'Taxonomy', id: 'categories' }, { type: 'Taxonomy', id: 'departments' }],
    }),
    deleteProduct: build.mutation({
      query: (id) => ({ url: `catalog/admin/products/${id}`, method: 'DELETE' }),
      invalidatesTags: ['AdminProducts', 'Catalog', 'Wishlist', 'AdminReviews'],
    }),
    getInventory: build.query({
      query: (threshold = 5) => `catalog/admin/inventory?lowStockThreshold=${threshold}`,
      providesTags: ['AdminProducts'],
    }),
    getBanners: build.query({ query: () => 'catalog/admin/banners', providesTags: ['Banners'] }),
    saveBanner: build.mutation({
      query: ({ id, body }) => ({ url: id ? `catalog/admin/banners/${id}` : 'catalog/admin/banners', method: id ? 'PUT' : 'POST', body }),
      invalidatesTags: ['Banners', 'Catalog'],
    }),
    deleteBanner: build.mutation({
      query: (id) => ({ url: `catalog/admin/banners/${id}`, method: 'DELETE' }),
      invalidatesTags: ['Banners', 'Catalog'],
    }),
    uploadImage: build.mutation({
      query: (file) => {
        const body = new FormData();
        body.append('file', file);
        return { url: 'catalog/admin/uploads', method: 'POST', body };
      },
    }),
  }),
});

export const {
  useGetHomeQuery, useGetNavigationQuery, useGetProductsQuery, useGetFiltersQuery, useGetProductQuery,
  useLookupProductsQuery, useGetProductCardsQuery, useGetRecommendationsQuery, useGetTaxonomyQuery, useSaveTaxonomyMutation, useDeleteTaxonomyMutation,
  useGetAdminProductsQuery, useGetAdminProductQuery, useSaveProductMutation, useDeleteProductMutation,
  useGetInventoryQuery, useGetBannersQuery, useSaveBannerMutation, useDeleteBannerMutation, useUploadImageMutation,
  useGetWishlistQuery, useAddToWishlistMutation, useRemoveFromWishlistMutation,
  useGetReviewsQuery, useGetMyReviewQuery, useSaveReviewMutation, useDeleteMyReviewMutation,
  useGetAdminReviewsQuery, useSetReviewHiddenMutation, useDeleteReviewMutation,
} = catalogApi;
