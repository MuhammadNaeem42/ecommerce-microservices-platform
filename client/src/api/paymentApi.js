import { api, toQuery } from './api';

export const paymentApi = api.injectEndpoints({
  endpoints: (build) => ({
    getPaymentConfig: build.query({ query: () => 'payment/payment/config' }),
    createPaymentIntent: build.mutation({ query: (body) => ({ url: 'payment/payment/intent', method: 'POST', body }) }),
    confirmPayment: build.mutation({
      query: (body) => ({ url: 'payment/payment/confirm', method: 'POST', body }),
      invalidatesTags: ['Orders', 'AdminOrders', 'Catalog'],
    }),
    getMyOrders: build.query({ query: () => 'payment/orders', providesTags: ['Orders'] }),
    getMyOrder: build.query({ query: (id) => `payment/orders/${id}`, providesTags: ['Orders'] }),

    getAdminOrders: build.query({ query: (params) => `payment/admin/orders${toQuery(params)}`, providesTags: ['AdminOrders'] }),
    getAdminOrder: build.query({ query: (id) => `payment/admin/orders/${id}`, providesTags: ['AdminOrders'] }),
    updateFulfillment: build.mutation({
      query: ({ id, body }) => ({ url: `payment/admin/orders/${id}/fulfillment`, method: 'PATCH', body }),
      invalidatesTags: ['AdminOrders'],
    }),
    refundOrder: build.mutation({
      query: ({ id, body }) => ({ url: `payment/admin/orders/${id}/refunds`, method: 'POST', body }),
      invalidatesTags: ['AdminOrders'],
    }),
    cancelOrder: build.mutation({
      query: ({ id, body }) => ({ url: `payment/admin/orders/${id}/cancel`, method: 'POST', body }),
      invalidatesTags: ['AdminOrders', 'AdminProducts', 'Catalog'],
    }),
    getSalesStats: build.query({ query: (params) => `payment/admin/stats${toQuery(params)}`, providesTags: ['AdminOrders'] }),
  }),
});

export const {
  useGetPaymentConfigQuery, useCreatePaymentIntentMutation, useConfirmPaymentMutation, useGetMyOrdersQuery,
  useGetMyOrderQuery, useGetAdminOrdersQuery, useGetAdminOrderQuery, useUpdateFulfillmentMutation,
  useRefundOrderMutation, useCancelOrderMutation, useGetSalesStatsQuery,
} = paymentApi;
