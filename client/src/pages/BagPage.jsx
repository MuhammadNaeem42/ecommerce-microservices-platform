import { useEffect } from 'react';
import { Link as RouterLink } from 'react-router';
import { useDispatch, useSelector } from 'react-redux';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Container from '@mui/material/Container';
import IconButton from '@mui/material/IconButton';
import MenuItem from '@mui/material/MenuItem';
import Paper from '@mui/material/Paper';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import DeleteOutlined from '@mui/icons-material/DeleteOutlined';
import ShoppingBagOutlined from '@mui/icons-material/ShoppingBagOutlined';
import { useLookupProductsQuery } from '../api/catalogApi';
import {
  MAX_PER_PRODUCT, removeFromBag, selectBagItems, selectBagSubtotal, setQuantity, syncWithCatalog, variantLabel,
} from '../app/bagSlice';
import EmptyState from '../components/EmptyState';
import ProductImage from '../components/ProductImage';
import ProductShelf from '../components/ProductShelf';
import { useRecentlyViewed, useRecommended } from '../hooks/useRecommendations';
import { money } from '../utils/format';

function BagSuggestions({ ids }) {
  const recommended = useRecommended(ids, { exclude: ids, limit: 4 });
  return <ProductShelf title="You might also like" products={recommended.ready ? recommended.products : []} />;
}

function RecentlyViewedShelf() {
  const recent = useRecentlyViewed({ limit: 4 });
  return <ProductShelf title="Recently viewed" products={recent.products} />;
}

export default function BagPage() {
  const dispatch = useDispatch();
  const items = useSelector(selectBagItems);
  const subtotal = useSelector(selectBagSubtotal);
  const ids = [...new Set(items.map((i) => i.productId))];
  const { data: current, isFetching } = useLookupProductsQuery(ids, { skip: ids.length === 0, refetchOnMountOrArgChange: true });

  useEffect(() => {
    if (current) dispatch(syncWithCatalog(current));
  }, [current, dispatch]);

  if (items.length === 0) {
    return (
      <Container maxWidth="lg">
        <EmptyState icon={<ShoppingBagOutlined />} title="Your bag is empty"
          action={<Button variant="contained" size="large" component={RouterLink} to="/products">Browse products</Button>}>
          Items you add to your bag are saved on this device.
        </EmptyState>
        <RecentlyViewedShelf />
      </Container>
    );
  }

  const unavailable = items.some((i) => !i.available);

  return (
    <Container maxWidth="lg" sx={{ pt: { xs: 3, md: 5 } }}>
      <Typography variant="h1" sx={{ mb: 3, fontSize: { xs: '2rem', md: '2.5rem' } }}>Your bag</Typography>
      <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', md: '1fr 340px' }, gap: 4, alignItems: 'start' }}>
        <Box component="ul" sx={{ listStyle: 'none', p: 0, m: 0 }}>
          {items.map((item) => {
            const max = Math.max(1, Math.min(MAX_PER_PRODUCT, item.stock ?? MAX_PER_PRODUCT));
            const link = `/products/${item.productId}${item.variantId && !item.needsOption ? `?variant=${item.variantId}` : ''}`;
            const option = variantLabel(item);
            return (
              <Box component="li" key={item.key}
                sx={{ display: 'grid', gridTemplateColumns: '96px 1fr auto', gap: 2, py: 2.5, borderBottom: 1, borderColor: 'divider' }}>
                <Box component={RouterLink} to={link}>
                  <ProductImage src={item.imageUrl} alt={item.name} sx={{ borderRadius: 1, opacity: item.available ? 1 : 0.5 }} />
                </Box>
                <Box>
                  <Typography variant="body2" sx={{ color: 'text.secondary', fontWeight: 600 }}>{item.brand}</Typography>
                  <Typography component={RouterLink} to={link} sx={{ fontWeight: 600, color: 'inherit', textDecoration: 'none' }}>
                    {item.name}
                  </Typography>
                  {option && <Typography variant="body2" sx={{ color: 'text.secondary' }}>{option}</Typography>}
                  <Typography sx={{ mt: 0.5 }}>{money(item.price)}</Typography>
                  {item.available ? (
                    <TextField select label="Quantity" value={Math.min(item.quantity, max)} sx={{ width: 110, mt: 1.5 }}
                      onChange={(e) => dispatch(setQuantity({ key: item.key, quantity: Number(e.target.value) }))}>
                      {Array.from({ length: max }, (_, i) => <MenuItem key={i + 1} value={i + 1}>{i + 1}</MenuItem>)}
                    </TextField>
                  ) : item.needsOption ? (
                    <Typography variant="body2" sx={{ color: 'error.main', fontWeight: 600, mt: 1 }}>
                      {option ? `${option} is no longer sold.` : 'This now comes in different sizes or colours.'}{' '}
                      <Box component={RouterLink} to={link} sx={{ color: 'inherit' }}>Choose again</Box>, then remove this line.
                    </Typography>
                  ) : (
                    <Typography variant="body2" sx={{ color: 'error.main', fontWeight: 600, mt: 1 }}>
                      {option ? `Sold out in ${option}.` : 'No longer available.'} Remove it to check out.
                    </Typography>
                  )}
                </Box>
                <Box sx={{ textAlign: 'right' }}>
                  <Typography sx={{ fontWeight: 700 }}>{item.available ? money(item.price * item.quantity) : '—'}</Typography>
                  <IconButton aria-label={`Remove ${item.name}${option ? ` (${option})` : ''}`} onClick={() => dispatch(removeFromBag(item.key))} sx={{ mt: 1 }}>
                    <DeleteOutlined />
                  </IconButton>
                </Box>
              </Box>
            );
          })}
        </Box>

        <Paper variant="outlined" sx={{ p: 3, position: { md: 'sticky' }, top: { md: 140 } }}>
          <Typography variant="h3" sx={{ mb: 2 }}>Summary</Typography>
          <Box sx={{ display: 'flex', justifyContent: 'space-between', mb: 1 }}>
            <Typography>Subtotal</Typography>
            <Typography sx={{ fontWeight: 700 }}>{money(subtotal)}</Typography>
          </Box>
          <Typography variant="body2" sx={{ color: 'text.secondary', mb: 3 }}>Choose delivery at checkout.</Typography>
          {unavailable && <Alert severity="warning" sx={{ mb: 2 }}>Remove unavailable items to continue.</Alert>}
          <Button variant="contained" size="large" fullWidth component={RouterLink} to="/checkout" disabled={unavailable || isFetching}>
            Check out
          </Button>
        </Paper>
      </Box>
      <BagSuggestions ids={ids} />
    </Container>
  );
}
