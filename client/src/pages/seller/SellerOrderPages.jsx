import { useState } from 'react';
import { Link as RouterLink, useNavigate, useParams, useSearchParams } from 'react-router';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogContentText from '@mui/material/DialogContentText';
import DialogTitle from '@mui/material/DialogTitle';
import InputAdornment from '@mui/material/InputAdornment';
import Link from '@mui/material/Link';
import Paper from '@mui/material/Paper';
import Skeleton from '@mui/material/Skeleton';
import Step from '@mui/material/Step';
import StepLabel from '@mui/material/StepLabel';
import Stepper from '@mui/material/Stepper';
import Tab from '@mui/material/Tab';
import Table from '@mui/material/Table';
import TableBody from '@mui/material/TableBody';
import TableCell from '@mui/material/TableCell';
import TableContainer from '@mui/material/TableContainer';
import TableHead from '@mui/material/TableHead';
import TablePagination from '@mui/material/TablePagination';
import TableRow from '@mui/material/TableRow';
import Tabs from '@mui/material/Tabs';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import LocalShippingOutlined from '@mui/icons-material/LocalShippingOutlined';
import PeopleOutlined from '@mui/icons-material/PeopleOutlined';
import PrintOutlined from '@mui/icons-material/PrintOutlined';
import SearchIcon from '@mui/icons-material/Search';
import { errorMessage, fieldErrors } from '../../api/api';
import {
  useGetSellerCustomersQuery, useGetSellerOrderCountsQuery, useGetSellerOrderQuery, useGetSellerOrdersQuery,
  useSellerOrderActionMutation,
} from '../../api/sellerApi';
import EmptyState from '../../components/EmptyState';
import ProductImage from '../../components/ProductImage';
import { PackageChip } from '../../components/StatusChip';
import { dateTime, money, shortDate } from '../../utils/format';
import { PageHeader } from '../admin/common';
import { useDebounced, useToast } from '../admin/helpers';

/** The list's tabs: what needs doing first. */
const TABS = [
  { show: 'OPEN', label: 'To do', count: (c) => c.newOrders + c.accepted + c.packed },
  { show: 'SHIPPED', label: 'Shipped', count: (c) => c.shipped },
  { show: 'DELIVERED', label: 'Delivered', count: (c) => c.delivered },
  { show: 'CLOSED', label: 'Rejected or cancelled', count: (c) => c.closed },
  { show: 'ALL', label: 'All' },
];

const paymentLabel = (method) => (method === 'CASH_ON_DELIVERY' ? 'Cash on delivery' : 'Card');

/** "16-2", with the package's place in the customer's order when it has others. */
function Reference({ order }) {
  return (
    <>
      <Typography component="span" sx={{ fontWeight: 700 }}>#{order.reference}</Typography>
      {order.packageCount > 1 && (
        <Typography variant="body2" sx={{ color: 'text.secondary' }}>Package {order.packageNumber} of {order.packageCount}</Typography>
      )}
    </>
  );
}

// ---- the list ----

export function SellerOrdersPage() {
  const navigate = useNavigate();
  const [params, setParams] = useSearchParams();
  const [q, setQ] = useState(params.get('q') ?? '');
  const query = useDebounced(q.trim());
  const show = TABS.some((t) => t.show === params.get('show')) ? params.get('show') : 'OPEN';
  const page = Number(params.get('page') ?? 0);
  const size = Number(params.get('size') ?? 20);
  const { data: counts } = useGetSellerOrderCountsQuery(undefined, { pollingInterval: 60000 });
  const { data, isLoading, isFetching, error } = useGetSellerOrdersQuery({ show, q: query, page, size }, { pollingInterval: 60000 });
  const update = (changes) => {
    const next = new URLSearchParams(params);
    Object.entries(changes).forEach(([k, v]) => (v === undefined || v === '' ? next.delete(k) : next.set(k, String(v))));
    setParams(next, { replace: true });
  };
  const none = counts && Object.values(counts).every((n) => n === 0);

  return (
    <>
      <PageHeader title="Orders"
        description="Your part of each order: accept it, pack it, send it with its tracking number. Waiting orders are listed oldest first." />
      {error && <Alert severity={error.status === 403 ? 'info' : 'error'} sx={{ mb: 3 }}>{errorMessage(error)}</Alert>}
      {!error && none ? (
        <EmptyState icon={<LocalShippingOutlined />} title="No orders yet">
          When a shopper buys your products, the order shows up here and we email you. You send your items yourself,
          with your own courier.
        </EmptyState>
      ) : !error && (
        <>
          <Tabs value={show} onChange={(_e, value) => update({ show: value === 'OPEN' ? undefined : value, page: undefined })}
            variant="scrollable" allowScrollButtonsMobile sx={{ mb: 2, borderBottom: 1, borderColor: 'divider' }}>
            {TABS.map((t) => (
              <Tab key={t.show} value={t.show}
                label={t.count && counts ? `${t.label} (${t.count(counts)})` : t.label} />
            ))}
          </Tabs>
          <TextField placeholder="Order number or customer" value={q} sx={{ mb: 2, width: '100%', maxWidth: 420 }}
            onChange={(e) => { setQ(e.target.value); update({ q: e.target.value, page: undefined }); }}
            slotProps={{ input: { startAdornment: <InputAdornment position="start"><SearchIcon fontSize="small" /></InputAdornment> } }} />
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
                    <TableCell>Status</TableCell>
                  </TableRow>
                </TableHead>
                <TableBody>
                  {isLoading && <TableRow><TableCell colSpan={7}><Skeleton height={32} /></TableCell></TableRow>}
                  {data?.items.map((o) => (
                    <TableRow key={o.id} hover onClick={() => navigate(`/seller/orders/${o.id}`)} sx={{ cursor: 'pointer' }}>
                      <TableCell>
                        <Link component={RouterLink} to={`/seller/orders/${o.id}`} onClick={(e) => e.stopPropagation()}
                          sx={{ color: 'inherit' }}><Reference order={o} /></Link>
                      </TableCell>
                      <TableCell sx={{ whiteSpace: 'nowrap' }}>{dateTime(o.placedAt)}</TableCell>
                      <TableCell>
                        <Typography variant="body2" sx={{ fontWeight: 600 }}>{o.customer}</Typography>
                        <Typography variant="body2" sx={{ color: 'text.secondary' }}>{[o.city, o.stateCode].filter(Boolean).join(', ')}</Typography>
                      </TableCell>
                      <TableCell align="right">{o.itemCount}</TableCell>
                      <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>{money(o.total)}</TableCell>
                      <TableCell>{paymentLabel(o.paymentMethod)}</TableCell>
                      <TableCell><PackageChip status={o.status} /></TableCell>
                    </TableRow>
                  ))}
                  {data?.items.length === 0 && (
                    <TableRow>
                      <TableCell colSpan={7} sx={{ py: 4, textAlign: 'center', color: 'text.secondary' }}>
                        {query ? 'No orders match.' : show === 'OPEN' ? 'Nothing to do: every order has been sent.' : 'None here.'}
                      </TableCell>
                    </TableRow>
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

// ---- one order ----

const STEPS = [
  { status: 'NEW', label: 'Ordered', at: 'placedAt' },
  { status: 'ACCEPTED', label: 'Accepted', at: 'acceptedAt' },
  { status: 'PACKED', label: 'Packed', at: 'packedAt' },
  { status: 'SHIPPED', label: 'Shipped', at: 'shippedAt' },
  { status: 'DELIVERED', label: 'Delivered', at: 'deliveredAt' },
];

function ShipDialog({ order, onClose, onDone }) {
  const [act, { error, isLoading }] = useSellerOrderActionMutation();
  const [carrier, setCarrier] = useState(order.carrier ?? '');
  const [trackingNumber, setTrackingNumber] = useState(order.trackingNumber ?? '');
  const [touched, setTouched] = useState(false);
  const server = fieldErrors(error);
  const editing = order.status === 'SHIPPED';
  const submit = async (e) => {
    e.preventDefault();
    setTouched(true);
    if (!carrier.trim()) return;
    const result = await act({ id: order.id, action: 'ship', body: { carrier: carrier.trim(), trackingNumber: trackingNumber.trim() || null } });
    if (!result.error) onDone(editing ? 'Tracking updated' : `Order #${order.reference} shipped`);
  };
  return (
    <Dialog open onClose={isLoading ? undefined : onClose} maxWidth="xs" fullWidth>
      <Box component="form" noValidate onSubmit={submit}>
        <DialogTitle>{editing ? 'Change the tracking details' : `Ship order #${order.reference}`}</DialogTitle>
        <DialogContent sx={{ display: 'grid', gap: 2 }}>
          <DialogContentText>The customer sees the courier and tracking number with their order{editing ? '.' : ', and gets an email that it is on its way.'}</DialogContentText>
          <TextField label="Courier" value={carrier} onChange={(e) => setCarrier(e.target.value)} required autoFocus
            placeholder="TCS, Leopards, UPS…" slotProps={{ htmlInput: { maxLength: 100 } }}
            error={(touched && !carrier.trim()) || Boolean(server.carrier)}
            helperText={(touched && !carrier.trim() ? 'Enter the courier.' : server.carrier) ?? ' '} />
          <TextField label="Tracking number (optional)" value={trackingNumber} onChange={(e) => setTrackingNumber(e.target.value)}
            slotProps={{ htmlInput: { maxLength: 100 } }} error={Boolean(server.trackingNumber)} helperText={server.trackingNumber ?? ' '} />
          {error && !server.carrier && <Alert severity="error">{errorMessage(error)}</Alert>}
        </DialogContent>
        <DialogActions sx={{ px: 3, pb: 2 }}>
          <Button onClick={onClose} disabled={isLoading}>Cancel</Button>
          <Button type="submit" variant="contained" disabled={isLoading}>{isLoading ? 'Saving…' : editing ? 'Save' : 'Mark shipped'}</Button>
        </DialogActions>
      </Box>
    </Dialog>
  );
}

function RejectDialog({ order, onClose, onDone }) {
  const [act, { error, isLoading }] = useSellerOrderActionMutation();
  const [reason, setReason] = useState('');
  const [touched, setTouched] = useState(false);
  const invalid = reason.trim().length < 3;
  const cash = order.paymentMethod === 'CASH_ON_DELIVERY';
  const submit = async () => {
    setTouched(true);
    if (invalid) return;
    const result = await act({ id: order.id, action: 'reject', body: { reason: reason.trim() } });
    if (!result.error) onDone(`Order #${order.reference} rejected`);
  };
  return (
    <Dialog open onClose={isLoading ? undefined : onClose} maxWidth="xs" fullWidth>
      <DialogTitle>Reject order #{order.reference}?</DialogTitle>
      <DialogContent sx={{ display: 'grid', gap: 2 }}>
        <DialogContentText>
          Do this only if you can't send it. The customer {cash ? "won't pay for these items" : 'is refunded for these items straight away'},
          {' '}they're emailed your reason, and the items go back into your stock.
        </DialogContentText>
        <TextField label="Reason for the customer" value={reason} onChange={(e) => setReason(e.target.value)} onBlur={() => setTouched(true)}
          multiline minRows={2} required slotProps={{ htmlInput: { maxLength: 500 } }} placeholder="Sold out in this size"
          error={touched && invalid} helperText={touched && invalid ? 'Tell the customer why it can\'t be sent.' : ' '} />
        {error && <Alert severity="error">{errorMessage(error)}</Alert>}
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose} disabled={isLoading}>Keep it</Button>
        <Button variant="contained" color="error" onClick={submit} disabled={isLoading}>{isLoading ? 'Rejecting…' : 'Reject order'}</Button>
      </DialogActions>
    </Dialog>
  );
}

/** The next step's button, and the others that make sense where the order is. */
function Actions({ order, onDialog, onDone }) {
  const [act, { error, isLoading }] = useSellerOrderActionMutation();
  const go = async (action, message) => {
    const result = await act({ id: order.id, action });
    if (!result.error) onDone(message);
  };
  const label = <Button variant="outlined" startIcon={<PrintOutlined />} component={RouterLink} to={`/seller/orders/${order.id}/label`}>Print label</Button>;
  const reject = <Button color="error" onClick={() => onDialog('reject')} disabled={isLoading}>Reject</Button>;
  return (
    <>
      {order.status === 'NEW' && <>
        <Button variant="contained" onClick={() => go('accept', `Order #${order.reference} accepted`)} disabled={isLoading}>Accept order</Button>
        {reject}
      </>}
      {order.status === 'ACCEPTED' && <>
        <Button variant="contained" onClick={() => go('pack', `Order #${order.reference} packed`)} disabled={isLoading}>Mark packed</Button>
        {label}{reject}
      </>}
      {order.status === 'PACKED' && <>
        <Button variant="contained" onClick={() => onDialog('ship')}>Ship</Button>
        {label}{reject}
      </>}
      {order.status === 'SHIPPED' && <>
        <Button variant="contained" onClick={() => go('deliver', `Order #${order.reference} delivered`)} disabled={isLoading}>Mark delivered</Button>
        <Button variant="outlined" onClick={() => onDialog('ship')}>Change tracking</Button>
        {label}
      </>}
      {order.status === 'DELIVERED' && label}
      {error && <Alert severity="error" sx={{ flexBasis: '100%' }}>{errorMessage(error)}</Alert>}
    </>
  );
}

export function SellerOrderPage() {
  const { id } = useParams();
  const { data: order, isLoading, error } = useGetSellerOrderQuery(id);
  const [dialog, setDialog] = useState(null);
  const [toast, showToast] = useToast();

  if (isLoading) return <Skeleton variant="rectangular" height={480} />;
  if (error) return <Alert severity="error">{error.status === 404 ? 'Order not found.' : errorMessage(error)}</Alert>;

  const a = order.shipTo;
  const stopped = order.status === 'REJECTED' || order.status === 'CANCELLED';
  const step = STEPS.findIndex((s) => s.status === order.status);
  const done = (message) => { setDialog(null); showToast(message); };

  return (
    <>
      <Button component={RouterLink} to="/seller/orders" sx={{ ml: -1, mb: 1 }}>All orders</Button>
      <PageHeader title={`Order #${order.reference}`}
        description={`Placed ${dateTime(order.placedAt)}.${order.packageCount > 1
          ? ` Package ${order.packageNumber} of ${order.packageCount} in the customer's order: the others come from other sellers.` : ''}`}
        actions={<Actions order={order} onDialog={setDialog} onDone={showToast} />} />

      {order.status === 'REJECTED' && (
        <Alert severity="info" sx={{ mb: 3 }}>
          {order.rejectedByStore ? 'The store stopped this order' : 'You rejected this order'}
          {order.rejectReason ? `: ${order.rejectReason}` : ''}. Don't send it. Its items are back in your stock.
        </Alert>
      )}
      {order.status === 'CANCELLED' && (
        <Alert severity="info" sx={{ mb: 3 }}>
          The order was cancelled{order.orderCancelReason ? `: ${order.orderCancelReason.replace(/[.!?]+$/, '')}` : ''}. Don't send it.
          Its items are back in your stock.
        </Alert>
      )}
      {order.status === 'NEW' && (
        <Alert severity="warning" sx={{ mb: 3 }}>
          The customer is waiting: accept the order to let them know you're preparing it, or reject it if you can't send it.
        </Alert>
      )}

      {!stopped && (
        <Paper variant="outlined" sx={{ p: 2, mb: 3, overflowX: 'auto' }}>
          <Stepper activeStep={step} alternativeLabel>
            {STEPS.map((s, i) => (
              <Step key={s.status} completed={i <= step}>
                <StepLabel optional={order[s.at] && <Typography variant="caption">{shortDate(order[s.at])}</Typography>}>{s.label}</StepLabel>
              </Step>
            ))}
          </Stepper>
        </Paper>
      )}

      <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', lg: '1fr 340px' }, gap: 3, alignItems: 'start' }}>
        <Paper variant="outlined" sx={{ p: 3 }} component="section" aria-labelledby="items-heading">
          <Typography id="items-heading" variant="h4" component="h2" sx={{ mb: 1 }}>{stopped ? 'Items' : 'Items to send'}</Typography>
          <Box component="ul" sx={{ listStyle: 'none', p: 0, m: 0 }}>
            {order.items.map((i) => (
              <Box component="li" key={`${i.productId}:${i.variantId ?? ''}`}
                sx={{ display: 'grid', gridTemplateColumns: '56px 1fr auto', gap: 2, py: 1.5, borderBottom: 1, borderColor: 'divider', alignItems: 'center' }}>
                <ProductImage src={i.imageUrl} alt="" sx={{ borderRadius: 1 }} />
                <Box>
                  <Typography sx={{ fontWeight: 600 }}>{i.productName}</Typography>
                  <Typography variant="body2" sx={{ color: 'text.secondary' }}>
                    {[[i.color, i.size].filter(Boolean).join(', '), `${i.quantity} × ${money(i.unitPrice, order.currency)}`].filter(Boolean).join(' · ')}
                  </Typography>
                </Box>
                <Typography sx={{ fontWeight: 600 }}>{money(i.lineTotal, order.currency)}</Typography>
              </Box>
            ))}
          </Box>
          <Box component="dl" sx={{ display: 'grid', gridTemplateColumns: '1fr auto', rowGap: 0.5, columnGap: 3, maxWidth: 360, ml: 'auto', mt: 2, mb: 0,
            '& dt': { color: 'text.secondary' }, '& dd': { m: 0, textAlign: 'right' } }}>
            <dt>Items</dt><dd>{money(order.subtotal, order.currency)}</dd>
            {Number(order.discount) > 0 && <><dt>Store discount</dt><dd>−{money(order.discount, order.currency)}</dd></>}
            <Box component="dt" sx={{ fontWeight: 700, color: 'text.primary !important' }}>Your sale</Box>
            <Box component="dd" sx={{ fontWeight: 700 }}>{money(order.total, order.currency)}</Box>
            {order.refunded != null && <><dt>{order.paymentMethod === 'CASH_ON_DELIVERY' ? 'Taken off the bill' : 'Refunded'}</dt><dd>{money(order.refunded, order.currency)}</dd></>}
          </Box>
        </Paper>

        <Box sx={{ display: 'grid', gap: 3 }}>
          <Paper variant="outlined" sx={{ p: 3 }} component="section" aria-labelledby="ship-heading">
            <Typography id="ship-heading" variant="h4" component="h2" sx={{ mb: 1 }}>Ship to</Typography>
            <Typography sx={{ fontWeight: 600 }}>{a.firstName} {a.lastName}</Typography>
            {a.addressLine1 ? (
              <>
                <Typography>{a.addressLine1}</Typography>
                {a.addressLine2 && <Typography>{a.addressLine2}</Typography>}
                <Typography>{a.city}, {a.stateCode} {a.zipCode}</Typography>
                <Typography sx={{ mt: 1 }}>Phone <Link href={`tel:${a.phoneNumber}`}>{a.phoneNumber}</Link></Typography>
                <Typography><Link href={`mailto:${a.email}`}>{a.email}</Link></Typography>
              </>
            ) : (
              <Typography sx={{ color: 'text.secondary' }}>{a.city}, {a.stateCode}</Typography>
            )}
            <Typography variant="body2" sx={{ color: 'text.secondary', mt: 1 }}>{order.deliveryType}</Typography>
          </Paper>
          <Paper variant="outlined" sx={{ p: 3 }} component="section" aria-labelledby="pay-heading">
            <Typography id="pay-heading" variant="h4" component="h2" sx={{ mb: 1 }}>Payment</Typography>
            {order.paymentMethod === 'CASH_ON_DELIVERY' ? (
              <>
                <Typography>Cash on delivery</Typography>
                {order.cashToCollect != null && !stopped && (
                  <Typography sx={{ fontWeight: 700 }}>Your courier collects {money(order.cashToCollect, order.currency)}</Typography>
                )}
                {order.packageCount > 1 && order.cashToCollect != null && !stopped && (
                  <Typography variant="body2" sx={{ color: 'text.secondary' }}>Your items and their share of the delivery charge.</Typography>
                )}
              </>
            ) : <Typography>Paid by card. Nothing to collect.</Typography>}
          </Paper>
          {(order.carrier || order.trackingNumber) && !stopped && (
            <Paper variant="outlined" sx={{ p: 3 }}>
              <Typography variant="h4" component="h2" sx={{ mb: 1 }}>Tracking</Typography>
              <Typography>{[order.carrier, order.trackingNumber].filter(Boolean).join(' ')}</Typography>
            </Paper>
          )}
        </Box>
      </Box>
      {dialog === 'ship' && <ShipDialog order={order} onClose={() => setDialog(null)} onDone={done} />}
      {dialog === 'reject' && <RejectDialog order={order} onClose={() => setDialog(null)} onDone={done} />}
      {toast}
    </>
  );
}

// ---- customers ----

export function SellerCustomersPage() {
  const [params, setParams] = useSearchParams();
  const [q, setQ] = useState(params.get('q') ?? '');
  const query = useDebounced(q.trim());
  const page = Number(params.get('page') ?? 0);
  const size = Number(params.get('size') ?? 20);
  const { data, isLoading, isFetching, error } = useGetSellerCustomersQuery({ q: query, page, size });
  const update = (changes) => {
    const next = new URLSearchParams(params);
    Object.entries(changes).forEach(([k, v]) => (v === undefined || v === '' ? next.delete(k) : next.set(k, String(v))));
    setParams(next, { replace: true });
  };

  return (
    <>
      <PageHeader title="Customers" description="Everyone who has bought from your shop, most recent first. Orders you rejected or that were cancelled don't count." />
      {error && <Alert severity={error.status === 403 ? 'info' : 'error'} sx={{ mb: 3 }}>{errorMessage(error)}</Alert>}
      {!error && !isLoading && data?.total === 0 && !query ? (
        <EmptyState icon={<PeopleOutlined />} title="No customers yet">
          Your customers appear here after their first order: who they are, where they live and what they've spent with you.
        </EmptyState>
      ) : !error && (
        <>
          <TextField placeholder="Name or email" value={q} sx={{ mb: 2, width: '100%', maxWidth: 420 }}
            onChange={(e) => { setQ(e.target.value); update({ q: e.target.value, page: undefined }); }}
            slotProps={{ input: { startAdornment: <InputAdornment position="start"><SearchIcon fontSize="small" /></InputAdornment> } }} />
          <Paper variant="outlined" sx={{ opacity: isFetching ? 0.7 : 1 }}>
            <TableContainer>
              <Table size="small">
                <TableHead>
                  <TableRow>
                    <TableCell>Customer</TableCell>
                    <TableCell>Town</TableCell>
                    <TableCell align="right">Orders</TableCell>
                    <TableCell align="right">Items</TableCell>
                    <TableCell align="right">Spent</TableCell>
                    <TableCell>Last order</TableCell>
                  </TableRow>
                </TableHead>
                <TableBody>
                  {data?.items.map((c) => (
                    <TableRow key={c.email}>
                      <TableCell>
                        <Typography variant="body2" sx={{ fontWeight: 600 }}>{c.name}</Typography>
                        <Link variant="body2" href={`mailto:${c.email}`}>{c.email}</Link>
                      </TableCell>
                      <TableCell>{[c.city, c.stateCode].filter(Boolean).join(', ')}</TableCell>
                      <TableCell align="right">
                        <Link component={RouterLink} to={`/seller/orders?show=ALL&q=${encodeURIComponent(c.email)}`}>{c.orders}</Link>
                      </TableCell>
                      <TableCell align="right">{c.items}</TableCell>
                      <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>{money(c.spent)}</TableCell>
                      <TableCell sx={{ whiteSpace: 'nowrap' }}>{shortDate(c.lastOrderAt)}</TableCell>
                    </TableRow>
                  ))}
                  {data?.items.length === 0 && (
                    <TableRow><TableCell colSpan={6} sx={{ py: 4, textAlign: 'center', color: 'text.secondary' }}>No customers match.</TableCell></TableRow>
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
