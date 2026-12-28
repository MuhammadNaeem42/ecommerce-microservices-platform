import { api, toQuery } from './api';

/** Emails sent to customers (notification-service), for admins. */
export const notificationsApi = api.injectEndpoints({
  endpoints: (build) => ({
    getEmails: build.query({ query: (params) => `notifications/admin/emails${toQuery(params)}`, providesTags: ['Emails'] }),
    getEmailSummary: build.query({ query: () => 'notifications/admin/emails/summary', providesTags: ['Emails'] }),
    getEmail: build.query({ query: (id) => `notifications/admin/emails/${id}`, providesTags: ['Emails'] }),
    retryEmail: build.mutation({
      query: (id) => ({ url: `notifications/admin/emails/${id}/retry`, method: 'POST' }),
      invalidatesTags: ['Emails'],
    }),
  }),
});

export const { useGetEmailsQuery, useGetEmailSummaryQuery, useGetEmailQuery, useRetryEmailMutation } = notificationsApi;
