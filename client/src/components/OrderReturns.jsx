import { useState } from 'react';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Checkbox from '@mui/material/Checkbox';
import Chip from '@mui/material/Chip';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogContentText from '@mui/material/DialogContentText';
import DialogTitle from '@mui/material/DialogTitle';
import FormControlLabel from '@mui/material/FormControlLabel';
import MenuItem from '@mui/material/MenuItem';
import Paper from '@mui/material/Paper';
import Skeleton from '@mui/material/Skeleton';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import { useGetOrderReturnsQuery, useRequestReturnMutation, useWithdrawReturnMutation } from '../api/paymentApi';
import { errorMessage, fieldErrors } from '../api/api';
import { money, shortDate } from '../utils/format';
import { canWithdraw, itemLine, reasonLabel, RETURN_REASONS, returnStatus } from '../utils/returns';
import ProductImage from './ProductImage';

function ReturnDialog({ order, data, onClose }) {
  const [request, { error, isLoading }] = useRequestReturnMutation();
  const returnable = data.items.filter((i) => i.returnable > 0);
  // orderItemId -> quantity to send back; an item that is not ticked is left out
  const [chosen, setChosen] = useState(() => (returnable.length === 1 ? { [returnable[0].orderItemId]: 1 } : {}));
  const [reason, setReason] = useState('');
  const [note, setNote] = useState('');
  const [touched, setTouched] = useState(false);
  const server = fieldErrors(error);

  const items = Object.entries(chosen).map(([orderItemId, quantity]) => ({ orderItemId: Number(orderItemId), quantity }));
  const problems = {
    items: items.length === 0 ? 'Choose at least one item to return' : null,
    reason: reason ? null : 'Choose a reason',
  };
  const toggle = (item) => setChosen((c) => {
    const next = { ...c };
    if (next[item.orderItemId]) delete next[item.orderItemId];
    else next[item.orderItemId] = 1;
    return next;
  });
  const submit = async (e) => {
    e.preventDefault();
    setTouched(true);
    if (problems.items || problems.reason) return;
    const result = await request({ orderId: order.orderId, body: { items, reason, note: note.trim() || null } });
    if (!result.error) onClose(true);
  };

  return (
    <Dialog open onClose={isLoading ? undefined : () => onClose(false)} maxWidth="sm" fullWidth>
      <Box component="form" noValidate onSubmit={submit}>
        <DialogTitle>Return items from order #{order.orderId}</DialogTitle>
        <DialogContent sx={{ display: 'grid', gap: 2 }}>
          <DialogContentText>
            Choose what you're sending back. The store looks at your request and emails you how to send the items;
            you're refunded once they arrive.
          </DialogContentText>
          <Box role="group" aria-label="Items to return" sx={{ display: 'grid', gap: 1 }}>
            {returnable.map((item) => {
              const picked = Boolean(chosen[item.orderItemId]);
              return (
                <Paper key={item.orderItemId} variant="outlined"
                  sx={{ p: 1.5, display: 'flex', alignItems: 'center', gap: 1.5, flexWrap: 'wrap', borderColor: picked ? 'text.secondary' : undefined }}>
                  <FormControlLabel sx={{ flex: 1, minWidth: 220, m: 0 }}
                    control={<Checkbox checked={picked} onChange={() => toggle(item)} />}
                    label={(
                      <Box sx={{ display: 'flex', alignItems: 'center', gap: 1.5 }}>
                        <Box sx={{ width: 48, flexShrink: 0 }}><ProductImage src={item.imageUrl} alt="" ratio="1 / 1" /></Box>
                        <Box>
                          <Typography sx={{ fontWeight: 600 }}>{item.productName}</Typography>
                          <Typography variant="body2" sx={{ color: 'text.secondary' }}>
                            {[item.option, money(item.unitPrice, order.currency)].filter(Boolean).join(', ')}
                          </Typography>
                        </Box>
                      </Box>
                    )} />
                  {picked && item.returnable > 1 && (
                    <TextField select size="small" label="How many" value={chosen[item.orderItemId]} sx={{ width: 120 }}
                      onChange={(e) => setChosen((c) => ({ ...c, [item.orderItemId]: Number(e.target.value) }))}>
                      {Array.from({ length: item.returnable }, (_v, n) => n + 1).map((n) => <MenuItem key={n} value={n}>{n}</MenuItem>)}
                    </TextField>
                  )}
                </Paper>
              );
            })}
            {touched && (problems.items || server.items) && (
              <Typography variant="body2" sx={{ color: 'error.main' }}>{problems.items ?? server.items}</Typography>
            )}
          </Box>
          <TextField select label="Reason" value={reason} onChange={(e) => setReason(e.target.value)} required
            error={Boolean((touched && problems.reason) || server.reason)} helperText={(touched && problems.reason) || server.reason}>
            {Object.entries(RETURN_REASONS).map(([value, label]) => <MenuItem key={value} value={value}>{label}</MenuItem>)}
          </TextField>
          <TextField label="Anything the store should know? (optional)" value={note} onChange={(e) => setNote(e.target.value)}
            multiline minRows={2} slotProps={{ htmlInput: { maxLength: 500 } }}
            error={Boolean(server.note)} helperText={server.note} />
          {error && !server.items && !server.reason && !server.note && <Alert severity="error">{errorMessage(error)}</Alert>}
        </DialogContent>
        <DialogActions sx={{ px: 3, pb: 2 }}>
          <Button onClick={() => onClose(false)} disabled={isLoading}>Cancel</Button>
          <Button type="submit" variant="contained" disabled={isLoading}>{isLoading ? 'Sending…' : 'Request return'}</Button>
        </DialogActions>
      </Box>
    </Dialog>
  );
}

function ReturnCard({ order, ret }) {
  const [withdraw, { error, isLoading }] = useWithdrawReturnMutation();
  const [confirming, setConfirming] = useState(false);
  const status = returnStatus(ret.status);
  return (
    <Paper variant="outlined" sx={{ p: 2 }}>
      <Box sx={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: 1, mb: 1 }}>
        <Typography sx={{ fontWeight: 700 }}>Return #{ret.id}</Typography>
        <Typography variant="body2" sx={{ color: 'text.secondary' }}>requested {shortDate(ret.createdAt)}</Typography>
        <Chip size="small" label={status.customer} color={status.color} sx={{ ml: { sm: 'auto' } }} />
      </Box>
      {ret.items.map((i) => <Typography key={i.orderItemId}>{itemLine(i)}</Typography>)}
      <Typography variant="body2" sx={{ color: 'text.secondary', mt: 0.5 }}>
        {reasonLabel(ret.reason)}{ret.customerNote ? `: ${ret.customerNote}` : ''}
      </Typography>
      {ret.storeNote && (
        <Alert severity={ret.status === 'REJECTED' ? 'warning' : 'info'} icon={false} sx={{ mt: 1.5 }}>
          <strong>{ret.status === 'REJECTED' ? 'Why: ' : 'From the store: '}</strong>{ret.storeNote}
        </Alert>
      )}
      {ret.status === 'APPROVED' && !ret.storeNote && (
        <Typography variant="body2" sx={{ mt: 1 }}>Send the items back to the store; you're refunded once they arrive.</Typography>
      )}
      {ret.status === 'REFUNDED' && (
        <Typography variant="body2" sx={{ mt: 1 }}>
          {Number(ret.refund) > 0
            ? order.paymentMethod === 'CASH_ON_DELIVERY'
              ? `${money(ret.refund, order.currency)} is paid back to you in cash or by bank transfer.`
              : `${money(ret.refund, order.currency)} was refunded to your card on ${shortDate(ret.refundedAt)}.`
            : 'The store received the items; no refund was due.'}
        </Typography>
      )}
      {canWithdraw(ret) && (
        <Box sx={{ mt: 1.5, display: 'flex', gap: 1, alignItems: 'center', flexWrap: 'wrap' }}>
          {confirming ? (
            <>
              <Typography variant="body2">Keep the items and close this return?</Typography>
              <Button size="small" color="error" variant="outlined" disabled={isLoading}
                onClick={() => withdraw({ orderId: order.orderId, returnId: ret.id })}>
                {isLoading ? 'Withdrawing…' : 'Withdraw return'}
              </Button>
              <Button size="small" onClick={() => setConfirming(false)} disabled={isLoading}>Keep it open</Button>
            </>
          ) : <Button size="small" onClick={() => setConfirming(true)}>Withdraw return</Button>}
        </Box>
      )}
      {error && <Alert severity="error" sx={{ mt: 1 }}>{errorMessage(error)}</Alert>}
    </Paper>
  );
}

/** Returns on a delivered order: what can still go back, the window, and requests made so far. */
export default function OrderReturns({ order }) {
  const delivered = order.fulfillmentStatus === 'DELIVERED';
  const { data, isLoading, error } = useGetOrderReturnsQuery(order.orderId, { skip: !delivered });
  const [open, setOpen] = useState(false);
  const [sent, setSent] = useState(false);
  if (!delivered) return null;

  return (
    <Box component="section" aria-labelledby="returns-heading" sx={{ mt: 4 }}>
      <Typography id="returns-heading" variant="h3" component="h2" sx={{ mb: 1.5 }}>Returns</Typography>
      {isLoading && <Skeleton variant="rectangular" height={64} />}
      {error && <Alert severity="error">{errorMessage(error)}</Alert>}
      {data && (
        <>
          {sent && (
            <Alert severity="success" onClose={() => setSent(false)} sx={{ mb: 2 }}>
              Return requested. We'll email you once the store has looked at it.
            </Alert>
          )}
          {data.canReturn ? (
            <Box sx={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: 2, mb: 2 }}>
              <Typography sx={{ color: 'text.secondary' }}>
                {data.returnBy ? `You can return items until ${shortDate(data.returnBy)}.` : 'You can return items from this order.'}
              </Typography>
              <Button variant="outlined" onClick={() => { setSent(false); setOpen(true); }}>Return items</Button>
            </Box>
          ) : (
            data.unavailableReason && <Typography sx={{ color: 'text.secondary', mb: 2 }}>{data.unavailableReason}</Typography>
          )}
          <Box sx={{ display: 'grid', gap: 1.5 }}>
            {data.returns.map((r) => <ReturnCard key={r.id} order={order} ret={r} />)}
          </Box>
          {open && <ReturnDialog order={order} data={data} onClose={(done) => { setOpen(false); setSent(done); }} />}
        </>
      )}
    </Box>
  );
}
