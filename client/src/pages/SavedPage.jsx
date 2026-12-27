import { Link as RouterLink } from 'react-router';
import Alert from '@mui/material/Alert';
import Button from '@mui/material/Button';
import Container from '@mui/material/Container';
import Typography from '@mui/material/Typography';
import FavoriteBorder from '@mui/icons-material/FavoriteBorder';
import { useGetWishlistQuery } from '../api/wishlistApi';
import { errorMessage } from '../api/api';
import EmptyState from '../components/EmptyState';
import ProductGrid from '../components/ProductGrid';

/** Products the customer saved with the heart. Hidden or deleted products drop off by themselves. */
export default function SavedPage() {
  const { data: products = [], isLoading, error } = useGetWishlistQuery();
  return (
    <Container maxWidth="xl" sx={{ pt: { xs: 3, md: 5 } }}>
      <Typography variant="h1" sx={{ fontSize: { xs: '2rem', md: '2.5rem' }, mb: 0.5 }}>Saved items</Typography>
      {!isLoading && products.length > 0 && (
        <Typography sx={{ color: 'text.secondary', mb: 3 }}>
          {products.length} {products.length === 1 ? 'item' : 'items'}. Prices and stock are live.
        </Typography>
      )}
      {error && <Alert severity="error" sx={{ my: 3 }}>{errorMessage(error)}</Alert>}
      {!error && !isLoading && products.length === 0 ? (
        <EmptyState icon={<FavoriteBorder />} title="Nothing saved yet"
          action={<Button variant="contained" component={RouterLink} to="/products">Browse products</Button>}>
          Tap the heart on any product to keep it here for later.
        </EmptyState>
      ) : (
        <ProductGrid products={products} loading={isLoading} placeholders={4} />
      )}
    </Container>
  );
}
