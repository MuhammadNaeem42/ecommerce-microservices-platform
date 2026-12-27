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
    getBoughtTogether: build.query({
      query: ({ productIds, limit }) =>
        `payment/recommendations/bought-together${toQuery({ productIds: productIds.join(','), limit })}`,
      providesTags: ['Orders'],
    }),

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
    recordCashReceived: build.mutation({
      query: (id) => ({ url: `payment/admin/orders/${id}/cash-received`, method: 'POST' }),
      invalidatesTags: ['AdminOrders', 'Orders'],
    }),
    getSalesStats: build.query({ query: (params) => `payment/admin/stats${toQuery(params)}`, providesTags: ['AdminOrders'] }),

    // ---- discount codes ----
    checkDiscount: build.mutation({ query: (body) => ({ url: 'payment/payment/discounts/check', method: 'POST', body }) }),
    getDiscounts: build.query({ query: () => 'payment/admin/discounts', providesTags: ['Discounts'] }),
    saveDiscount: build.mutation({
      query: ({ id, body }) => ({ url: id ? `payment/admin/discounts/${id}` : 'payment/admin/discounts', method: id ? 'PUT' : 'POST', body }),
      invalidatesTags: ['Discounts'],
    }),
    deleteDiscount: build.mutation({
      query: (id) => ({ url: `payment/admin/discounts/${id}`, method: 'DELETE' }),
      invalidatesTags: ['Discounts'],
    }),
  }),
});

export const {
  useGetPaymentConfigQuery, useCreatePaymentIntentMutation, usePlaceCashOrderMutation, useConfirmPaymentMutation,
  useGetMyOrdersQuery, useGetMyOrderQuery, useCancelMyOrderMutation, useGetBoughtTogetherQuery,
  useGetAdminOrdersQuery, useGetAdminOrderQuery, useUpdateFulfillmentMutation, useRefundOrderMutation,
  useCancelOrderMutation, useRecordCashReceivedMutation, useGetSalesStatsQuery,
  useCheckDiscountMutation, useGetDiscountsQuery, useSaveDiscountMutation, useDeleteDiscountMutation,
} = paymentApi;
