import { useState } from 'react';
import Alert from '@mui/material/Alert';
import Button from '@mui/material/Button';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogContentText from '@mui/material/DialogContentText';
import DialogTitle from '@mui/material/DialogTitle';
import { useCancelMyOrderMutation } from '../api/paymentApi';
import { errorMessage } from '../api/api';
import { money } from '../utils/format';

/** Lets customers cancel their own order before the store starts preparing it. */
export default function CancelOrderButton({ order }) {
  const [open, setOpen] = useState(false);
  const [cancel, { error, isLoading, reset }] = useCancelMyOrderMutation();
  if (!order.cancellable) return null;

  const refund = Number(order.total) - Number(order.refunded);
  const paidByCard = order.paymentMethod !== 'CASH_ON_DELIVERY' && order.paymentStatus !== 'CASH_DUE';
  const close = () => { if (!isLoading) { setOpen(false); reset(); } };
  const confirm = async () => {
    const result = await cancel(order.orderId);
    if (!result.error) setOpen(false);
  };

  return (
    <>
      <Button variant="outlined" color="error" onClick={() => setOpen(true)}>Cancel order</Button>
      <Dialog open={open} onClose={close} maxWidth="xs" fullWidth>
        <DialogTitle>Cancel order #{order.orderId}?</DialogTitle>
        <DialogContent>
          <DialogContentText>
            {paidByCard
              ? `${money(refund, order.currency)} goes back to your card. Refunds usually take 5 to 10 business days to show.`
              : 'You have not paid anything for this order, so there is nothing to refund.'}
          </DialogContentText>
          {error && <Alert severity="error" sx={{ mt: 2 }}>{errorMessage(error)}</Alert>}
        </DialogContent>
        <DialogActions sx={{ px: 3, pb: 2 }}>
          <Button onClick={close} disabled={isLoading}>Keep order</Button>
          <Button variant="contained" color="error" onClick={confirm} disabled={isLoading}>
            {isLoading ? 'Cancelling…' : 'Cancel order'}
          </Button>
        </DialogActions>
      </Dialog>
    </>
  );
}
