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
  useCancelOrderMutation, useGetAdminOrderQuery, useRefundOrderMutation, useUpdateFulfillmentMutation,
} from '../../api/paymentApi';
import { errorMessage, fieldErrors } from '../../api/api';
import OrderSummary from '../../components/OrderSummary';
import { dateTime, fulfillmentStatus, money } from '../../utils/format';
import { PageHeader } from './common';
import { useToast } from './helpers';

const SHIPPABLE = ['UNFULFILLED', 'PROCESSING', 'SHIPPED', 'DELIVERED'];

function FulfillmentForm({ order, onDone }) {
  const [update, { error, isLoading }] = useUpdateFulfillmentMutation();
  const { control, handleSubmit, reset, formState: { isDirty } } = useForm({
    defaultValues: { status: order.fulfillmentStatus, carrier: order.carrier ?? '', trackingNumber: order.trackingNumber ?? '' },
  });
  useEffect(() => {
    reset({ status: order.fulfillmentStatus, carrier: order.carrier ?? '', trackingNumber: order.trackingNumber ?? '' });
  }, [order, reset]);
  const status = useWatch({ control, name: 'status' });
  const server = fieldErrors(error);
  const onSubmit = async (body) => {
    const result = await update({ id: order.orderId, body });
    if (!result.error) onDone(`Order marked ${fulfillmentStatus(body.status).label.toLowerCase()}`);
  };
  return (
    <Box component="form" noValidate onSubmit={handleSubmit(onSubmit)} sx={{ display: 'grid', gap: 2 }}>
      <Controller name="status" control={control}
        render={({ field }) => (
          <TextField {...field} select label="Status">
            {SHIPPABLE.map((s) => <MenuItem key={s} value={s}>{fulfillmentStatus(s).label}</MenuItem>)}
          </TextField>
        )} />
      {(status === 'SHIPPED' || status === 'DELIVERED') && (
        <>
          <Controller name="carrier" control={control} rules={{ maxLength: { value: 100, message: 'At most 100 characters' } }}
            render={({ field, fieldState }) => <TextField {...field} label="Carrier" placeholder="UPS" error={Boolean(fieldState.error || server.carrier)} helperText={fieldState.error?.message ?? server.carrier} />} />
          <Controller name="trackingNumber" control={control} rules={{ maxLength: { value: 100, message: 'At most 100 characters' } }}
            render={({ field, fieldState }) => <TextField {...field} label="Tracking number" error={Boolean(fieldState.error || server.trackingNumber)} helperText={fieldState.error?.message ?? server.trackingNumber ?? 'The customer sees it in My orders.'} />} />
        </>
      )}
      {error && <Alert severity="error">{errorMessage(error)}</Alert>}
      <Button type="submit" variant="contained" disabled={!isDirty || isLoading}>{isLoading ? 'Saving…' : 'Update fulfilment'}</Button>
    </Box>
  );
}

function RefundDialog({ order, onClose, onDone }) {
  const [refund, { error, isLoading }] = useRefundOrderMutation();
  const remaining = Number(order.total) - Number(order.refunded);
  const { control, handleSubmit } = useForm({ defaultValues: { amount: remaining.toFixed(2), reason: '' } });
  const onSubmit = async ({ amount, reason }) => {
    const value = Number(amount);
    const body = { amount: Math.abs(value - remaining) < 0.005 ? null : value, reason: reason.trim() || null };
    const result = await refund({ id: order.orderId, body });
    if (!result.error) onDone(`Refunded ${money(value, order.currency)}`);
  };
  return (
    <Dialog open onClose={isLoading ? undefined : onClose} maxWidth="xs" fullWidth>
      <Box component="form" noValidate onSubmit={handleSubmit(onSubmit)}>
        <DialogTitle>Refund order #{order.orderId}</DialogTitle>
        <DialogContent sx={{ display: 'grid', gap: 2 }}>
          <DialogContentText>
            The money goes back to the customer's card through Stripe. Up to {money(remaining, order.currency)} can be refunded.
            The order stays open; to stop it and restock the items, cancel it instead.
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
          <Button type="submit" variant="contained" color="error" disabled={isLoading}>{isLoading ? 'Refunding…' : 'Refund'}</Button>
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
          {remaining > 0 ? `${money(remaining, order.currency)} is refunded to the customer's card, ` : 'Nothing is left to refund. '}
          the items go back into stock and the customer sees the order as cancelled.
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

  if (isLoading) return <Skeleton variant="rectangular" height={480} />;
  if (error) return <Alert severity="error">{error.status === 404 ? 'Order not found.' : errorMessage(error)}</Alert>;

  const paid = ['PAID', 'PARTIALLY_REFUNDED'].includes(order.paymentStatus);
  const cancelled = order.fulfillmentStatus === 'CANCELLED';
  const canFulfil = paid && !cancelled;
  const canRefund = paid && Number(order.total) > Number(order.refunded);
  const canCancel = ['PAID', 'PARTIALLY_REFUNDED', 'REFUNDED'].includes(order.paymentStatus)
    && ['UNFULFILLED', 'PROCESSING'].includes(order.fulfillmentStatus);
  const done = (message) => { setDialog(null); showToast(message); };

  return (
    <>
      <Button component={RouterLink} to="/admin/orders" sx={{ ml: -1, mb: 1 }}>All orders</Button>
      <PageHeader
        title={`Order #${order.orderId}`}
        description={`Placed ${dateTime(order.createdAt)} by ${order.username ? `${order.username} (${order.email})` : `${order.email}, as a guest`}.`}
        actions={<>
          {canRefund && <Button variant="outlined" onClick={() => setDialog('refund')}>Refund</Button>}
          {canCancel && <Button variant="outlined" color="error" onClick={() => setDialog('cancel')}>Cancel order</Button>}
        </>}
      />
      {order.stockStatus === 'SHORTAGE' && (
        <Alert severity="warning" sx={{ mb: 2 }}>Some items were out of stock when this order was paid. Check stock before shipping.</Alert>
      )}
      {order.stockStatus === 'NOT_RESERVED' && paid && !cancelled && (
        <Alert severity="info" sx={{ mb: 2 }}>Stock for this order has not been taken yet; the store retries every minute.</Alert>
      )}
      <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', lg: '1fr 340px' }, gap: 3, alignItems: 'start' }}>
        <Paper variant="outlined" sx={{ p: 3 }}>
          <OrderSummary order={order} />
          <Typography variant="body2" sx={{ color: 'text.secondary', mt: 2 }}>Phone {order.shippingAddress.phoneNumber}</Typography>
        </Paper>
        <Box sx={{ display: 'grid', gap: 3 }}>
          <Paper variant="outlined" sx={{ p: 3 }}>
            <Typography variant="h4" component="h2" sx={{ mb: 2 }}>Fulfilment</Typography>
            {canFulfil ? <FulfillmentForm order={order} onDone={showToast} /> : (
              <Typography sx={{ color: 'text.secondary' }}>
                {cancelled ? `Cancelled ${dateTime(order.cancelledAt)}.` : 'Only paid orders can be shipped.'}
              </Typography>
            )}
            {order.shippedAt && <Typography variant="body2" sx={{ color: 'text.secondary', mt: 2 }}>Shipped {dateTime(order.shippedAt)}</Typography>}
            {order.deliveredAt && <Typography variant="body2" sx={{ color: 'text.secondary' }}>Delivered {dateTime(order.deliveredAt)}</Typography>}
          </Paper>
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
      {toast}
    </>
  );
}
