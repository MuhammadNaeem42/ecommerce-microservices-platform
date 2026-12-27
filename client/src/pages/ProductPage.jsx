import { useEffect, useMemo, useState } from 'react';
import { Link as RouterLink, useNavigate, useParams } from 'react-router';
import { useDispatch, useSelector } from 'react-redux';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Breadcrumbs from '@mui/material/Breadcrumbs';
import Button from '@mui/material/Button';
import Container from '@mui/material/Container';
import Link from '@mui/material/Link';
import MenuItem from '@mui/material/MenuItem';
import Skeleton from '@mui/material/Skeleton';
import Snackbar from '@mui/material/Snackbar';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import { useGetProductQuery } from '../api/catalogApi';
import { errorMessage } from '../api/api';
import { addToBag, MAX_PER_PRODUCT, selectBagItems } from '../app/bagSlice';
import EmptyState from '../components/EmptyState';
import PriceTag from '../components/PriceTag';
import ProductImage from '../components/ProductImage';
import ProductReviews from '../components/ProductReviews';
import ProductShelf from '../components/ProductShelf';
import StarRating from '../components/StarRating';
import WishlistButton from '../components/WishlistButton';
import { clearRecentlyViewed, productViewed } from '../app/recentlyViewedSlice';
import { useBoughtTogether, useRecentlyViewed } from '../hooks/useRecommendations';
import { palette } from '../theme';

export default function ProductPage() {
  const { id } = useParams();
  const navigate = useNavigate();
  const dispatch = useDispatch();
  const { data: product, isLoading, error } = useGetProductQuery(id);
  const inBag = useSelector(selectBagItems).find((i) => i.productId === Number(id))?.quantity ?? 0;
  const [imageIndex, setImageIndex] = useState(0);
  const [quantity, setQuantity] = useState(1);
  const [added, setAdded] = useState(false);
  const productId = Number(id);
  const seeds = useMemo(() => [productId], [productId]);
  const alsoBought = useBoughtTogether(seeds, { exclude: seeds, limit: 4 });
  const recent = useRecentlyViewed({ exclude: seeds, limit: 4 });

  const viewedId = product?.active ? product.id : null;
  useEffect(() => {
    if (viewedId) dispatch(productViewed(viewedId));
  }, [viewedId, dispatch]);

  if (isLoading) {
    return (
      <Container maxWidth="lg" sx={{ py: 5, display: 'grid', gridTemplateColumns: { md: '1fr 1fr' }, gap: 5 }}>
        <Skeleton variant="rectangular" sx={{ aspectRatio: '4 / 5', height: 'auto' }} />
        <Box><Skeleton width="30%" /><Skeleton height={60} /><Skeleton width="40%" height={50} /></Box>
      </Container>
    );
  }
  if (error?.status === 404) {
    return (
      <Container maxWidth="lg">
        <EmptyState title="This product is no longer available" action={<Button variant="contained" component={RouterLink} to="/products">Browse products</Button>}>
          It may have sold out or been removed from the store.
        </EmptyState>
      </Container>
    );
  }
  if (error) return <Container sx={{ py: 5 }}><Alert severity="error">{errorMessage(error)}</Alert></Container>;

  const maxQty = Math.max(0, Math.min(MAX_PER_PRODUCT, product.stock) - inBag);
  // the shape the saved list holds (a product card)
  const wishlistCard = {
    id: product.id, name: product.name, price: product.price, imageUrl: product.images[0] ?? null, brand: product.brand.name,
    stock: product.stock, inStock: product.inStock, rating: product.rating, reviewCount: product.reviewCount,
  };
  const images = product.images.length ? product.images : [null];

  const add = () => {
    dispatch(addToBag({ product: { ...product, imageUrl: product.images[0], brand: product.brand.name }, quantity }));
    setAdded(true);
    setQuantity(1);
  };

  return (
    <Container maxWidth="lg" sx={{ pt: { xs: 2, md: 4 } }}>
      <Breadcrumbs sx={{ mb: 3 }}>
        <Link component={RouterLink} to={`/products?department=${product.department.slug}`} color="inherit">{product.department.name}</Link>
        <Link component={RouterLink} to={`/products?department=${product.department.slug}&category=${product.category.slug}`} color="inherit">
          {product.category.name}
        </Link>
        <Typography color="text.primary" sx={{ maxWidth: 260, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{product.name}</Typography>
      </Breadcrumbs>

      <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', md: '1.1fr 1fr' }, gap: { xs: 3, md: 6 } }}>
        <Box>
          <ProductImage src={images[imageIndex]} alt={product.name} sx={{ borderRadius: 1 }} />
          {images.length > 1 && (
            <Box sx={{ display: 'flex', gap: 1, mt: 1.5, flexWrap: 'wrap' }}>
              {images.map((img, i) => (
                <Box key={img ?? i} component="button" type="button" onClick={() => setImageIndex(i)}
                  aria-label={`Show image ${i + 1}`} aria-pressed={i === imageIndex}
                  sx={{ p: 0, width: 72, border: 2, borderColor: i === imageIndex ? palette.ink : 'transparent', borderRadius: 1, cursor: 'pointer', background: 'none' }}>
                  <ProductImage src={img} alt="" sx={{ borderRadius: 0.5 }} />
                </Box>
              ))}
            </Box>
          )}
        </Box>

        <Box>
          <Link component={RouterLink} to={`/products?brand=${product.brand.slug}`} sx={{ fontWeight: 700, color: 'text.secondary' }}>
            {product.brand.name}
          </Link>
          <Typography variant="h1" sx={{ mt: 0.5, fontSize: { xs: '2rem', md: '2.5rem' } }}>{product.name}</Typography>
          {product.reviewCount > 0 && (
            <Link href="#reviews" underline="hover" sx={{ display: 'inline-block', mt: 1, color: 'text.secondary' }}>
              <StarRating rating={product.rating} count={product.reviewCount} />
            </Link>
          )}
          <Box sx={{ my: 3 }}><PriceTag price={product.price} size="large" /></Box>

          {product.inStock ? (
            <Typography sx={{ color: product.stock <= 3 ? 'warning.main' : 'success.main', fontWeight: 600, mb: 2 }}>
              {product.stock <= 3 ? `Only ${product.stock} left` : 'In stock'}
            </Typography>
          ) : (
            <Typography sx={{ color: 'error.main', fontWeight: 600, mb: 2 }}>Sold out</Typography>
          )}

          {product.inStock && (
            <Box sx={{ display: 'flex', gap: 1.5, alignItems: 'center', flexWrap: 'wrap' }}>
              <TextField select label="Quantity" value={Math.min(quantity, Math.max(maxQty, 1))} onChange={(e) => setQuantity(Number(e.target.value))}
                disabled={maxQty === 0} sx={{ width: 110 }}>
                {Array.from({ length: Math.max(maxQty, 1) }, (_, i) => <MenuItem key={i + 1} value={i + 1}>{i + 1}</MenuItem>)}
              </TextField>
              <Button variant="contained" size="large" onClick={add} disabled={maxQty === 0} sx={{ flex: 1, minWidth: 200 }}>
                Add to bag
              </Button>
              <WishlistButton product={wishlistCard} variant="outlined" />
            </Box>
          )}
          {!product.inStock && (
            <Box sx={{ display: 'flex', alignItems: 'center', gap: 1.5 }}>
              <WishlistButton product={wishlistCard} variant="outlined" />
              <Typography variant="body2" sx={{ color: 'text.secondary' }}>Save it to find it again when it is back.</Typography>
            </Box>
          )}
          {product.inStock && maxQty === 0 && inBag > 0 && (
            <Typography variant="body2" sx={{ mt: 1, color: 'text.secondary' }}>
              You have the most you can order ({inBag}) in your bag.
            </Typography>
          )}

          {product.description && (
            <Box sx={{ mt: 4, pt: 3, borderTop: 1, borderColor: 'divider' }}>
              <Typography variant="h5" sx={{ mb: 1 }}>Details</Typography>
              <Typography sx={{ whiteSpace: 'pre-line', color: 'text.secondary', maxWidth: '68ch' }}>{product.description}</Typography>
            </Box>
          )}
        </Box>
      </Box>

      <ProductReviews productId={product.id} />

      <ProductShelf title="Customers also bought" products={alsoBought.products} />
      <ProductShelf title="You may also like"
        products={product.related.filter((r) => !alsoBought.products.some((b) => b.id === r.id))} />
      <ProductShelf title="Recently viewed" products={recent.products}
        action={<Button onClick={() => dispatch(clearRecentlyViewed())}>Clear</Button>} />

      <Snackbar
        open={added}
        autoHideDuration={4000}
        onClose={() => setAdded(false)}
        message="Added to your bag"
        action={<Button color="secondary" size="small" onClick={() => navigate('/bag')}>View bag</Button>}
      />
    </Container>
  );
}
