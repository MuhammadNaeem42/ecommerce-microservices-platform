import { api, toQuery } from './api';

/**
 * Marketplace money (finance-service, /api/finance/): each shop's balance, ledger, statements, bank details and
 * payouts, and the store's commission rates. A package counts once it is delivered and its return window is over.
 */
export const financeApi = api.injectEndpoints({
  endpoints: (build) => ({
    // ---- the signed-in seller's own money ----
    getSellerFinance: build.query({ query: () => 'finance/seller/finance', providesTags: ['Finance'] }),
    getSellerFinanceEntries: build.query({
      query: (params) => `finance/seller/finance/entries${toQuery(params)}`,
      providesTags: ['Finance'],
    }),
    getSellerStatement: build.query({
      query: ({ month }) => `finance/seller/finance/statement${toQuery({ month })}`,
      providesTags: ['Finance'],
    }),
    getSellerPayouts: build.query({
      query: (params) => `finance/seller/finance/payouts${toQuery(params)}`,
      providesTags: ['Finance'],
    }),
    requestPayout: build.mutation({
      query: (body) => ({ url: 'finance/seller/finance/payouts', method: 'POST', body }),
      invalidatesTags: ['Finance', 'AdminFinance'],
    }),
    cancelPayout: build.mutation({
      query: (id) => ({ url: `finance/seller/finance/payouts/${id}/cancel`, method: 'POST', body: {} }),
      invalidatesTags: ['Finance', 'AdminFinance'],
    }),
    saveBankAccount: build.mutation({
      query: (body) => ({ url: 'finance/seller/finance/bank-account', method: 'PUT', body }),
      invalidatesTags: ['Finance', 'AdminFinance'],
    }),

    // ---- the store ----
    getFinanceSummary: build.query({
      query: (days = 30) => `finance/admin/finance/summary${toQuery({ days })}`,
      providesTags: ['AdminFinance'],
    }),
    getFinanceSellers: build.query({
      query: (q) => `finance/admin/finance/sellers${toQuery({ q })}`,
      providesTags: ['AdminFinance'],
    }),
    getFinanceSeller: build.query({ query: (id) => `finance/admin/finance/sellers/${id}`, providesTags: ['AdminFinance'] }),
    getFinanceSellerEntries: build.query({
      query: ({ id, ...params }) => `finance/admin/finance/sellers/${id}/entries${toQuery(params)}`,
      providesTags: ['AdminFinance'],
    }),
    getFinanceSellerStatement: build.query({
      query: ({ id, month }) => `finance/admin/finance/sellers/${id}/statement${toQuery({ month })}`,
      providesTags: ['AdminFinance'],
    }),
    addAdjustment: build.mutation({
      query: ({ id, body }) => ({ url: `finance/admin/finance/sellers/${id}/adjustments`, method: 'POST', body }),
      invalidatesTags: ['AdminFinance', 'Finance'],
    }),
    getPayouts: build.query({
      query: (params) => `finance/admin/finance/payouts${toQuery(params)}`,
      providesTags: ['AdminFinance'],
    }),
    getPayoutCounts: build.query({ query: () => 'finance/admin/finance/payouts/counts', providesTags: ['AdminFinance'] }),
    getPayout: build.query({ query: (id) => `finance/admin/finance/payouts/${id}`, providesTags: ['AdminFinance'] }),
    markPayoutPaid: build.mutation({
      query: ({ id, body }) => ({ url: `finance/admin/finance/payouts/${id}/paid`, method: 'POST', body }),
      invalidatesTags: ['AdminFinance', 'Finance'],
    }),
    rejectPayout: build.mutation({
      query: ({ id, body }) => ({ url: `finance/admin/finance/payouts/${id}/reject`, method: 'POST', body }),
      invalidatesTags: ['AdminFinance', 'Finance'],
    }),
    getCommission: build.query({ query: () => 'finance/admin/finance/commission', providesTags: ['AdminFinance'] }),
    setCommissionRate: build.mutation({
      // scope: standard, categories or sellers
      query: ({ scope, id, body }) => ({
        url: scope === 'standard' ? 'finance/admin/finance/commission/standard' : `finance/admin/finance/commission/${scope}/${id}`,
        method: 'PUT',
        body,
      }),
      invalidatesTags: ['AdminFinance', 'Finance'],
    }),
    removeCommissionRate: build.mutation({
      query: ({ scope, id }) => ({ url: `finance/admin/finance/commission/${scope}/${id}`, method: 'DELETE' }),
      invalidatesTags: ['AdminFinance', 'Finance'],
    }),
  }),
});

export const {
  useGetSellerFinanceQuery, useGetSellerFinanceEntriesQuery, useGetSellerStatementQuery, useGetSellerPayoutsQuery,
  useRequestPayoutMutation, useCancelPayoutMutation, useSaveBankAccountMutation,
  useGetFinanceSummaryQuery, useGetFinanceSellersQuery, useGetFinanceSellerQuery, useGetFinanceSellerEntriesQuery,
  useGetFinanceSellerStatementQuery, useAddAdjustmentMutation, useGetPayoutsQuery, useGetPayoutCountsQuery, useGetPayoutQuery,
  useMarkPayoutPaidMutation, useRejectPayoutMutation, useGetCommissionQuery, useSetCommissionRateMutation,
  useRemoveCommissionRateMutation,
} = financeApi;
