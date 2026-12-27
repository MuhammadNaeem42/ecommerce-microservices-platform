import { Link as RouterLink } from 'react-router';
import Box from '@mui/material/Box';
import Typography from '@mui/material/Typography';
import ProductImage from './ProductImage';
import PriceTag from './PriceTag';
import StarRating from './StarRating';
import { palette } from '../theme';

/**
 * action: an optional control laid over the image corner (the save heart). It sits beside the link, not inside
 * it, so it stays a separate button for keyboards and screen readers.
 */
export default function ProductCard({ product, action }) {
  const lowStock = product.inStock && product.stock <= 3;
  return (
    <Box sx={{ position: 'relative' }}>
      <Box
        component={RouterLink}
        to={`/products/${product.id}`}
        sx={{
          display: 'block',
          color: 'inherit',
          textDecoration: 'none',
          '&:focus-visible': { outline: `2px solid ${palette.ink}`, outlineOffset: 4 },
          '&:hover img': { transform: 'scale(1.03)' },
          '& img': { transition: 'transform 300ms ease' },
        }}
      >
        <Box sx={{ position: 'relative' }}>
          <ProductImage src={product.imageUrl} alt={product.name} sx={{ borderRadius: 1, opacity: product.inStock ? 1 : 0.55 }} />
          <Box sx={{ position: 'absolute', left: 10, bottom: 12 }}>
            <PriceTag price={product.price} />
          </Box>
        </Box>
        <Box sx={{ pt: 1.5 }}>
          <Typography variant="body2" sx={{ color: 'text.secondary', fontWeight: 600 }}>
            {product.brand}
          </Typography>
          <Typography variant="body1" sx={{ fontWeight: 600, lineHeight: 1.35 }}>
            {product.name}
          </Typography>
          {product.reviewCount > 0 && (
            <Box sx={{ mt: 0.25 }}><StarRating rating={product.rating} count={product.reviewCount} showAverage={false} /></Box>
          )}
          {!product.inStock && (
            <Typography variant="body2" sx={{ color: 'error.main', fontWeight: 600, mt: 0.5 }}>Sold out</Typography>
          )}
          {lowStock && (
            <Typography variant="body2" sx={{ color: 'warning.main', fontWeight: 600, mt: 0.5 }}>
              Only {product.stock} left
            </Typography>
          )}
        </Box>
      </Box>
      {action && <Box sx={{ position: 'absolute', top: 8, right: 8 }}>{action}</Box>}
    </Box>
  );
}
