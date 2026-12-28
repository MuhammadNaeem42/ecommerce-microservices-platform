import { api, toQuery } from './api';
import { setCredentials } from '../app/authSlice';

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
  useForgotPasswordMutation, useResetPasswordMutation,
  useGetUsersQuery, useGetUserStatsQuery, useUpdateUserMutation,
} = authApi;
