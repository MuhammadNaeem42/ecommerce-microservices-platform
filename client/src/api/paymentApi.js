import { api, toQuery } from './api';

export const paymentApi = api.injectEndpoints({
  endpoints: (build) => ({
    getPaymentConfig: build.query({ query: () => 'payment/payment/config' }),
    createPaymentIntent: build.mutation({ query: (body) => ({ url: 'payment/payment/intent', method: 'POST', body }) }),
    placeCashOrder: build.mutation({
      query: (body) => ({ url: 'payment/payment/cash-on-delivery', method: 'POST', body }),
      invalidatesTags: ['Orders', 'AdminOrders', 'Catalog'],
    }),
    confirmPayment: build.mutation({
      query: (body) => ({ url: 'payment/payment/confirm', method: 'POST', body }),
      invalidatesTags: ['Orders', 'AdminOrders', 'Catalog'],
    }),
    getMyOrders: build.query({ query: () => 'payment/orders', providesTags: ['Orders'] }),
    getMyOrder: build.query({ query: (id) => `payment/orders/${id}`, providesTags: ['Orders'] }),
    cancelMyOrder: build.mutation({
      query: (id) => ({ url: `payment/orders/${id}/cancel`, method: 'POST' }),
      invalidatesTags: ['Orders', 'AdminOrders', 'Catalog'],
    }),
    trackOrder: build.mutation({ query: (body) => ({ url: 'payment/orders/track', method: 'POST', body }) }),
    getAdminOrders: build.query({ query: (params) => `payment/admin/orders${toQuery(params)}`, providesTags: ['AdminOrders'] }),
    getAdminOrder: build.query({ query: (id) => `payment/admin/orders/${id}`, providesTags: ['AdminOrders'] }),
    updateFulfillment: build.mutation({
      query: ({ id, body }) => ({ url: `payment/admin/orders/${id}/fulfillment`, method: 'PATCH', body }),
      invalidatesTags: ['AdminOrders'],
    }),
    /** One package of a marketplace order: any step, with its courier and tracking number. */
    updatePackage: build.mutation({
      query: ({ id, packageId, body }) => ({ url: `payment/admin/orders/${id}/packages/${packageId}`, method: 'PATCH', body }),
      invalidatesTags: ['AdminOrders', 'Orders', 'SellerOrders'],
    }),
    rejectPackage: build.mutation({
      query: ({ id, packageId, reason }) => ({ url: `payment/admin/orders/${id}/packages/${packageId}/reject`, method: 'POST', body: { reason } }),
      invalidatesTags: ['AdminOrders', 'Orders', 'SellerOrders', 'AdminProducts', 'Catalog'],
    }),
    refundOrder: build.mutation({
      query: ({ id, body }) => ({ url: `payment/admin/orders/${id}/refunds`, method: 'POST', body }),
      invalidatesTags: ['AdminOrders'],
    }),
    cancelOrder: build.mutation({
      query: ({ id, body }) => ({ url: `payment/admin/orders/${id}/cancel`, method: 'POST', body }),
      invalidatesTags: ['AdminOrders', 'AdminProducts', 'Catalog'],
    }),
    recordCashReceived: build.mutation({
      query: (id) => ({ url: `payment/admin/orders/${id}/cash-received`, method: 'POST' }),
      invalidatesTags: ['AdminOrders', 'Orders'],
    }),
    getSalesStats: build.query({ query: (params) => `payment/admin/stats${toQuery(params)}`, providesTags: ['AdminOrders'] }),

    // returns
    getOrderReturns: build.query({ query: (orderId) => `payment/orders/${orderId}/returns`, providesTags: ['Returns'] }),
    requestReturn: build.mutation({
      query: ({ orderId, body }) => ({ url: `payment/orders/${orderId}/returns`, method: 'POST', body }),
      invalidatesTags: ['Returns', 'AdminReturns'],
    }),
    withdrawReturn: build.mutation({
      query: ({ orderId, returnId }) => ({ url: `payment/orders/${orderId}/returns/${returnId}/withdraw`, method: 'POST' }),
      invalidatesTags: ['Returns', 'AdminReturns'],
    }),
    getAdminReturns: build.query({ query: (params) => `payment/admin/returns${toQuery(params)}`, providesTags: ['AdminReturns'] }),
    getAdminReturnCounts: build.query({ query: () => 'payment/admin/returns/counts', providesTags: ['AdminReturns'] }),
    getAdminReturn: build.query({ query: (id) => `payment/admin/returns/${id}`, providesTags: ['AdminReturns'] }),
    approveReturn: build.mutation({
      query: ({ id, body }) => ({ url: `payment/admin/returns/${id}/approve`, method: 'POST', body }),
      invalidatesTags: ['AdminReturns', 'Returns'],
    }),
    rejectReturn: build.mutation({
      query: ({ id, body }) => ({ url: `payment/admin/returns/${id}/reject`, method: 'POST', body }),
      invalidatesTags: ['AdminReturns', 'Returns'],
    }),
    refundReturn: build.mutation({
      query: ({ id, body }) => ({ url: `payment/admin/returns/${id}/refund`, method: 'POST', body }),
      invalidatesTags: ['AdminReturns', 'Returns', 'AdminOrders', 'Orders', 'AdminProducts', 'Catalog'],
    }),
  }),
});

export const {
  useGetPaymentConfigQuery, useCreatePaymentIntentMutation, usePlaceCashOrderMutation, useConfirmPaymentMutation,
  useGetMyOrdersQuery, useGetMyOrderQuery, useCancelMyOrderMutation, useTrackOrderMutation,
  useGetAdminOrdersQuery, useGetAdminOrderQuery, useUpdateFulfillmentMutation, useRefundOrderMutation,
  useUpdatePackageMutation, useRejectPackageMutation,
  useCancelOrderMutation, useRecordCashReceivedMutation, useGetSalesStatsQuery,
  useGetOrderReturnsQuery, useRequestReturnMutation, useWithdrawReturnMutation,
  useGetAdminReturnsQuery, useGetAdminReturnCountsQuery, useGetAdminReturnQuery,
  useApproveReturnMutation, useRejectReturnMutation, useRefundReturnMutation,
} = paymentApi;
