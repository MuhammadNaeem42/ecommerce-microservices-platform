import { useSelector } from 'react-redux';
import { selectUser } from '../app/authSlice';
import { useGetWishlistQuery } from '../api/wishlistApi';

/** Ids of the signed-in customer's saved products (one shared request for every heart on the page). */
export function useSavedIds() {
  const user = useSelector(selectUser);
  const { data } = useGetWishlistQuery(undefined, { skip: !user });
  return new Set((user ? data : null)?.map((p) => p.id) ?? []);
}
