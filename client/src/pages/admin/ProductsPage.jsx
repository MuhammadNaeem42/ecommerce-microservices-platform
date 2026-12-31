import { useState } from 'react';
import { Link as RouterLink, useNavigate, useSearchParams } from 'react-router';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import InputAdornment from '@mui/material/InputAdornment';
import MenuItem from '@mui/material/MenuItem';
import Paper from '@mui/material/Paper';
import Table from '@mui/material/Table';
import TableBody from '@mui/material/TableBody';
import TableCell from '@mui/material/TableCell';
import TableContainer from '@mui/material/TableContainer';
import TableHead from '@mui/material/TableHead';
import TablePagination from '@mui/material/TablePagination';
import TableRow from '@mui/material/TableRow';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import Add from '@mui/icons-material/Add';
import SearchIcon from '@mui/icons-material/Search';
import Inventory2Outlined from '@mui/icons-material/Inventory2Outlined';
import { useGetAdminProductsQuery, useGetTaxonomyQuery } from '../../api/catalogApi';
import { errorMessage } from '../../api/api';
import { useGetAdminSellerQuery } from '../../api/sellerApi';
import EmptyState from '../../components/EmptyState';
import ProductImage from '../../components/ProductImage';
import { money, shortDate } from '../../utils/format';
import { PageHeader } from './common';
import { useDebounced } from './helpers';

const STATUS = { all: {}, active: { active: true }, hidden: { active: false }, low: { maxStock: 5 }, out: { maxStock: 0 } };

export default function ProductsPage() {
  const navigate = useNavigate();
  const [params, setParams] = useSearchParams();
  const [q, setQ] = useState(params.get('q') ?? '');
  const status = params.get('status') ?? 'all';
  // "store", "shops" or one shop's id
  const seller = params.get('seller') ?? '';
  const shopId = /^\d+$/.test(seller) ? seller : null;
  const { data: shop } = useGetAdminSellerQuery(shopId, { skip: !shopId });
  const page = Number(params.get('page') ?? 0);
  const size = Number(params.get('size') ?? 20);
  const query = useDebounced(q.trim());
  const { data, isLoading, isFetching, error } = useGetAdminProductsQuery({ q: query, ...STATUS[status], seller, page, size });
  const { data: categories = [] } = useGetTaxonomyQuery('categories');
  const { data: brands = [] } = useGetTaxonomyQuery('brands');
  const { data: departments = [] } = useGetTaxonomyQuery('departments');
  const setupMissing = !departments.length || !categories.length || !brands.length;

  const update = (changes) => {
    const next = new URLSearchParams(params);
    Object.entries(changes).forEach(([k, v]) => (v === undefined || v === '' ? next.delete(k) : next.set(k, String(v))));
    setParams(next, { replace: true });
  };
  const filtered = Boolean(query) || status !== 'all' || Boolean(seller);

  return (
    <>
      <PageHeader
        title="Products"
        description="Everything listed in the store. Hidden products stay in old orders but are not for sale."
        actions={<Button variant="contained" startIcon={<Add />} component={RouterLink} to="/admin/products/new" disabled={setupMissing}>Add product</Button>}
      />
      {setupMissing && (
        <Alert severity="info" sx={{ mb: 3 }} action={<Button color="inherit" component={RouterLink} to="/admin/catalog">Catalog setup</Button>}>
          Every product needs a department, a category and a brand. Create at least one of each first.
        </Alert>
      )}
      <Box sx={{ display: 'flex', gap: 2, mb: 2, flexWrap: 'wrap' }}>
        <TextField placeholder="Search by name, brand or category" value={q}
          onChange={(e) => { setQ(e.target.value); update({ q: e.target.value, page: undefined }); }}
          sx={{ flex: 1, minWidth: 240, maxWidth: 420 }}
          slotProps={{ input: { startAdornment: <InputAdornment position="start"><SearchIcon fontSize="small" /></InputAdornment> } }} />
        <TextField select label="Show" value={status} onChange={(e) => update({ status: e.target.value === 'all' ? undefined : e.target.value, page: undefined })} sx={{ width: 200 }}>
          <MenuItem value="all">All products</MenuItem>
          <MenuItem value="active">For sale</MenuItem>
          <MenuItem value="hidden">Hidden</MenuItem>
          <MenuItem value="low">5 or fewer in stock</MenuItem>
          <MenuItem value="out">Out of stock</MenuItem>
        </TextField>
        <TextField select label="Sold by" value={seller} onChange={(e) => update({ seller: e.target.value, page: undefined })} sx={{ width: 220 }}>
          <MenuItem value="">Anyone</MenuItem>
          <MenuItem value="store">The store</MenuItem>
          <MenuItem value="shops">Marketplace shops</MenuItem>
          {shopId && <MenuItem value={shopId}>{shop?.name ?? `Shop #${shopId}`}</MenuItem>}
        </TextField>
      </Box>
      {error && <Alert severity="error" sx={{ mb: 2 }}>{errorMessage(error)}</Alert>}
      {!isLoading && data?.total === 0 && !filtered ? (
        <EmptyState icon={<Inventory2Outlined />} title="No products yet"
          action={!setupMissing && <Button variant="contained" component={RouterLink} to="/admin/products/new">Add your first product</Button>}>
          Products you add here go on sale in the store as soon as you save them.
        </EmptyState>
      ) : (
        <Paper variant="outlined" sx={{ opacity: isFetching ? 0.7 : 1 }}>
          <TableContainer>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Product</TableCell>
                  <TableCell>Category</TableCell>
                  <TableCell align="right">Price</TableCell>
                  <TableCell align="right">In stock</TableCell>
                  <TableCell align="right">Sold</TableCell>
                  <TableCell>Status</TableCell>
                  <TableCell>Updated</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {data?.items.map((p) => (
                  <TableRow key={p.id} hover onClick={() => navigate(`/admin/products/${p.id}`)} sx={{ cursor: 'pointer' }}>
                    <TableCell>
                      <Box sx={{ display: 'flex', alignItems: 'center', gap: 1.5 }}>
                        <Box sx={{ width: 40, flexShrink: 0 }}><ProductImage src={p.imageUrl} alt="" sx={{ borderRadius: 0.5 }} /></Box>
                        <Box sx={{ minWidth: 0 }}>
                          <Typography component={RouterLink} to={`/admin/products/${p.id}`} onClick={(e) => e.stopPropagation()}
                            sx={{ fontWeight: 600, color: 'inherit', textDecoration: 'none', '&:hover': { textDecoration: 'underline' } }}>{p.name}</Typography>
                          <Typography variant="body2" sx={{ color: 'text.secondary' }}>{p.brand}{p.seller ? `, sold by ${p.seller}` : ''}</Typography>
                        </Box>
                      </Box>
                    </TableCell>
                    <TableCell>{p.department} / {p.category}</TableCell>
                    <TableCell align="right">{money(p.price)}</TableCell>
                    <TableCell align="right" sx={{ color: p.stock === 0 ? 'error.main' : p.stock <= 5 ? 'warning.main' : 'inherit', fontWeight: p.stock <= 5 ? 700 : 400 }}>
                      {p.stock}
                    </TableCell>
                    <TableCell align="right">{p.soldCount}</TableCell>
                    <TableCell>{p.active ? 'For sale' : <Typography component="span" variant="body2" sx={{ color: 'text.secondary' }}>Hidden</Typography>}</TableCell>
                    <TableCell>{shortDate(p.updatedAt)}</TableCell>
                  </TableRow>
                ))}
                {data?.items.length === 0 && (
                  <TableRow><TableCell colSpan={7} sx={{ py: 4, textAlign: 'center', color: 'text.secondary' }}>No products match.</TableCell></TableRow>
                )}
              </TableBody>
            </Table>
          </TableContainer>
          <TablePagination component="div" count={data?.total ?? 0} page={page} rowsPerPage={size} rowsPerPageOptions={[20, 50, 100]}
            onPageChange={(_e, p) => update({ page: p || undefined })}
            onRowsPerPageChange={(e) => update({ size: e.target.value, page: undefined })} />
        </Paper>
      )}
    </>
  );
}
