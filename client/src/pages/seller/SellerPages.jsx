import { useState } from 'react';
import { Link as RouterLink, useNavigate, useOutletContext, useSearchParams } from 'react-router';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Chip from '@mui/material/Chip';
import IconButton from '@mui/material/IconButton';
import InputAdornment from '@mui/material/InputAdornment';
import Link from '@mui/material/Link';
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
import Tooltip from '@mui/material/Tooltip';
import Typography from '@mui/material/Typography';
import Add from '@mui/icons-material/Add';
import Inventory2Outlined from '@mui/icons-material/Inventory2Outlined';
import ContentCopy from '@mui/icons-material/ContentCopy';
import SearchIcon from '@mui/icons-material/Search';
import { errorMessage } from '../../api/api';
import {
  SHOP_STATUS, useGetSellerOrdersQuery, useGetSellerProductsQuery, useGetSellerSalesQuery, withReason,
  useGetSellerSummaryQuery, useUpdateMyShopMutation,
} from '../../api/sellerApi';
import EmptyState from '../../components/EmptyState';
import ProductImage from '../../components/ProductImage';
import { PackageChip } from '../../components/StatusChip';
import { STORE_NAME } from '../../config';
import { palette } from '../../theme';
import { money, shortDate } from '../../utils/format';
import { HolidaySettings, ShopPageSettings, VerificationSettings } from './ShopProfileSections';
import { PageHeader, StatTile } from '../admin/common';
import { useDebounced, useToast } from '../admin/helpers';
import ShopForm from './ShopForm';

const isOpen = (shop) => shop.status === 'APPROVED';

/** Shown on every page of a suspended shop's panel. */
function PausedNotice({ shop }) {
  if (isOpen(shop)) return null;
  return (
    <Alert severity="error" sx={{ mb: 3 }}>
      The store has paused your shop{withReason(shop.statusNote)} Shoppers can't see your products
      and you can't change them until it's reinstated. The ones on sale now come back then, as they were.
    </Alert>
  );
}

/** On the dashboard: the shop is on holiday, or still has to be verified. */
function ShopReminders({ shop }) {
  const status = shop.verification?.status ?? 'NONE';
  return (
    <>
      {shop.onHoliday && (
        <Alert severity="info" sx={{ mb: 3 }} action={<Button color="inherit" size="small" component={RouterLink} to="/seller/shop">Holiday mode</Button>}>
          Your shop is on holiday{shop.holidayBackOn ? ` until ${shortDate(`${shop.holidayBackOn}T12:00:00`)}` : ''}: shoppers can&apos;t see your products until you are back.
        </Alert>
      )}
      {isOpen(shop) && (status === 'NONE' || status === 'REJECTED') && (
        <Alert severity="warning" sx={{ mb: 3 }} action={<Button color="inherit" size="small" component={RouterLink} to="/seller/shop">Verify your shop</Button>}>
          {status === 'REJECTED'
            ? 'The store couldn\'t verify your shop yet. Check its note and send your documents again.'
            : 'Send your identity documents to get the Verified badge and be paid out.'}
        </Alert>
      )}
    </>
  );
}

function AddProductButton({ shop, children = 'Add product' }) {
  return (
    <Button variant="contained" startIcon={<Add />} component={RouterLink} to="/seller/products/new" disabled={!isOpen(shop)}>
      {children}
    </Button>
  );
}

// ---- dashboard ----

export function SellerHomePage() {
  const shop = useOutletContext();
  const { data: summary, error } = useGetSellerSummaryQuery(undefined, { pollingInterval: 60000 });
  const threshold = summary?.lowStockThreshold;
  const { data: low } = useGetSellerProductsQuery({ active: true, maxStock: threshold, size: 8 }, { skip: !summary?.lowStock });
  const { data: sales } = useGetSellerSalesQuery({ days: 30 }, { pollingInterval: 60000 });
  const counts = sales?.counts;
  const waiting = counts ? counts.newOrders + counts.accepted + counts.packed : 0;
  const { data: todo } = useGetSellerOrdersQuery({ show: 'OPEN', size: 5 }, { skip: !waiting });
  const status = SHOP_STATUS[shop.status];

  return (
    <>
      <PageHeader title="Dashboard"
        description={<>
          <Chip component="span" size="small" label={status.label} color={status.color} sx={{ mr: 1, verticalAlign: 'baseline' }} />
          {shop.name} on {STORE_NAME}{isOpen(shop) && shop.decidedAt ? `, open since ${shortDate(shop.decidedAt)}` : ''}.
        </>}
        actions={<AddProductButton shop={shop} />} />
      <PausedNotice shop={shop} />
      <ShopReminders shop={shop} />
      {/* just approved: the catalog hears of the shop within seconds */}
      {error && <Alert severity={error.status === 403 ? 'info' : 'error'} sx={{ mb: 3 }}>{errorMessage(error)}</Alert>}

      <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr 1fr', md: 'repeat(4, 1fr)' }, gap: 2, mb: 2 }}>
        <StatTile label="New orders" value={counts?.newOrders} note="Waiting for you to accept" component={RouterLink} to="/seller/orders" />
        <StatTile label="To send" value={counts ? counts.accepted + counts.packed : undefined} note="Accepted or packed" component={RouterLink} to="/seller/orders" />
        <StatTile label="Sales, last 30 days" value={counts ? money(sales.sales, sales.currency) : undefined}
          note={counts ? `${sales.orders} ${sales.orders === 1 ? 'order' : 'orders'}, ${sales.units} ${sales.units === 1 ? 'item' : 'items'}` : undefined} />
        <StatTile label="Customers" value={sales?.customers} note="Everyone who has bought from you" component={RouterLink} to="/seller/customers" />
      </Box>

      {waiting > 0 && (
        <Paper variant="outlined" sx={{ p: 3, mb: 3 }} component="section" aria-labelledby="todo-heading">
          <Box sx={{ display: 'flex', justifyContent: 'space-between', alignItems: 'baseline', gap: 2, mb: 1 }}>
            <Typography id="todo-heading" variant="h4" component="h2">Orders to send</Typography>
            {waiting > 5 && <Link component={RouterLink} to="/seller/orders">See all {waiting}</Link>}
          </Box>
          <Table size="small">
            <TableBody>
              {todo?.items.map((o) => (
                <TableRow key={o.id}>
                  <TableCell sx={{ pl: 0 }}>
                    <Link component={RouterLink} to={`/seller/orders/${o.id}`} sx={{ fontWeight: 600 }}>#{o.reference}</Link>
                    <Typography variant="body2" component="span" sx={{ color: 'text.secondary' }}> for {o.customer}, {o.city}</Typography>
                  </TableCell>
                  <TableCell sx={{ whiteSpace: 'nowrap' }}>{shortDate(o.placedAt)}</TableCell>
                  <TableCell align="right" sx={{ pr: 0 }}><PackageChip status={o.status} /></TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Paper>
      )}

      <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr 1fr', md: 'repeat(4, 1fr)' }, gap: 2, mb: 3 }}>
        <StatTile label="For sale" value={summary?.forSale} note="Shoppers can buy these" component={RouterLink} to="/seller/products?status=active" />
        <StatTile label="Hidden" value={summary?.hidden} note="Only you can see these" component={RouterLink} to="/seller/products?status=hidden" />
        <StatTile label="Sold out" value={summary?.outOfStock} note="For sale, none left" component={RouterLink} to="/seller/products?status=out" />
        <StatTile label="Units sold" value={summary?.unitsSold} note="Across all your products" />
      </Box>

      {summary?.products === 0 ? (
        <Paper variant="outlined" sx={{ p: 3 }} component="section" aria-labelledby="start-heading">
          <Typography id="start-heading" variant="h3" component="h2" sx={{ mb: 2 }}>Get your shop going</Typography>
          <Box component="ol" sx={{ m: 0, pl: 2.5, display: 'grid', gap: 1.5 }}>
            <li>
              <Typography sx={{ fontWeight: 700 }}>Add your first product</Typography>
              <Typography variant="body2" sx={{ color: 'text.secondary', mb: 1 }}>Photos, price, sizes and stock. It goes on sale as soon as you save it.</Typography>
              <AddProductButton shop={shop}>Add a product</AddProductButton>
            </li>
            <li>
              <Typography sx={{ fontWeight: 700 }}>Tell shoppers who you are</Typography>
              <Typography variant="body2" sx={{ color: 'text.secondary' }}>
                A few lines about your shop in <Link component={RouterLink} to="/seller/shop">Shop settings</Link> appear on your shop page.
              </Typography>
            </li>
            <li>
              <Typography sx={{ fontWeight: 700 }}>Share your shop page</Typography>
              <Typography variant="body2" sx={{ color: 'text.secondary' }}>
                Everything you sell, in one place: <Link component={RouterLink} to={`/shops/${shop.slug}`}>/shops/{shop.slug}</Link>
              </Typography>
            </li>
          </Box>
        </Paper>
      ) : (
        <Paper variant="outlined" sx={{ p: 3 }} component="section" aria-labelledby="low-heading">
          <Box sx={{ display: 'flex', justifyContent: 'space-between', alignItems: 'baseline', gap: 2, mb: 1 }}>
            <Typography id="low-heading" variant="h4" component="h2">Running low</Typography>
            {summary?.lowStock > 0 && <Link component={RouterLink} to="/seller/products?status=low">See all {summary.lowStock}</Link>}
          </Box>
          {!summary?.lowStock ? (
            <Typography sx={{ color: 'text.secondary' }}>
              {summary ? `Nothing on sale is down to ${threshold} or fewer.` : 'Loading…'}
            </Typography>
          ) : (
            <Table size="small">
              <TableBody>
                {low?.items.map((p) => (
                  <TableRow key={p.id}>
                    <TableCell sx={{ pl: 0 }}><Link component={RouterLink} to={`/seller/products/${p.id}`} sx={{ fontWeight: 600 }}>{p.name}</Link></TableCell>
                    <TableCell align="right" sx={{ pr: 0, color: p.stock === 0 ? 'error.main' : 'warning.main', fontWeight: 700, whiteSpace: 'nowrap' }}>
                      {p.stock === 0 ? 'Sold out' : `${p.stock} left`}
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          )}
        </Paper>
      )}
    </>
  );
}

// ---- products ----

const STATUS = {
  all: { label: 'All products' },
  active: { label: 'For sale', params: { active: true } },
  hidden: { label: 'Hidden', params: { active: false } },
  low: { label: 'Running low', params: { active: true } },
  out: { label: 'Sold out', params: { active: true, maxStock: 0 } },
};

export function SellerProductsPage() {
  const shop = useOutletContext();
  const navigate = useNavigate();
  const [params, setParams] = useSearchParams();
  const [q, setQ] = useState(params.get('q') ?? '');
  const query = useDebounced(q.trim());
  const status = STATUS[params.get('status')] ? params.get('status') : 'all';
  const page = Number(params.get('page') ?? 0);
  const size = Number(params.get('size') ?? 20);
  const { data: summary } = useGetSellerSummaryQuery();
  const filter = status === 'low' ? { ...STATUS.low.params, maxStock: summary?.lowStockThreshold ?? 5 } : STATUS[status].params;
  const { data, isLoading, isFetching, error } = useGetSellerProductsQuery({ q: query, ...filter, page, size });
  const update = (changes) => {
    const next = new URLSearchParams(params);
    Object.entries(changes).forEach(([k, v]) => (v === undefined || v === '' ? next.delete(k) : next.set(k, String(v))));
    setParams(next, { replace: true });
  };
  const filtered = Boolean(query) || status !== 'all';

  return (
    <>
      <PageHeader title="Products" description="Everything your shop lists. Hidden products are kept but not for sale."
        actions={<AddProductButton shop={shop} />} />
      <PausedNotice shop={shop} />
      {error && <Alert severity={error.status === 403 ? 'info' : 'error'} sx={{ mb: 3 }}>{errorMessage(error)}</Alert>}
      {!error && !isLoading && data?.total === 0 && !filtered ? (
        <EmptyState icon={<Inventory2Outlined />} title="No products yet"
          action={isOpen(shop) && <Button variant="contained" component={RouterLink} to="/seller/products/new">Add your first product</Button>}>
          Products you add go on sale under your shop's name as soon as you save them.
        </EmptyState>
      ) : !error && (
        <>
          <Box sx={{ display: 'flex', gap: 2, mb: 2, flexWrap: 'wrap' }}>
            <TextField placeholder="Search your products" value={q}
              onChange={(e) => { setQ(e.target.value); update({ q: e.target.value, page: undefined }); }} sx={{ flex: 1, minWidth: 240, maxWidth: 420 }}
              slotProps={{ input: { startAdornment: <InputAdornment position="start"><SearchIcon fontSize="small" /></InputAdornment> } }} />
            <TextField select label="Show" value={status} onChange={(e) => update({ status: e.target.value === 'all' ? undefined : e.target.value, page: undefined })} sx={{ width: 200 }}>
              {Object.entries(STATUS).map(([key, s]) => <MenuItem key={key} value={key}>{s.label}</MenuItem>)}
            </TextField>
          </Box>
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
                    <TableRow key={p.id} hover onClick={() => navigate(`/seller/products/${p.id}`)} sx={{ cursor: 'pointer' }}>
                      <TableCell>
                        <Box sx={{ display: 'flex', alignItems: 'center', gap: 1.5 }}>
                          <Box sx={{ width: 40, flexShrink: 0 }}><ProductImage src={p.imageUrl} alt="" sx={{ borderRadius: 0.5 }} /></Box>
                          <Box sx={{ minWidth: 0 }}>
                            <Typography component={RouterLink} to={`/seller/products/${p.id}`} onClick={(e) => e.stopPropagation()}
                              sx={{ fontWeight: 600, color: 'inherit', textDecoration: 'none', '&:hover': { textDecoration: 'underline' } }}>{p.name}</Typography>
                            <Typography variant="body2" sx={{ color: 'text.secondary' }}>{p.brand}</Typography>
                          </Box>
                        </Box>
                      </TableCell>
                      <TableCell>{p.department} / {p.category}</TableCell>
                      <TableCell align="right">{money(p.price)}</TableCell>
                      <TableCell align="right" sx={{ color: p.stock === 0 ? 'error.main' : 'inherit', fontWeight: p.stock === 0 ? 700 : 400 }}>{p.stock}</TableCell>
                      <TableCell align="right">{p.soldCount}</TableCell>
                      <TableCell>{p.active ? 'For sale' : <Typography component="span" variant="body2" sx={{ color: 'text.secondary' }}>Hidden</Typography>}</TableCell>
                      <TableCell sx={{ whiteSpace: 'nowrap' }}>{shortDate(p.updatedAt)}</TableCell>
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
        </>
      )}
    </>
  );
}

// ---- shop settings ----

export function SellerShopPage() {
  const shop = useOutletContext();
  const [update, { isLoading, error }] = useUpdateMyShopMutation();
  const [toast, showToast] = useToast();
  const [copied, setCopied] = useState(false);
  const address = `${window.location.origin}/shops/${shop.slug}`;
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(address);
      setCopied(true);
    } catch {
      setCopied(false);
    }
  };
  const status = SHOP_STATUS[shop.status];

  return (
    <>
      <PageHeader title="Shop settings" description="How your shop appears to shoppers, and how the store reaches you." />
      <PausedNotice shop={shop} />
      <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', lg: '1fr 340px' }, gap: 3, alignItems: 'start' }}>
        <Box sx={{ display: 'grid', gap: 3, minWidth: 0 }}>
          <Paper variant="outlined" sx={{ p: 3 }}>
            <ShopForm key={shop.name + shop.description + shop.contactEmail} initial={shop} submitLabel="Save changes" busyLabel="Saving…"
              busy={isLoading} error={error}
              onSubmit={async (body) => { if (!(await update(body)).error) showToast('Shop settings saved'); }} />
          </Paper>
          <ShopPageSettings key={`page-${shop.logoUrl}-${shop.bannerUrl}-${shop.shippingPolicy}-${shop.returnPolicy}`} shop={shop} onSaved={showToast} />
          <HolidaySettings key={`holiday-${shop.onHoliday}-${shop.holidayBackOn}-${shop.holidayMessage}`} shop={shop} onSaved={showToast} />
          <VerificationSettings shop={shop} onSaved={showToast} />
        </Box>
        <Box sx={{ display: 'grid', gap: 3 }}>
          <Paper variant="outlined" sx={{ p: 3 }}>
            <Typography variant="h4" component="h2" sx={{ mb: 1 }}>Shop page</Typography>
            <Box sx={{ display: 'flex', alignItems: 'center', gap: 0.5, borderBottom: `2px dashed ${palette.stitch}`, pb: 1 }}>
              <Typography sx={{ fontWeight: 600, overflowWrap: 'anywhere', flex: 1 }}>{address}</Typography>
              <Tooltip title={copied ? 'Copied' : 'Copy the address'}>
                <IconButton size="small" onClick={copy} aria-label="Copy the shop page address"><ContentCopy fontSize="small" /></IconButton>
              </Tooltip>
            </Box>
            <Typography variant="body2" sx={{ color: 'text.secondary', mt: 1 }}>The address stays the same if you rename the shop.</Typography>
            {isOpen(shop) && <Button component={RouterLink} to={`/shops/${shop.slug}`} sx={{ mt: 1, ml: -1 }}>Open your shop page</Button>}
          </Paper>
          <Paper variant="outlined" sx={{ p: 3 }}>
            <Typography variant="h4" component="h2" sx={{ mb: 1 }}>Status</Typography>
            <Chip size="small" label={status.label} color={status.color} />
            <Typography variant="body2" sx={{ color: 'text.secondary', mt: 1 }}>
              Applied {shortDate(shop.createdAt)}{shop.decidedAt ? `, decided ${shortDate(shop.decidedAt)}` : ''}.
            </Typography>
          </Paper>
        </Box>
      </Box>
      {toast}
    </>
  );
}
