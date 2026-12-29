import { STORE_NAME } from '../config';

/** Whether an order is shown package by package: it is sent in several, or by a marketplace shop. */
export const showsPackages = (order) => (order.packages?.length ?? 0) > 1 || Boolean(order.packages?.some((p) => p.seller));

/** Who sends a package: a shop, or the store itself. */
export const senderName = (pkg) => pkg.seller?.name ?? STORE_NAME;
