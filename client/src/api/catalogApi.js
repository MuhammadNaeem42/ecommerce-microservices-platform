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

    // ---- administration ----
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
      invalidatesTags: ['AdminProducts', 'Catalog', { type: 'Taxonomy', id: 'brands' },
        { type: 'Taxonomy', id: 'categories' }, { type: 'Taxonomy', id: 'departments' }],
    }),
    deleteProduct: build.mutation({
      query: (id) => ({ url: `catalog/admin/products/${id}`, method: 'DELETE' }),
      invalidatesTags: ['AdminProducts', 'Catalog'],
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
  useLookupProductsQuery, useGetTaxonomyQuery, useSaveTaxonomyMutation, useDeleteTaxonomyMutation,
  useGetAdminProductsQuery, useGetAdminProductQuery, useSaveProductMutation, useDeleteProductMutation,
  useGetInventoryQuery, useGetBannersQuery, useSaveBannerMutation, useDeleteBannerMutation, useUploadImageMutation,
} = catalogApi;
