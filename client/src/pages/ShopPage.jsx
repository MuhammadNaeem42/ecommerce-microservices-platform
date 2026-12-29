import { Link as RouterLink, useParams, useSearchParams } from 'react-router';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Container from '@mui/material/Container';
import MenuItem from '@mui/material/MenuItem';
import Pagination from '@mui/material/Pagination';
import Skeleton from '@mui/material/Skeleton';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import StorefrontOutlined from '@mui/icons-material/StorefrontOutlined';
import { errorMessage } from '../api/api';
import { useGetFiltersQuery, useGetProductsQuery } from '../api/catalogApi';
import { useGetShopQuery } from '../api/sellerApi';
import EmptyState from '../components/EmptyState';
import ProductGrid from '../components/ProductGrid';
import { STORE_NAME } from '../config';
import { palette } from '../theme';

const PAGE_SIZE = 24;
const since = (value) => new Intl.DateTimeFormat('en-US', { month: 'long', year: 'numeric' }).format(new Date(value));

/** A marketplace shop's page: who they are and what they have on sale. */
export default function ShopPage() {
  const { slug } = useParams();
  const [params, setParams] = useSearchParams();
  const sort = params.get('sort') ?? 'newest';
  const page = Math.max(1, Number(params.get('page') ?? 1) || 1);
  const shop = useGetShopQuery(slug);
  const products = useGetProductsQuery({ seller: slug, sort, page: page - 1, size: PAGE_SIZE }, { skip: !shop.data });
  const filters = useGetFiltersQuery({ seller: slug }, { skip: !shop.data });
  const update = (changes) => {
    const next = new URLSearchParams(params);
    Object.entries(changes).forEach(([k, v]) => (v ? next.set(k, v) : next.delete(k)));
    if (!('page' in changes)) next.delete('page');
    setParams(next, { replace: true });
  };

  if (shop.isLoading) return <Container maxWidth="xl" sx={{ pt: 5 }}><Skeleton variant="rectangular" height={160} /></Container>;
  if (shop.error) {
    return (
      <Container maxWidth="md" sx={{ pt: 6 }}>
        {shop.error.status === 404 ? (
          <EmptyState icon={<StorefrontOutlined />} title="This shop isn't open"
            action={<Button variant="contained" component={RouterLink} to="/products">Browse all products</Button>}>
            It may have closed, or the link may be wrong.
          </EmptyState>
        ) : <Alert severity="error">{errorMessage(shop.error)}</Alert>}
      </Container>
    );
  }

  const s = shop.data;
  const total = products.data?.total ?? 0;
  const pages = Math.ceil(total / PAGE_SIZE);
  return (
    <Container maxWidth="xl" sx={{ pt: { xs: 3, md: 5 } }}>
      <Box component="header" sx={{ pb: 3, mb: 4, borderBottom: `2px dashed ${palette.stitch}`, display: 'flex', flexWrap: 'wrap', alignItems: 'flex-end', gap: 3 }}>
        <Box sx={{ flex: 1, minWidth: 260 }}>
          <Typography variant="h1" sx={{ fontSize: { xs: '2.25rem', md: '3rem' }, lineHeight: 1.05 }}>{s.name}</Typography>
          {s.description && (
            <Typography sx={{ mt: 1.5, maxWidth: '65ch', whiteSpace: 'pre-line', fontSize: '1.05rem' }}>{s.description}</Typography>
          )}
          <Typography variant="body2" sx={{ mt: 1.5, color: 'text.secondary' }}>
            Selling on {STORE_NAME} since {since(s.since)}.
            {products.data ? ` ${total} ${total === 1 ? 'product' : 'products'} on sale.` : ''}
          </Typography>
        </Box>
        {total > 1 && (
          <TextField select label="Sort by" value={sort} onChange={(e) => update({ sort: e.target.value === 'newest' ? '' : e.target.value })} sx={{ width: 220 }}>
            {(filters.data?.sorts ?? [{ id: 'newest', label: 'Newest' }]).map((o) => <MenuItem key={o.id} value={o.id}>{o.label}</MenuItem>)}
          </TextField>
        )}
      </Box>
      {products.error && <Alert severity="error">{errorMessage(products.error)}</Alert>}
      {!products.error && !products.isLoading && total === 0 ? (
        <EmptyState icon={<StorefrontOutlined />} title="Nothing on sale right now">
          {s.name} has no products in the store at the moment. Check back soon.
        </EmptyState>
      ) : (
        <Box sx={{ opacity: products.isFetching ? 0.6 : 1, transition: 'opacity 150ms' }}>
          <ProductGrid products={products.data?.items ?? []} loading={products.isLoading} columns={{ xs: 2, sm: 3, lg: 4, xl: 5 }} />
        </Box>
      )}
      {pages > 1 && (
        <Pagination count={pages} page={page} sx={{ mt: 5, display: 'flex', justifyContent: 'center' }}
          onChange={(_e, p) => { update({ page: p > 1 ? String(p) : '' }); window.scrollTo({ top: 0 }); }} />
      )}
    </Container>
  );
}
