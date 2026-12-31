import { useEffect, useMemo, useState } from 'react';
import { Link as RouterLink, useNavigate, useParams, useSearchParams } from 'react-router';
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
import VerifiedOutlined from '@mui/icons-material/VerifiedOutlined';
import { useGetProductQuery } from '../api/catalogApi';
import { errorMessage } from '../api/api';
import { addToBag, bagKey, MAX_PER_PRODUCT, selectBagItems } from '../app/bagSlice';
import EmptyState from '../components/EmptyState';
import PriceTag from '../components/PriceTag';
import ProductImage from '../components/ProductImage';
import ProductReviews from '../components/ProductReviews';
import ProductShelf from '../components/ProductShelf';
import StarRating from '../components/StarRating';
import VariantPicker from '../components/VariantPicker';
import BackInStockForm from '../components/BackInStockForm';
import SizeGuideButton from '../components/SizeGuideButton';
import { findVariant } from '../utils/variants';
import WishlistButton from '../components/WishlistButton';
import { clearRecentlyViewed, productViewed } from '../app/recentlyViewedSlice';
import { useBoughtTogether, useRecentlyViewed } from '../hooks/useRecommendations';
import { palette } from '../theme';

export default function ProductPage() {
  const { id } = useParams();
  const navigate = useNavigate();
  const dispatch = useDispatch();
  const [searchParams] = useSearchParams();
  const { data: product, isLoading, error } = useGetProductQuery(id);
  const bagItems = useSelector(selectBagItems);
  const [imageIndex, setImageIndex] = useState(0);
  const [quantity, setQuantity] = useState(1);
  const [added, setAdded] = useState(false);
  const [choice, setChoice] = useState(null); // { productId, color, size } picked by the shopper
  const [pickError, setPickError] = useState('');
  const [askingFor, setAskingFor] = useState(null); // product whose sold-out size the shopper wants an email about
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

  // colour and size: the shopper's choice, else the one in the link (?variant=, from the bag), else the only option
  const variants = product.variants ?? [];
  const colors = [...new Set(variants.map((v) => v.color).filter(Boolean))];
  const sizes = [...new Set(variants.map((v) => v.size).filter(Boolean))];
  const fromLink = variants.find((v) => v.id === Number(searchParams.get('variant')) && v.inStock);
  const picked = choice?.productId === productId ? choice : fromLink ?? {};
  const color = picked.color ?? (colors.length === 1 ? colors[0] : null);
  const onlySize = sizes.length === 1 && findVariant(variants, color, sizes[0])?.inStock ? sizes[0] : null;
  const size = picked.size ?? onlySize;
  const variant = variants.length ? findVariant(variants, color, size) : null;
  const missing = [colors.length && !color && 'colour', sizes.length && !size && 'size'].filter(Boolean).join(' and ');
  const someSoldOut = variants.some((v) => v.stock === 0);
  const askingForSize = askingFor === productId;

  const choose = (next) => {
    // a size not sold in the newly chosen colour is cleared
    const keepSize = next.size && (!next.color || findVariant(variants, next.color, next.size)?.inStock);
    setChoice({ productId, color: next.color, size: keepSize ? next.size : null });
    setPickError('');
  };

  const stock = variant ? variant.stock : product.stock;
  const inBag = bagItems.find((i) => i.key === bagKey(product.id, variant?.id))?.quantity ?? 0;
  const maxQty = variants.length && !variant
    ? Math.min(MAX_PER_PRODUCT, Math.max(0, ...variants.map((v) => v.stock)))
    : Math.max(0, Math.min(MAX_PER_PRODUCT, stock) - inBag);
  // the shape the saved list holds (a product card)
  const wishlistCard = {
    id: product.id, name: product.name, price: product.price, imageUrl: product.images[0] ?? null, brand: product.brand.name,
    stock: product.stock, inStock: product.inStock, rating: product.rating, reviewCount: product.reviewCount,
  };
  const images = product.images.length ? product.images : [null];

  const add = () => {
    if (variants.length && !variant) {
      setPickError(`Choose a ${missing || 'size'} first.`);
      return;
    }
    dispatch(addToBag({ product: { ...product, imageUrl: product.images[0], brand: product.brand.name }, variant, quantity }));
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
          {product.seller && (
            <Typography sx={{ mt: 0.75, color: 'text.secondary' }}>
              Sold by <Link component={RouterLink} to={`/shops/${product.seller.slug}`} sx={{ fontWeight: 700 }}>{product.seller.name}</Link>
              {product.sellerVerified && (
                <VerifiedOutlined color="success" titleAccess="Verified seller" sx={{ fontSize: '1.1rem', verticalAlign: 'text-bottom', ml: 0.5 }} />
              )}
            </Typography>
          )}
          {product.reviewCount > 0 && (
            <Link href="#reviews" underline="hover" sx={{ display: 'inline-block', mt: 1, color: 'text.secondary' }}>
              <StarRating rating={product.rating} count={product.reviewCount} />
            </Link>
          )}
          <Box sx={{ my: 3 }}><PriceTag price={product.price} size="large" /></Box>

          {product.inStock && variants.length > 0 && (
            <VariantPicker variants={variants} color={color} size={size} onChange={choose} error={pickError}
              sizeAction={<SizeGuideButton guide={product.sizeGuide} category={product.category.name} />} />
          )}
          {(!product.inStock || !sizes.length) && product.sizeGuide && (
            <Box sx={{ mb: 1.5 }}><SizeGuideButton guide={product.sizeGuide} category={product.category.name} /></Box>
          )}
          {product.inStock && someSoldOut && (
            <Box sx={{ mb: 2 }}>
              {askingForSize ? <BackInStockForm key={product.id} product={product} variants={variants} /> : (
                <Button size="small" onClick={() => setAskingFor(productId)} sx={{ ml: -0.5 }}>
                  Sold out in your size? Email me when it's back
                </Button>
              )}
            </Box>
          )}

          {product.inStock ? (
            <Typography sx={{ color: stock <= 3 ? 'warning.main' : 'success.main', fontWeight: 600, mb: 2 }}>
              {variants.length && !variant ? 'In stock'
                : stock <= 3 ? `Only ${stock} left${variant ? ` in ${[variant.color, variant.size].filter(Boolean).join(', ')}` : ''}`
                  : 'In stock'}
            </Typography>
          ) : (
            <>
              <Typography sx={{ color: 'error.main', fontWeight: 600, mb: 2 }}>Sold out</Typography>
              <BackInStockForm key={product.id} product={product} variants={variants} />
            </>
          )}

          {product.inStock && (
            <Box sx={{ display: 'flex', gap: 1.5, alignItems: 'center', flexWrap: 'wrap' }}>
              <TextField select label="Quantity" value={Math.min(quantity, Math.max(maxQty, 1))} onChange={(e) => setQuantity(Number(e.target.value))}
                disabled={maxQty === 0} sx={{ width: 110 }}>
                {Array.from({ length: Math.max(maxQty, 1) }, (_, i) => <MenuItem key={i + 1} value={i + 1}>{i + 1}</MenuItem>)}
              </TextField>
              <Button variant="contained" size="large" onClick={add} disabled={maxQty === 0 && (!variants.length || !!variant)} sx={{ flex: 1, minWidth: 200 }}>
                Add to bag
              </Button>
              <WishlistButton product={wishlistCard} variant="outlined" />
            </Box>
          )}
          {!product.inStock && (
            <Box sx={{ display: 'flex', alignItems: 'center', gap: 1.5 }}>
              <WishlistButton product={wishlistCard} variant="outlined" />
              <Typography variant="body2" sx={{ color: 'text.secondary' }}>Or save it to your list.</Typography>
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

      <ProductReviews productId={product.id} openForm={searchParams.get('review') === '1'} />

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
