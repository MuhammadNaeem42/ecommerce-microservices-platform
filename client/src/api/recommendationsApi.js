import { api, toQuery } from './api';

/** "Customers also bought" (recommendation-service): product ids only; the catalog supplies the cards. */
export const recommendationsApi = api.injectEndpoints({
  endpoints: (build) => ({
    getBoughtTogether: build.query({
      query: ({ productIds, limit }) =>
        `recommendations/bought-together${toQuery({ productIds: productIds.join(','), limit })}`,
      providesTags: ['Orders'],
    }),
  }),
});

export const { useGetBoughtTogetherQuery } = recommendationsApi;
