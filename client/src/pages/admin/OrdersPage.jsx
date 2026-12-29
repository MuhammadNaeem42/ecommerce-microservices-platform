import { useState } from 'react';
import { Link as RouterLink, useNavigate, useSearchParams } from 'react-router';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Checkbox from '@mui/material/Checkbox';
import FormControlLabel from '@mui/material/FormControlLabel';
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
import SearchIcon from '@mui/icons-material/Search';
import ReceiptLongOutlined from '@mui/icons-material/ReceiptLongOutlined';
import FileDownloadOutlined from '@mui/icons-material/FileDownloadOutlined';
import Button from '@mui/material/Button';
import { useGetAdminOrdersQuery } from '../../api/paymentApi';
import { useGetAdminSellerQuery } from '../../api/sellerApi';
import { errorMessage } from '../../api/api';
import EmptyState from '../../components/EmptyState';
import { FulfillmentChip, PaymentChip } from '../../components/StatusChip';
import { dateTime, FULFILLMENT_STATUSES, fulfillmentStatus, money, PAYMENT_STATUSES, paymentStatus } from '../../utils/format';
import { PageHeader } from './common';
import { useDebounced, useToast } from './helpers';
import ExportOrdersDialog from './ExportOrdersDialog';

export default function AdminOrdersPage() {
  const navigate = useNavigate();
  const [params, setParams] = useSearchParams();
  const [q, setQ] = useState(params.get('q') ?? '');
  const query = useDebounced(q.trim());
  const filters = {
    paymentStatus: params.get('paymentStatus') ?? '',
    fulfillmentStatus: params.get('fulfillmentStatus') ?? '',
    includeUnpaid: params.get('includeUnpaid') === 'true',
  };
  const seller = params.get('seller') ?? '';
  const shopId = /^\d+$/.test(seller) ? seller : null;
  const { data: shop } = useGetAdminSellerQuery(shopId, { skip: !shopId });
  const page = Number(params.get('page') ?? 0);
  const size = Number(params.get('size') ?? 25);
  const { data, isLoading, isFetching, error } = useGetAdminOrdersQuery({
    q: query, paymentStatus: filters.paymentStatus, fulfillmentStatus: filters.fulfillmentStatus,
    includeUnpaid: filters.includeUnpaid || undefined, seller: seller || undefined, page, size,
  });

  const update = (changes) => {
    const next = new URLSearchParams(params);
    Object.entries(changes).forEach(([k, v]) => (v === undefined || v === '' || v === false ? next.delete(k) : next.set(k, String(v))));
    if (!('page' in changes)) next.delete('page');
    setParams(next, { replace: true });
  };
  const filtered = Boolean(query || filters.paymentStatus || filters.fulfillmentStatus || filters.includeUnpaid || seller);
  const [exporting, setExporting] = useState(false);
  const [toast, showToast] = useToast();

  return (
    <>
      <PageHeader title="Orders" description="Paid and cash on delivery orders, newest first. Open one to ship it, record its cash, refund it or cancel it."
        actions={<Button variant="outlined" startIcon={<FileDownloadOutlined />} onClick={() => setExporting(true)}>Export</Button>} />
      {exporting && (
        <ExportOrdersDialog open onClose={() => setExporting(false)} filters={{ ...filters, q: query }}
          onDone={(message) => { setExporting(false); showToast(message); }} />
      )}
      {toast}
      <Box sx={{ display: 'flex', gap: 2, mb: 2, flexWrap: 'wrap', alignItems: 'center' }}>
        <TextField placeholder="Order number, name or email" value={q} onChange={(e) => { setQ(e.target.value); update({ q: e.target.value }); }}
          sx={{ flex: 1, minWidth: 220, maxWidth: 360 }}
          slotProps={{ input: { startAdornment: <InputAdornment position="start"><SearchIcon fontSize="small" /></InputAdornment> } }} />
        <TextField select label="Payment" value={filters.paymentStatus} onChange={(e) => update({ paymentStatus: e.target.value })} sx={{ width: 190 }}>
          <MenuItem value="">Any</MenuItem>
          {PAYMENT_STATUSES.map((s) => <MenuItem key={s} value={s}>{paymentStatus(s).label}</MenuItem>)}
        </TextField>
        <TextField select label="Fulfilment" value={filters.fulfillmentStatus} onChange={(e) => update({ fulfillmentStatus: e.target.value })} sx={{ width: 190 }}>
          <MenuItem value="">Any</MenuItem>
          {FULFILLMENT_STATUSES.map((s) => <MenuItem key={s} value={s}>{fulfillmentStatus(s).label}</MenuItem>)}
        </TextField>
        <TextField select label="Sold by" value={seller} onChange={(e) => update({ seller: e.target.value })} sx={{ width: 200 }}>
          <MenuItem value="">Anyone</MenuItem>
          <MenuItem value="store">The store</MenuItem>
          <MenuItem value="shops">Marketplace shops</MenuItem>
          {shopId && <MenuItem value={shopId}>{shop?.name ?? `Shop #${shopId}`}</MenuItem>}
        </TextField>
        <FormControlLabel control={<Checkbox checked={filters.includeUnpaid} onChange={(e) => update({ includeUnpaid: e.target.checked })} />}
          label="Include unpaid and failed checkouts" />
      </Box>
      {error && <Alert severity="error" sx={{ mb: 2 }}>{errorMessage(error)}</Alert>}
      {!isLoading && data?.total === 0 && !filtered ? (
        <EmptyState icon={<ReceiptLongOutlined />} title="No orders yet">
          Orders show up here the moment a customer checks out.
        </EmptyState>
      ) : (
        <Paper variant="outlined" sx={{ opacity: isFetching ? 0.7 : 1 }}>
          <TableContainer>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Order</TableCell>
                  <TableCell>Placed</TableCell>
                  <TableCell>Customer</TableCell>
                  <TableCell align="right">Items</TableCell>
                  <TableCell align="right">Total</TableCell>
                  <TableCell>Payment</TableCell>
                  <TableCell>Fulfilment</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {data?.items.map((o) => (
                  <TableRow key={o.orderId} hover sx={{ cursor: 'pointer' }} onClick={() => navigate(`/admin/orders/${o.orderId}`)}>
                    <TableCell>
                      <Typography component={RouterLink} to={`/admin/orders/${o.orderId}`} onClick={(e) => e.stopPropagation()}
                        sx={{ fontWeight: 700, color: 'inherit', textDecoration: 'none', '&:hover': { textDecoration: 'underline' } }}>#{o.orderId}</Typography>
                    </TableCell>
                    <TableCell sx={{ whiteSpace: 'nowrap' }}>{dateTime(o.createdAt)}</TableCell>
                    <TableCell>
                      <Typography variant="body2" sx={{ fontWeight: 600 }}>{o.customer}</Typography>
                      <Typography variant="body2" sx={{ color: 'text.secondary' }}>{o.email}</Typography>
                      {o.sellers?.length > 0 && (
                        <Typography variant="body2" sx={{ color: 'text.secondary' }}>From {o.sellers.join(', ')}</Typography>
                      )}
                    </TableCell>
                    <TableCell align="right">{o.itemCount}</TableCell>
                    <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                      {money(o.total)}
                      {Number(o.refunded) > 0 && <Typography variant="body2" sx={{ color: 'text.secondary' }}>−{money(o.refunded)}</Typography>}
                    </TableCell>
                    <TableCell>
                      <PaymentChip status={o.paymentStatus} />
                      {o.paymentMethod === 'CASH_ON_DELIVERY' && o.paymentStatus !== 'CASH_DUE' && (
                        <Typography variant="body2" sx={{ color: 'text.secondary', mt: 0.25 }}>Cash</Typography>
                      )}
                    </TableCell>
                    <TableCell><FulfillmentChip status={o.fulfillmentStatus} /></TableCell>
                  </TableRow>
                ))}
                {data?.items.length === 0 && (
                  <TableRow><TableCell colSpan={7} sx={{ py: 4, textAlign: 'center', color: 'text.secondary' }}>No orders match.</TableCell></TableRow>
                )}
              </TableBody>
            </Table>
          </TableContainer>
          <TablePagination component="div" count={data?.total ?? 0} page={page} rowsPerPage={size} rowsPerPageOptions={[25, 50, 100]}
            onPageChange={(_e, p) => update({ page: p || undefined })} onRowsPerPageChange={(e) => update({ size: e.target.value })} />
        </Paper>
      )}
    </>
  );
}
