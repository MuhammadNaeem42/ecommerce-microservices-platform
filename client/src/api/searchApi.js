import { api } from './api';

export const searchApi = api.injectEndpoints({
  endpoints: (build) => ({
    getSuggestions: build.query({
      query: (q) => `search/suggestions?q=${encodeURIComponent(q)}`,
      keepUnusedDataFor: 30,
    }),
  }),
});

export const { useGetSuggestionsQuery } = searchApi;
