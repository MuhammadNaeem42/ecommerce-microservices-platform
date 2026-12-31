import { api, toQuery } from './api';

/**
 * The marketplace: shops (seller-account-service, /api/seller/) and each seller's own products (the catalog's
 * /seller/ routes). A shop's status reaches the catalog within seconds of a decision.
 */
export const sellerApi = api.injectEndpoints({
  endpoints: (build) => ({
    // ---- the signed-in person's shop ----
    getMyShop: build.query({ query: () => 'seller/sellers/me', providesTags: ['MyShop'] }),
    applyForShop: build.mutation({
      query: (body) => ({ url: 'seller/sellers/me', method: 'POST', body }),
      invalidatesTags: ['MyShop'],
    }),
    updateMyShop: build.mutation({
      query: (body) => ({ url: 'seller/sellers/me', method: 'PUT', body }),
      invalidatesTags: ['MyShop', 'Shops'],
    }),

    /** The shop page's logo, banner and policies. */
    saveShopProfile: build.mutation({
      query: (body) => ({ url: 'seller/sellers/me/profile', method: 'PUT', body }),
      invalidatesTags: ['MyShop', 'Shops'],
    }),
    /** Going on holiday, or changing its date and message: products are hidden until the seller is back. */
    startHoliday: build.mutation({
      query: (body) => ({ url: 'seller/sellers/me/holiday', method: 'PUT', body }),
      invalidatesTags: ['MyShop', 'Shops'],
    }),
    endHoliday: build.mutation({
      query: () => ({ url: 'seller/sellers/me/holiday', method: 'DELETE' }),
      invalidatesTags: ['MyShop', 'Shops'],
    }),
    /** A verification document (PDF, JPEG or PNG, at most 10 MB), kept privately. */
    uploadShopDocument: build.mutation({
      query: ({ file, kind }) => {
        const body = new FormData();
        body.append('file', file);
        body.append('kind', kind);
        return { url: 'seller/sellers/me/documents', method: 'POST', body };
      },
      invalidatesTags: ['MyShop'],
    }),
    deleteShopDocument: build.mutation({
      query: (id) => ({ url: `seller/sellers/me/documents/${id}`, method: 'DELETE' }),
      invalidatesTags: ['MyShop'],
    }),
    submitVerification: build.mutation({
      query: () => ({ url: 'seller/sellers/me/verification', method: 'POST' }),
      invalidatesTags: ['MyShop', 'AdminSellers'],
    }),

    // ---- shop pages ----
    getShop: build.query({ query: (slug) => `seller/shops/${encodeURIComponent(slug)}`, providesTags: ['Shops'] }),

    // ---- the seller's own products ----
    getSellerProducts: build.query({
      query: (params) => `catalog/seller/products${toQuery(params)}`,
      providesTags: ['SellerProducts'],
    }),
    getSellerProduct: build.query({
      query: (id) => `catalog/seller/products/${id}`,
      providesTags: (_r, _e, id) => [{ type: 'SellerProducts', id }],
    }),
    saveSellerProduct: build.mutation({
      query: ({ id, body }) => ({
        url: id ? `catalog/seller/products/${id}` : 'catalog/seller/products',
        method: id ? 'PUT' : 'POST',
        body,
      }),
      invalidatesTags: ['SellerProducts', 'Catalog', 'AdminProducts', 'Wishlist'],
    }),
    deleteSellerProduct: build.mutation({
      query: (id) => ({ url: `catalog/seller/products/${id}`, method: 'DELETE' }),
      invalidatesTags: ['SellerProducts', 'Catalog', 'AdminProducts', 'Wishlist'],
    }),
    getSellerSummary: build.query({ query: () => 'catalog/seller/summary', providesTags: ['SellerProducts'] }),
    /** departments | categories | brands: what a product can be filed under (the store sets these up). */
    getSellerChoices: build.query({ query: (kind) => `catalog/seller/${kind}` }),

    // ---- the seller's own orders and customers (payment-service's /seller/ routes) ----
    /** show: ALL | NEW | ACCEPTED | PACKED | SHIPPED | DELIVERED | CLOSED | OPEN */
    getSellerOrders: build.query({ query: (params) => `payment/seller/orders${toQuery(params)}`, providesTags: ['SellerOrders'] }),
    getSellerOrderCounts: build.query({ query: () => 'payment/seller/orders/counts', providesTags: ['SellerOrders'] }),
    getSellerOrder: build.query({ query: (id) => `payment/seller/orders/${id}`, providesTags: ['SellerOrders'] }),
    /** action: accept | pack | ship ({ carrier, trackingNumber }) | deliver | reject ({ reason }) */
    sellerOrderAction: build.mutation({
      query: ({ id, action, body }) => ({ url: `payment/seller/orders/${id}/${action}`, method: 'POST', body: body ?? {} }),
      invalidatesTags: ['SellerOrders', 'SellerProducts', 'Orders', 'AdminOrders'],
    }),
    getSellerCustomers: build.query({ query: (params) => `payment/seller/customers${toQuery(params)}`, providesTags: ['SellerOrders'] }),
    getSellerSales: build.query({ query: (params) => `payment/seller/sales${toQuery(params)}`, providesTags: ['SellerOrders'] }),

    // ---- the store's admins ----
    getAdminSellers: build.query({
      query: (params) => `seller/admin/sellers${toQuery(params)}`,
      providesTags: ['AdminSellers'],
    }),
    getAdminSellerCounts: build.query({ query: () => 'seller/admin/sellers/counts', providesTags: ['AdminSellers'] }),
    getAdminSeller: build.query({ query: (id) => `seller/admin/sellers/${id}`, providesTags: ['AdminSellers'] }),
    /** action: approve | reject | suspend | reinstate; reject and suspend need a reason. */
    decideSeller: build.mutation({
      query: ({ id, action, reason }) => ({
        url: `seller/admin/sellers/${id}/${action}`, method: 'POST', body: reason ? { reason } : {},
      }),
      invalidatesTags: ['AdminSellers', 'Shops', 'AdminProducts'],
    }),
  }),
});

export const {
  useGetMyShopQuery, useApplyForShopMutation, useUpdateMyShopMutation, useGetShopQuery,
  useGetSellerProductsQuery, useGetSellerProductQuery, useSaveSellerProductMutation, useDeleteSellerProductMutation,
  useGetSellerChoicesQuery, useGetSellerSummaryQuery,
  useGetSellerOrdersQuery, useGetSellerOrderCountsQuery, useGetSellerOrderQuery, useSellerOrderActionMutation,
  useGetSellerCustomersQuery, useGetSellerSalesQuery,
  useGetAdminSellersQuery, useGetAdminSellerCountsQuery, useGetAdminSellerQuery, useDecideSellerMutation,
  useSaveShopProfileMutation, useStartHolidayMutation, useEndHolidayMutation, useUploadShopDocumentMutation,
  useDeleteShopDocumentMutation, useSubmitVerificationMutation,
} = sellerApi;

/** ": the reason." after a sentence, with a full stop unless the admin wrote one; just "." without a reason. */
export const withReason = (note) => (note ? `: ${note}${/[.!?]$/.test(note) ? '' : '.'}` : '.');

/** How a shop's status reads, for its seller and for the store's admins. */
export const SHOP_STATUS = {
  PENDING: { label: 'Waiting for approval', admin: 'Waiting', color: 'warning' },
  APPROVED: { label: 'Open', admin: 'Open', color: 'success' },
  REJECTED: { label: 'Not approved', admin: 'Rejected', color: 'default' },
  SUSPENDED: { label: 'Paused by the store', admin: 'Suspended', color: 'error' },
};

/** A shop's identity check, for its seller and for the store's admins. */
export const VERIFICATION = {
  NONE: { label: 'Not verified', color: 'default' },
  SUBMITTED: { label: 'Being checked', color: 'warning' },
  VERIFIED: { label: 'Verified', color: 'success' },
  REJECTED: { label: 'Needs changes', color: 'error' },
};

/** What a verification document is. */
export const DOCUMENT_KINDS = {
  IDENTITY: 'Identity document (ID card or passport)',
  BUSINESS_REGISTRATION: 'Business registration',
  ADDRESS_PROOF: 'Proof of address',
  OTHER: 'Other',
};
