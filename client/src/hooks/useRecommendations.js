import { useMemo } from 'react';
import { useSelector } from 'react-redux';
import { useGetProductCardsQuery, useGetRecommendationsQuery } from '../api/catalogApi';
import { useGetBoughtTogetherQuery } from '../api/recommendationsApi';
import { selectRecentlyViewed } from '../app/recentlyViewedSlice';

const NONE = [];

/** A product summary from /products/lookup in the shape ProductCard expects. */
export const summaryToCard = (s) => ({
  id: s.id, name: s.name, price: s.price, imageUrl: s.imageUrl, brand: s.brand, stock: s.stock, inStock: s.stock > 0,
});

/** Current catalog data for ids, kept in the given order. Hidden products are left out. */
function useCards(ids, { forSaleOnly }) {
  const key = ids.join(',');
  const { data, isFetching, isError } = useGetProductCardsQuery(ids, { skip: ids.length === 0 });
  const cards = useMemo(() => {
    if (!data || !key) return NONE;
    const byId = new Map(data.map((s) => [s.id, s]));
    return key.split(',').map((id) => byId.get(Number(id)))
      .filter((s) => s && s.active && (!forSaleOnly || s.stock > 0))
      .map(summaryToCard);
  }, [data, key, forSaleOnly]);
  return { cards, ready: ids.length === 0 || Boolean(data) || isError, isFetching };
}

/** "Customers also bought": products that were ordered together with the seeds, most often first. */
export function useBoughtTogether(seedIds, { exclude = NONE, limit = 4 } = {}) {
  const { data: ids = NONE, isError } = useGetBoughtTogetherQuery(
    { productIds: seedIds, limit: Math.min(24, limit * 2 + exclude.length) },
    { skip: seedIds.length === 0 },
  );
  const excludeKey = exclude.join(',');
  const wanted = useMemo(() => {
    const skip = new Set(excludeKey ? excludeKey.split(',').map(Number) : []);
    return ids.filter((id) => !skip.has(id));
  }, [ids, excludeKey]);
  const { cards, ready } = useCards(wanted, { forSaleOnly: true });
  return {
    products: cards.slice(0, limit),
    ready: seedIds.length === 0 || isError || (ids !== NONE && ready),
  };
}

/**
 * Recommendations from both signals: what other customers bought with the seeds first (real orders), then
 * products similar to the seeds (same category, brand and department). Seeds are newest first.
 */
export function useRecommended(seedIds, { exclude = NONE, limit = 8 } = {}) {
  const skip = seedIds.length === 0;
  const allExcluded = useMemo(() => [...new Set([...seedIds, ...exclude])], [seedIds, exclude]);
  const bought = useBoughtTogether(seedIds, { exclude: allExcluded, limit });
  const { data: similar, isError } = useGetRecommendationsQuery(
    { basedOn: seedIds.slice(0, 20), exclude: allExcluded.slice(0, 100), limit },
    { skip },
  );
  const products = useMemo(() => {
    const seen = new Set();
    return [...bought.products, ...(similar?.items ?? NONE)]
      .filter((p) => !seen.has(p.id) && seen.add(p.id))
      .slice(0, limit);
  }, [bought.products, similar, limit]);
  return { products, ready: skip || (bought.ready && (Boolean(similar) || isError)) };
}

/** Products the shopper opened on this device, newest first, without the ones in exclude. */
export function useRecentlyViewed({ exclude = NONE, limit = 4 } = {}) {
  const viewed = useSelector(selectRecentlyViewed);
  const excludeKey = exclude.join(',');
  const ids = useMemo(() => {
    const skip = new Set(excludeKey ? excludeKey.split(',').map(Number) : []);
    return viewed.filter((id) => !skip.has(id)).slice(0, limit);
  }, [viewed, excludeKey, limit]);
  const { cards, ready } = useCards(ids, { forSaleOnly: false });
  return { products: cards, ready };
}
