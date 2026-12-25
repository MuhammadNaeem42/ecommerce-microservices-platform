import { describe, expect, it } from 'vitest';
import reducer, { clearRecentlyViewed, MAX_RECENTLY_VIEWED, productViewed } from './recentlyViewedSlice';

describe('recently viewed', () => {
  it('keeps the newest first without duplicates', () => {
    let state = reducer({ ids: [] }, productViewed(1));
    state = reducer(state, productViewed(2));
    state = reducer(state, productViewed(1));
    expect(state.ids).toEqual([1, 2]);
  });

  it('forgets the oldest past the limit and can be cleared', () => {
    let state = { ids: [] };
    for (let id = 1; id <= MAX_RECENTLY_VIEWED + 5; id += 1) state = reducer(state, productViewed(id));
    expect(state.ids).toHaveLength(MAX_RECENTLY_VIEWED);
    expect(state.ids[0]).toBe(MAX_RECENTLY_VIEWED + 5);
    expect(reducer(state, clearRecentlyViewed()).ids).toEqual([]);
  });
});
