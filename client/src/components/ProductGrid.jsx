import Box from '@mui/material/Box';
import Skeleton from '@mui/material/Skeleton';
import ProductCard from './ProductCard';
import WishlistButton from './WishlistButton';

export default function ProductGrid({ products, loading, placeholders = 8, columns = { xs: 2, sm: 3, lg: 4 } }) {
  const template = Object.fromEntries(Object.entries(columns).map(([bp, n]) => [bp, `repeat(${n}, minmax(0, 1fr))`]));
  return (
    <Box sx={{ display: 'grid', gridTemplateColumns: template, columnGap: { xs: 2, md: 3 }, rowGap: { xs: 3, md: 4.5 } }}>
      {loading
        ? Array.from({ length: placeholders }, (_, i) => (
            <Box key={i}>
              <Skeleton variant="rectangular" sx={{ aspectRatio: '4 / 5', height: 'auto', borderRadius: 1 }} />
              <Skeleton width="40%" sx={{ mt: 1.5 }} />
              <Skeleton width="80%" />
            </Box>
          ))
        : products.map((p) => <ProductCard key={p.id} product={p} action={<WishlistButton product={p} />} />)}
    </Box>
  );
}
