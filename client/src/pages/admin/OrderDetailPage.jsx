import { useEffect, useState } from 'react';
import { Link as RouterLink, useParams } from 'react-router';
import { Controller, useForm, useWatch } from 'react-hook-form';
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
import MenuItem from '@mui/material/MenuItem';
import Paper from '@mui/material/Paper';
import Skeleton from '@mui/material/Skeleton';
import Table from '@mui/material/Table';
import TableBody from '@mui/material/TableBody';
import TableCell from '@mui/material/TableCell';
import TableHead from '@mui/material/TableHead';
import TableRow from '@mui/material/TableRow';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import {
  useCancelOrderMutation, useGetAdminOrderQuery, useRecordCashReceivedMutation, useRefundOrderMutation,
  useRejectPackageMutation, useUpdatePackageMutation,
} from '../../api/paymentApi';
import { errorMessage, fieldErrors } from '../../api/api';
import { senderName } from '../../utils/packages';
import OrderSummary from '../../components/OrderSummary';
import { PackageChip } from '../../components/StatusChip';
import { dateTime, money, PACKAGE_STEPS, packageStatus } from '../../utils/format';
import { ConfirmDialog, PageHeader } from './common';
import { OrderReturnsPanel } from './ReturnsPage';
import { useToast } from './helpers';

/** One package's step, courier and tracking number. The admins can put it at any step, back as well as forward. */
function PackageForm({ order, pkg, onDone }) {
  const [update, { error, isLoading }] = useUpdatePackageMutation();
  const defaults = { status: pkg.status, carrier: pkg.carrier ?? '', trackingNumber: pkg.trackingNumber ?? '' };
  const { control, handleSubmit, reset, formState: { isDirty } } = useForm({ defaultValues: defaults });
  useEffect(() => {
    reset({ status: pkg.status, carrier: pkg.carrier ?? '', trackingNumber: pkg.trackingNumber ?? '' });
  }, [pkg, reset]);
  const status = useWatch({ control, name: 'status' });
  const server = fieldErrors(error);
  const onSubmit = async (body) => {
    const result = await update({ id: order.orderId, packageId: pkg.id, body });
    if (!result.error) onDone(`Package ${pkg.number} marked ${packageStatus(body.status).label.toLowerCase()}`);
  };
  return (
    <Box component="form" noValidate onSubmit={handleSubmit(onSubmit)} sx={{ display: 'grid', gap: 2 }}>
      <Controller name="status" control={control}
        render={({ field }) => (
          <TextField {...field} select label="Step" size="small">
            {PACKAGE_STEPS.map((s) => <MenuItem key={s} value={s}>{packageStatus(s).label}</MenuItem>)}
          </TextField>
        )} />
      {(status === 'SHIPPED' || status === 'DELIVERED') && (
        <>
          <Controller name="carrier" control={control} rules={{ maxLength: { value: 100, message: 'At most 100 characters' } }}
            render={({ field, fieldState }) => <TextField {...field} size="small" label="Courier" placeholder="UPS" error={Boolean(fieldState.error || server.carrier)} helperText={fieldState.error?.message ?? server.carrier} />} />
          <Controller name="trackingNumber" control={control} rules={{ maxLength: { value: 100, message: 'At most 100 characters' } }}
            render={({ field, fieldState }) => <TextField {...field} size="small" label="Tracking number" error={Boolean(fieldState.error || server.trackingNumber)} helperText={fieldState.error?.message ?? server.trackingNumber ?? 'The customer sees it with the order.'} />} />
        </>
      )}
      {error && <Alert severity="error">{errorMessage(error)}</Alert>}
      <Button type="submit" variant="outlined" disabled={!isDirty || isLoading}>{isLoading ? 'Saving…' : 'Save'}</Button>
    </Box>
  );
}

function RejectPackageDialog({ order, pkg, onClose, onDone }) {
  const [reject, { error, isLoading }] = useRejectPackageMutation();
  const [reason, setReason] = useState('');
  const [touched, setTouched] = useState(false);
  const last = order.packages.filter((p) => !['REJECTED', 'CANCELLED'].includes(p.status)).length === 1;
  const cash = order.paymentStatus === 'CASH_DUE';
  const share = Number(pkg.subtotal) - Number(pkg.discount);
  const invalid = reason.trim().length < 3;
  const submit = async () => {
    setTouched(true);
    if (invalid) return;
    const result = await reject({ id: order.orderId, packageId: pkg.id, reason: reason.trim() });
    if (!result.error) onDone(last ? 'Order cancelled' : `Package ${pkg.number} rejected`);
  };
  return (
    <Dialog open onClose={isLoading ? undefined : onClose} maxWidth="xs" fullWidth>
      <DialogTitle>Reject package {pkg.number} from {senderName(pkg)}?</DialogTitle>
      <DialogContent sx={{ display: 'grid', gap: 2 }}>
        <DialogContentText>
          {last
            ? 'It is the last package left, so the whole order is cancelled: everything paid is refunded and the items go back in stock.'
            : `Its items go back in stock and ${cash ? `${money(share, order.currency)} comes off what the customer pays` : `${money(share, order.currency)} is refunded to the customer's card`}. The rest of the order goes ahead.`}
          {pkg.seller && ' The seller is emailed too.'}
        </DialogContentText>
        <TextField label="Reason shown to the customer" value={reason} onChange={(e) => setReason(e.target.value)} onBlur={() => setTouched(true)}
          multiline minRows={2} required slotProps={{ htmlInput: { maxLength: 500 } }}
          error={touched && invalid} helperText={touched && invalid ? 'Tell the customer why it can\'t be sent.' : ' '} />
        {error && <Alert severity="error">{errorMessage(error)}</Alert>}
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose} disabled={isLoading}>Keep it</Button>
        <Button variant="contained" color="error" onClick={submit} disabled={isLoading}>{isLoading ? 'Rejecting…' : 'Reject package'}</Button>
      </DialogActions>
    </Dialog>
  );
}

const itemCount = (items) => {
  const n = items.reduce((sum, i) => sum + i.quantity, 0);
  return `${n} ${n === 1 ? 'item' : 'items'}`;
};

/** The order's packages, one per seller, each moved along on its own. */
function PackagesPanel({ order, canFulfil, onDone }) {
  const [rejecting, setRejecting] = useState(null);
  const count = order.packages.length;
  return (
    <Paper variant="outlined" sx={{ p: 3 }} component="section" aria-labelledby="packages-heading">
      <Typography id="packages-heading" variant="h4" component="h2" sx={{ mb: 0.5 }}>{count > 1 ? 'Packages' : 'Fulfilment'}</Typography>
      {count > 1 && (
        <Typography variant="body2" sx={{ color: 'text.secondary', mb: 2 }}>
          One per seller. Shops send their own and move them along in their seller panel.
        </Typography>
      )}
      {!canFulfil && (
        <Typography sx={{ color: 'text.secondary', mb: 2 }}>
          {order.fulfillmentStatus === 'CANCELLED' ? `Cancelled ${dateTime(order.cancelledAt)}.` : 'Only paid or cash on delivery orders can be shipped.'}
        </Typography>
      )}
      <Box sx={{ display: 'grid', gap: 3 }}>
        {order.packages.map((p) => {
          const live = !['REJECTED', 'CANCELLED'].includes(p.status);
          return (
            <Box key={p.id} sx={{ display: 'grid', gap: 1.5, ...(count > 1 && { pt: 2, borderTop: 1, borderColor: 'divider' }) }}>
              <Box sx={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 1 }}>
                <Typography sx={{ fontWeight: 700 }}>
                  {count > 1 && `${p.number}. `}
                  {p.seller ? <Link component={RouterLink} to={`/admin/sellers/${p.seller.id}`}>{p.seller.name}</Link> : 'The store'}
                </Typography>
                <PackageChip status={p.status} />
              </Box>
              {count > 1 && (
                <Typography variant="body2" sx={{ color: 'text.secondary', mt: -1 }}>
                  {itemCount(p.items)}, {money(Number(p.subtotal) - Number(p.discount), order.currency)}
                </Typography>
              )}
              {p.status === 'REJECTED' && (
                <Typography variant="body2" sx={{ color: 'error.main' }}>
                  Rejected {dateTime(p.closedAt)}{p.rejectReason ? `: ${p.rejectReason}` : ''}
                  {p.refunded != null && ` (${money(p.refunded, order.currency)} ${order.paymentMethod === 'CASH_ON_DELIVERY' ? 'taken off the total' : 'refunded'})`}
                </Typography>
              )}
              {canFulfil && live && <PackageForm order={order} pkg={p} onDone={onDone} />}
              {canFulfil && live && ['NEW', 'ACCEPTED', 'PACKED'].includes(p.status) && (
                <Button color="error" size="small" onClick={() => setRejecting(p)} sx={{ justifySelf: 'start' }}>Reject package</Button>
              )}
              {p.shippedAt && live && <Typography variant="body2" sx={{ color: 'text.secondary' }}>Shipped {dateTime(p.shippedAt)}</Typography>}
              {p.deliveredAt && live && <Typography variant="body2" sx={{ color: 'text.secondary', mt: -1 }}>Delivered {dateTime(p.deliveredAt)}</Typography>}
            </Box>
          );
        })}
      </Box>
      {rejecting && <RejectPackageDialog order={order} pkg={rejecting} onClose={() => setRejecting(null)}
        onDone={(message) => { setRejecting(null); onDone(message); }} />}
    </Paper>
  );
}

function RefundDialog({ order, onClose, onDone }) {
  const [refund, { error, isLoading }] = useRefundOrderMutation();
  const remaining = Number(order.total) - Number(order.refunded);
  const cash = order.paymentMethod === 'CASH_ON_DELIVERY';
  const { control, handleSubmit } = useForm({ defaultValues: { amount: remaining.toFixed(2), reason: '' } });
  const onSubmit = async ({ amount, reason }) => {
    const value = Number(amount);
    const body = { amount: Math.abs(value - remaining) < 0.005 ? null : value, reason: reason.trim() || null };
    const result = await refund({ id: order.orderId, body });
    if (!result.error) onDone(cash ? `Recorded a refund of ${money(value, order.currency)}` : `Refunded ${money(value, order.currency)}`);
  };
  return (
    <Dialog open onClose={isLoading ? undefined : onClose} maxWidth="xs" fullWidth>
      <Box component="form" noValidate onSubmit={handleSubmit(onSubmit)}>
        <DialogTitle>{cash ? 'Record a refund' : 'Refund'} for order #{order.orderId}</DialogTitle>
        <DialogContent sx={{ display: 'grid', gap: 2 }}>
          <DialogContentText>
            {cash
              ? `This order was paid in cash, so the money cannot go back through Stripe. Pay the customer back yourself (cash or bank transfer), then record it here so sales stay right. Up to ${money(remaining, order.currency)}.`
              : `The money goes back to the customer's card through Stripe. Up to ${money(remaining, order.currency)} can be refunded. The order stays open; to stop it and restock the items, cancel it instead.`}
          </DialogContentText>
          <Controller name="amount" control={control}
            rules={{ validate: (v) => (/^\d+(\.\d{1,2})?$/.test(v) && Number(v) >= 0.01 && Number(v) <= remaining + 0.001) || `Enter an amount from 0.01 to ${remaining.toFixed(2)}` }}
            render={({ field, fieldState }) => (
              <TextField {...field} label="Amount" inputMode="decimal" error={Boolean(fieldState.error)} helperText={fieldState.error?.message}
                slotProps={{ input: { startAdornment: <InputAdornment position="start">$</InputAdornment> } }} />
            )} />
          <Controller name="reason" control={control} rules={{ maxLength: { value: 500, message: 'At most 500 characters' } }}
            render={({ field, fieldState }) => <TextField {...field} label="Reason (for your records)" multiline minRows={2} error={Boolean(fieldState.error)} helperText={fieldState.error?.message} />} />
          {error && <Alert severity="error">{errorMessage(error)}</Alert>}
        </DialogContent>
        <DialogActions sx={{ px: 3, pb: 2 }}>
          <Button onClick={onClose} disabled={isLoading}>Cancel</Button>
          <Button type="submit" variant="contained" color="error" disabled={isLoading}>
            {isLoading ? 'Saving…' : cash ? 'Record refund' : 'Refund'}
          </Button>
        </DialogActions>
      </Box>
    </Dialog>
  );
}

function CancelDialog({ order, onClose, onDone }) {
  const [cancel, { error, isLoading }] = useCancelOrderMutation();
  const [reason, setReason] = useState('');
  const remaining = Number(order.total) - Number(order.refunded);
  const submit = async () => {
    const result = await cancel({ id: order.orderId, body: { reason: reason.trim() || null } });
    if (!result.error) onDone('Order cancelled');
  };
  return (
    <Dialog open onClose={isLoading ? undefined : onClose} maxWidth="xs" fullWidth>
      <DialogTitle>Cancel order #{order.orderId}?</DialogTitle>
      <DialogContent sx={{ display: 'grid', gap: 2 }}>
        <DialogContentText>
          {order.paymentStatus === 'CASH_DUE'
            ? `Nothing was paid, so nothing is refunded. ${order.fulfillmentStatus === 'SHIPPED' ? 'Use this when the customer refused the parcel and it came back: ' : ''}the items go back into stock and the customer sees the order as cancelled.`
            : `${remaining > 0 ? `${money(remaining, order.currency)} is refunded to the customer's card, ` : 'Nothing is left to refund, '}the items go back into stock and the customer sees the order as cancelled.`}
        </DialogContentText>
        <TextField label="Reason shown to the customer (optional)" value={reason} onChange={(e) => setReason(e.target.value)}
          multiline minRows={2} slotProps={{ htmlInput: { maxLength: 500 } }} />
        {error && <Alert severity="error">{errorMessage(error)}</Alert>}
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose} disabled={isLoading}>Keep order</Button>
        <Button variant="contained" color="error" onClick={submit} disabled={isLoading}>{isLoading ? 'Cancelling…' : 'Cancel order'}</Button>
      </DialogActions>
    </Dialog>
  );
}

export default function AdminOrderDetailPage() {
  const { id } = useParams();
  const { data: order, isLoading, error } = useGetAdminOrderQuery(id);
  const [dialog, setDialog] = useState(null);
  const [toast, showToast] = useToast();
  const [recordCash, cashState] = useRecordCashReceivedMutation();

  if (isLoading) return <Skeleton variant="rectangular" height={480} />;
  if (error) return <Alert severity="error">{error.status === 404 ? 'Order not found.' : errorMessage(error)}</Alert>;

  const paid = ['PAID', 'PARTIALLY_REFUNDED'].includes(order.paymentStatus);
  const cashDue = order.paymentStatus === 'CASH_DUE';
  const cancelled = order.fulfillmentStatus === 'CANCELLED';
  const canFulfil = (paid || cashDue) && !cancelled;
  const canRefund = paid && Number(order.total) > Number(order.refunded);
  // the packages still being sent decide: a card order can't be cancelled once one has left, a cash order once one arrived
  const live = (order.packages ?? []).filter((p) => !['REJECTED', 'CANCELLED'].includes(p.status));
  const split = live.length > 1;
  const canCancel = !cancelled && (cashDue
    ? !live.some((p) => p.status === 'DELIVERED')
    : ['PAID', 'PARTIALLY_REFUNDED', 'REFUNDED'].includes(order.paymentStatus)
      && !live.some((p) => ['SHIPPED', 'DELIVERED'].includes(p.status)));
  const done = (message) => { setDialog(null); showToast(message); };
  const confirmCash = async () => {
    const result = await recordCash(order.orderId);
    if (!result.error) done(`Cash recorded, order #${order.orderId} is paid`);
  };

  return (
    <>
      <Button component={RouterLink} to="/admin/orders" sx={{ ml: -1, mb: 1 }}>All orders</Button>
      <PageHeader
        title={`Order #${order.orderId}`}
        description={`Placed ${dateTime(order.createdAt)} by ${order.username ? `${order.username} (${order.email})` : `${order.email}, as a guest`}.`}
        actions={<>
          {cashDue && !cancelled && <Button variant="contained" onClick={() => { cashState.reset(); setDialog('cash'); }}>Record cash received</Button>}
          {canRefund && <Button variant="outlined" onClick={() => setDialog('refund')}>{order.paymentMethod === 'CASH_ON_DELIVERY' ? 'Record refund' : 'Refund'}</Button>}
          {canCancel && <Button variant="outlined" color="error" onClick={() => setDialog('cancel')}>Cancel order</Button>}
        </>}
      />
      {cashDue && !cancelled && (
        <Alert severity="info" sx={{ mb: 2 }}>
          Cash on delivery: {split ? `${money(order.total, order.currency)} in all, each package's courier collecting its share,` : `the courier collects ${money(order.total, order.currency)}`} from {order.shippingAddress.firstName} ({order.shippingAddress.phoneNumber}).
          Record the cash once you have it; the order then counts in sales.
        </Alert>
      )}
      {order.stockStatus === 'SHORTAGE' && (
        <Alert severity="warning" sx={{ mb: 2 }}>Some items were out of stock when this order was paid. Check stock before shipping.</Alert>
      )}
      {order.stockStatus === 'NOT_RESERVED' && (paid || cashDue) && !cancelled && (
        <Alert severity="info" sx={{ mb: 2 }}>Stock for this order has not been taken yet; the store retries every minute.</Alert>
      )}
      <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', lg: '1fr 340px' }, gap: 3, alignItems: 'start' }}>
        <Paper variant="outlined" sx={{ p: 3 }}>
          <OrderSummary order={order} storeLabels />
          <Typography variant="body2" sx={{ color: 'text.secondary', mt: 2 }}>Phone {order.shippingAddress.phoneNumber}</Typography>
        </Paper>
        <Box sx={{ display: 'grid', gap: 3 }}>
          <PackagesPanel order={order} canFulfil={canFulfil} onDone={showToast} />
          <OrderReturnsPanel orderId={order.orderId} />
          {order.refunds.length > 0 && (
            <Paper variant="outlined" sx={{ p: 3 }}>
              <Typography variant="h4" component="h2" sx={{ mb: 1 }}>Refunds</Typography>
              <Table size="small">
                <TableHead><TableRow><TableCell>When</TableCell><TableCell align="right">Amount</TableCell><TableCell>Status</TableCell></TableRow></TableHead>
                <TableBody>
                  {order.refunds.map((r) => (
                    <TableRow key={r.id}>
                      <TableCell>
                        {dateTime(r.createdAt)}
                        <Typography variant="body2" sx={{ color: 'text.secondary' }}>{r.createdBy}{r.reason ? `: ${r.reason}` : ''}</Typography>
                        {r.failureMessage && <Typography variant="body2" sx={{ color: 'error.main' }}>{r.failureMessage}</Typography>}
                      </TableCell>
                      <TableCell align="right">{money(r.amount, order.currency)}</TableCell>
                      <TableCell sx={{ textTransform: 'capitalize' }}>{r.status.toLowerCase()}</TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </Paper>
          )}
        </Box>
      </Box>
      {dialog === 'refund' && <RefundDialog order={order} onClose={() => setDialog(null)} onDone={done} />}
      {dialog === 'cancel' && <CancelDialog order={order} onClose={() => setDialog(null)} onDone={done} />}
      <ConfirmDialog open={dialog === 'cash'} title={`Record ${money(order.total, order.currency)} received?`}
        confirmLabel="Record cash" destructive={false} busy={cashState.isLoading}
        onConfirm={confirmCash} onClose={() => setDialog(null)}>
        Order #{order.orderId} is marked paid and delivered, and counts in today's sales.
        {cashState.error && <Alert severity="error" sx={{ mt: 2 }}>{errorMessage(cashState.error)}</Alert>}
      </ConfirmDialog>
      {toast}
    </>
  );
}
