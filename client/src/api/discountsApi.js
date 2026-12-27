import { api } from './api';

/** Discount codes (discount-service). Checkout sends the code to payment-service, which asks discount-service. */
export const discountsApi = api.injectEndpoints({
  endpoints: (build) => ({
    checkDiscount: build.mutation({ query: (body) => ({ url: 'discounts/check', method: 'POST', body }) }),

    // ---- administration ----
    getDiscounts: build.query({ query: () => 'discounts/admin/discounts', providesTags: ['Discounts'] }),
    saveDiscount: build.mutation({
      query: ({ id, body }) => ({
        url: id ? `discounts/admin/discounts/${id}` : 'discounts/admin/discounts', method: id ? 'PUT' : 'POST', body,
      }),
      invalidatesTags: ['Discounts'],
    }),
    deleteDiscount: build.mutation({
      query: (id) => ({ url: `discounts/admin/discounts/${id}`, method: 'DELETE' }),
      invalidatesTags: ['Discounts'],
    }),
  }),
});

export const {
  useCheckDiscountMutation, useGetDiscountsQuery, useSaveDiscountMutation, useDeleteDiscountMutation,
} = discountsApi;
