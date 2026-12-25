import Box from '@mui/material/Box';
import Typography from '@mui/material/Typography';
import ProductGrid from './ProductGrid';

/**
 * A titled row of products. Renders nothing until it has products, so a shelf with nothing to show (a new
 * shopper, a store without orders yet) never leaves an empty heading behind.
 */
export default function ProductShelf({ title, description, products, action, columns = { xs: 2, md: 4 } }) {
  if (!products?.length) return null;
  const headingId = `shelf-${title.toLowerCase().replace(/[^a-z0-9]+/g, '-')}`;
  return (
    <Box component="section" aria-labelledby={headingId} sx={{ mt: { xs: 6, md: 8 } }}>
      <Box sx={{ display: 'flex', alignItems: 'baseline', justifyContent: 'space-between', gap: 2, mb: description ? 0.5 : 2.5 }}>
        <Typography id={headingId} variant="h2">{title}</Typography>
        {action}
      </Box>
      {description && <Typography sx={{ color: 'text.secondary', mb: 2.5 }}>{description}</Typography>}
      <ProductGrid products={products} columns={columns} />
    </Box>
  );
}
