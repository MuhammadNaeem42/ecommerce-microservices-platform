import { api, toQuery } from './api';
import { setCredentials } from '../app/authSlice';

/** The same account with a fresh token (its name changed, or its password): keep the cached data. */
const refreshCredentials = async (_arg, { dispatch, queryFulfilled }) => {
  try {
    const { data } = await queryFulfilled;
    dispatch(setCredentials(data));
  } catch {
    // the form shows the error
  }
};

const storeCredentials = async (_arg, { dispatch, queryFulfilled }) => {
  try {
    const { data } = await queryFulfilled;
    // Cached data belongs to the previous visitor; start fresh for the signed-in user.
    dispatch(api.util.resetApiState());
    dispatch(setCredentials(data));
  } catch {
    // the form shows the error
  }
};

export const authApi = api.injectEndpoints({
  endpoints: (build) => ({
    getAuthConfig: build.query({ query: () => 'auth/auth/config' }),
    login: build.mutation({ query: (body) => ({ url: 'auth/auth/login', method: 'POST', body }), onQueryStarted: storeCredentials }),
    signup: build.mutation({ query: (body) => ({ url: 'auth/auth/signup', method: 'POST', body }), onQueryStarted: storeCredentials }),
    googleLogin: build.mutation({
      query: (credential) => ({ url: 'auth/auth/google', method: 'POST', body: { credential } }),
      onQueryStarted: storeCredentials,
    }),
    getMe: build.query({ query: () => 'auth/auth/me', providesTags: ['Me'] }),
    updateProfile: build.mutation({
      query: (body) => ({ url: 'auth/auth/me', method: 'PATCH', body }),
      onQueryStarted: refreshCredentials,
      invalidatesTags: ['Me'],
    }),
    changePassword: build.mutation({
      query: (body) => ({ url: 'auth/auth/me/password', method: 'POST', body }),
      onQueryStarted: refreshCredentials,
      invalidatesTags: ['Me'],
    }),
    getAddresses: build.query({ query: () => 'auth/auth/me/addresses', providesTags: ['Addresses'] }),
    addAddress: build.mutation({
      query: (body) => ({ url: 'auth/auth/me/addresses', method: 'POST', body }),
      invalidatesTags: ['Addresses'],
    }),
    updateAddress: build.mutation({
      query: ({ id, body }) => ({ url: `auth/auth/me/addresses/${id}`, method: 'PUT', body }),
      invalidatesTags: ['Addresses'],
    }),
    deleteAddress: build.mutation({
      query: (id) => ({ url: `auth/auth/me/addresses/${id}`, method: 'DELETE' }),
      invalidatesTags: ['Addresses'],
    }),
    forgotPassword: build.mutation({ query: (email) => ({ url: 'auth/auth/password/forgot', method: 'POST', body: { email } }) }),
    resetPassword: build.mutation({
      query: (body) => ({ url: 'auth/auth/password/reset', method: 'POST', body }),
      onQueryStarted: storeCredentials,
    }),

    getUsers: build.query({ query: (params) => `auth/admin/users${toQuery(params)}`, providesTags: ['Users'] }),
    getUserStats: build.query({ query: () => 'auth/admin/users/stats', providesTags: ['Users'] }),
    updateUser: build.mutation({
      query: ({ id, body }) => ({ url: `auth/admin/users/${id}`, method: 'PATCH', body }),
      invalidatesTags: ['Users'],
    }),
  }),
});

export const {
  useGetAuthConfigQuery, useLoginMutation, useSignupMutation, useGoogleLoginMutation, useGetMeQuery,
  useForgotPasswordMutation, useResetPasswordMutation, useUpdateProfileMutation, useChangePasswordMutation,
  useGetAddressesQuery, useAddAddressMutation, useUpdateAddressMutation, useDeleteAddressMutation,
  useGetUsersQuery, useGetUserStatsQuery, useUpdateUserMutation,
} = authApi;
