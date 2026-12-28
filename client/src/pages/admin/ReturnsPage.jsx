import { useState } from 'react';
import { Link as RouterLink, useParams, useSearchParams } from 'react-router';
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
import FormHelperText from '@mui/material/FormHelperText';
import InputAdornment from '@mui/material/InputAdornment';
import Link from '@mui/material/Link';
import MenuItem from '@mui/material/MenuItem';
import Paper from '@mui/material/Paper';
import Skeleton from '@mui/material/Skeleton';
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
import {
  useApproveReturnMutation, useGetAdminReturnCountsQuery, useGetAdminReturnQuery, useGetAdminReturnsQuery,
  useRefundReturnMutation, useRejectReturnMutation,
} from '../../api/paymentApi';
import { errorMessage, fieldErrors } from '../../api/api';
import ProductImage from '../../components/ProductImage';
import { dateTime, money } from '../../utils/format';
import { reasonLabel, RETURN_STATUSES, returnStatus } from '../../utils/returns';
import { PageHeader, StatTile } from './common';
import { useDebounced, useToast } from './helpers';

const RESTOCK = {
  NOT_REQUESTED: 'Not put back in stock',
  PENDING: "Waiting: the catalog couldn't be reached. It is retried every minute.",
  DONE: 'Back in stock',
  FAILED: 'The catalog refused: more would go back than the order took. Check stock by hand.',
};

export function ReturnStatusChip({ status }) {
  const s = returnStatus(status);
  return <Chip size="small" label={s.admin} color={s.color} />;
}

export default function ReturnsPage() {
  const [params, setParams] = useSearchParams();
  const [q, setQ] = useState(params.get('q') ?? '');
  const query = useDebounced(q.trim());
  const status = params.get('status') ?? '';
  const page = Number(params.get('page') ?? 0);
  const size = Number(params.get('size') ?? 25);
  const { data, isFetching, error } = useGetAdminReturnsQuery({ q: query, status, page, size }, { pollingInterval: 30000 });
  const { data: counts } = useGetAdminReturnCountsQuery(undefined, { pollingInterval: 30000 });

  const update = (changes) => {
    const next = new URLSearchParams(params);
    Object.entries(changes).forEach(([k, v]) => (v === undefined || v === '' ? next.delete(k) : next.set(k, String(v))));
    if (!('page' in changes)) next.delete('page');
    setParams(next, { replace: true });
  };
  const tile = (key, value, label, note) => (
    <StatTile label={label} value={counts?.[key]} note={note} component={RouterLink} to={`/admin/returns?status=${value}`} />
  );

  return (
    <>
      <PageHeader title="Returns"
        description="Customers ask to return items from delivered orders. Approve a request to tell them how to send the items back, then refund once they arrive." />
      <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: 'repeat(3, 1fr)' }, gap: 2, mb: 3 }}>
        {tile('requested', 'REQUESTED', 'New requests', 'Approve or reject')}
        {tile('approved', 'APPROVED', 'Items on the way', 'Refund once they arrive')}
        {tile('refunding', 'REFUNDING', 'Refunding', 'Stopped half way if this stays')}
      </Box>
      <Box sx={{ display: 'flex', gap: 2, mb: 2, flexWrap: 'wrap' }}>
        <TextField placeholder="Customer name, email or username" value={q}
          onChange={(e) => { setQ(e.target.value); update({ q: e.target.value }); }} sx={{ flex: 1, minWidth: 240, maxWidth: 400 }}
          slotProps={{ input: { startAdornment: <InputAdornment position="start"><SearchIcon fontSize="small" /></InputAdornment> } }} />
        <TextField select label="Status" value={status} onChange={(e) => update({ status: e.target.value })} sx={{ width: 220 }}>
          <MenuItem value="">Any</MenuItem>
          {RETURN_STATUSES.map((s) => <MenuItem key={s} value={s}>{returnStatus(s).admin}</MenuItem>)}
        </TextField>
      </Box>
      {error && <Alert severity="error" sx={{ mb: 2 }}>{errorMessage(error)}</Alert>}
      <Paper variant="outlined" sx={{ opacity: isFetching && !data ? 0.7 : 1 }}>
        <TableContainer>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell>Return</TableCell>
                <TableCell>Customer</TableCell>
                <TableCell>Reason</TableCell>
                <TableCell>Status</TableCell>
                <TableCell align="right">Refund</TableCell>
                <TableCell>Requested</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {data?.items.map((r) => (
                <TableRow key={r.id} hover sx={{ verticalAlign: 'top' }}>
                  <TableCell sx={{ whiteSpace: 'nowrap' }}>
                    <Link component={RouterLink} to={`/admin/returns/${r.id}`} sx={{ fontWeight: 600 }}>#{r.id}</Link>
                    <Typography variant="body2" sx={{ color: 'text.secondary' }}>
                      Order #{r.orderId}, {r.itemCount} {r.itemCount === 1 ? 'item' : 'items'}
                    </Typography>
                  </TableCell>
                  <TableCell sx={{ wordBreak: 'break-word', maxWidth: 260 }}>
                    {r.customer || r.email}
                    {r.customer && <Typography variant="body2" sx={{ color: 'text.secondary' }}>{r.email}</Typography>}
                  </TableCell>
                  <TableCell>{reasonLabel(r.reason)}</TableCell>
                  <TableCell><ReturnStatusChip status={r.status} /></TableCell>
                  <TableCell align="right">{r.refund == null ? '–' : money(r.refund, r.currency)}</TableCell>
                  <TableCell sx={{ whiteSpace: 'nowrap' }}>{dateTime(r.createdAt)}</TableCell>
                </TableRow>
              ))}
              {data?.items.length === 0 && (
                <TableRow>
                  <TableCell colSpan={6} sx={{ py: 4, textAlign: 'center', color: 'text.secondary' }}>
                    {query || status ? 'No returns match.' : 'No returns yet. Customers can ask for one from a delivered order in My orders.'}
                  </TableCell>
                </TableRow>
              )}
            </TableBody>
          </Table>
        </TableContainer>
        <TablePagination component="div" count={data?.total ?? 0} page={page} rowsPerPage={size} rowsPerPageOptions={[25, 50]}
          onPageChange={(_e, p) => update({ page: p || undefined })} onRowsPerPageChange={(e) => update({ size: e.target.value })} />
      </Paper>
    </>
  );
}

/** The returns of one order, for the admin order page. Nothing when there are none. */
export function OrderReturnsPanel({ orderId }) {
  const { data } = useGetAdminReturnsQuery({ orderId, size: 50 });
  if (!data?.items.length) return null;
  return (
    <Paper variant="outlined" sx={{ p: 3 }}>
      <Typography variant="h4" component="h2" sx={{ mb: 1 }}>Returns</Typography>
      <Table size="small">
        <TableBody>
          {data.items.map((r) => (
            <TableRow key={r.id}>
              <TableCell sx={{ pl: 0 }}>
                <Link component={RouterLink} to={`/admin/returns/${r.id}`} sx={{ fontWeight: 600 }}>#{r.id}</Link>
                <Typography variant="body2" sx={{ color: 'text.secondary' }}>
                  {r.itemCount} {r.itemCount === 1 ? 'item' : 'items'}, {reasonLabel(r.reason).toLowerCase()}
                </Typography>
              </TableCell>
              <TableCell align="right" sx={{ pr: 0 }}>
                <ReturnStatusChip status={r.status} />
                {r.refund != null && <Typography variant="body2" sx={{ mt: 0.5 }}>{money(r.refund, r.currency)}</Typography>}
              </TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
    </Paper>
  );
}

// ---- one return ----

function NoteDialog({ title, intro, label, helper, required, confirmLabel, destructive, useMutation, ret, onClose, onDone }) {
  const [send, { error, isLoading }] = useMutation();
  const [note, setNote] = useState('');
  const [touched, setTouched] = useState(false);
  const missing = required && !note.trim();
  const server = fieldErrors(error);
  const submit = async (e) => {
    e.preventDefault();
    setTouched(true);
    if (missing) return;
    const result = await send({ id: ret.details.id, body: { note: note.trim() || null } });
    if (!result.error) onDone();
  };
  return (
    <Dialog open onClose={isLoading ? undefined : onClose} maxWidth="sm" fullWidth>
      <Box component="form" noValidate onSubmit={submit}>
        <DialogTitle>{title}</DialogTitle>
        <DialogContent sx={{ display: 'grid', gap: 2 }}>
          <DialogContentText>{intro}</DialogContentText>
          <TextField label={label} value={note} onChange={(e) => setNote(e.target.value)} multiline minRows={3} required={required}
            autoFocus slotProps={{ htmlInput: { maxLength: 500 } }}
            error={Boolean((touched && missing) || server.note)}
            helperText={(touched && missing ? 'Tell the customer why' : server.note) ?? helper} />
          {error && !server.note && <Alert severity="error">{errorMessage(error)}</Alert>}
        </DialogContent>
        <DialogActions sx={{ px: 3, pb: 2 }}>
          <Button onClick={onClose} disabled={isLoading}>Cancel</Button>
          <Button type="submit" variant="contained" color={destructive ? 'error' : 'primary'} disabled={isLoading}>
            {isLoading ? 'Saving…' : confirmLabel}
          </Button>
        </DialogActions>
      </Box>
    </Dialog>
  );
}

function RefundDialog({ ret, onClose, onDone }) {
  const [refund, { error, isLoading }] = useRefundReturnMutation();
  const cash = ret.paymentMethod === 'CASH_ON_DELIVERY';
  const finishing = ret.details.status === 'REFUNDING';
  const max = Number(ret.refundable);
  const [amount, setAmount] = useState(Number(ret.suggestedRefund).toFixed(2));
  const [restock, setRestock] = useState(true);
  const [touched, setTouched] = useState(false);
  const valid = /^\d+(\.\d{1,2})?$/.test(amount.trim()) && Number(amount) <= max + 0.001;
  const server = fieldErrors(error);
  const submit = async (e) => {
    e.preventDefault();
    setTouched(true);
    if (!valid && !finishing) return;
    const result = await refund({ id: ret.details.id, body: { amount: Number(amount), restock } });
    if (!result.error) onDone(result.data);
  };
  return (
    <Dialog open onClose={isLoading ? undefined : onClose} maxWidth="sm" fullWidth>
      <Box component="form" noValidate onSubmit={submit}>
        <DialogTitle>{finishing ? 'Finish the refund' : cash ? 'Record the refund' : 'Refund the return'}</DialogTitle>
        <DialogContent sx={{ display: 'grid', gap: 2 }}>
          <DialogContentText>
            {finishing
              ? 'The last attempt stopped before it finished. Money that already went out is not sent again.'
              : cash
                ? 'This order was paid in cash, so pay the customer back yourself (cash or bank transfer) and record the amount here. '
                : "The money goes back to the customer's card through Stripe. "}
            {!finishing && `The suggested amount is what these items cost after any discount, without delivery. Up to ${money(max, ret.currency)} can be refunded; enter 0 if nothing is due.`}
          </DialogContentText>
          <TextField label="Amount" value={amount} onChange={(e) => setAmount(e.target.value)} inputMode="decimal" disabled={finishing}
            error={Boolean((touched && !valid) || server.amount)}
            helperText={(touched && !valid ? `Enter an amount from 0 to ${max.toFixed(2)}` : server.amount) ?? ' '}
            slotProps={{ input: { startAdornment: <InputAdornment position="start">$</InputAdornment> } }} />
          <Box>
            <FormControlLabel control={<Checkbox checked={restock} onChange={(e) => setRestock(e.target.checked)} />}
              label="Put the items back in stock" />
            <FormHelperText sx={{ mt: -0.5, ml: 4 }}>Leave this off for damaged items you can't sell again.</FormHelperText>
          </Box>
          {error && !server.amount && <Alert severity="error">{errorMessage(error)}</Alert>}
        </DialogContent>
        <DialogActions sx={{ px: 3, pb: 2 }}>
          <Button onClick={onClose} disabled={isLoading}>Cancel</Button>
          <Button type="submit" variant="contained" disabled={isLoading}>
            {isLoading ? 'Saving…' : finishing ? 'Finish refund' : cash ? 'Record refund' : `Refund ${valid ? money(Number(amount), ret.currency) : ''}`.trim()}
          </Button>
        </DialogActions>
      </Box>
    </Dialog>
  );
}

/** One label and value; each row sizes itself, so a long value does not squeeze the other labels. */
function MoneyRow({ label, value }) {
  return (
    <Box sx={{ display: 'flex', justifyContent: 'space-between', gap: 2 }}>
      <Box component="dt" sx={{ color: 'text.secondary' }}>{label}</Box>
      <Box component="dd" sx={{ m: 0, textAlign: 'right' }}>{value}</Box>
    </Box>
  );
}

export function ReturnDetailPage() {
  const { id } = useParams();
  const { data: ret, isLoading, error } = useGetAdminReturnQuery(id);
  const [dialog, setDialog] = useState(null);
  const [toast, showToast] = useToast();

  if (isLoading) return <Skeleton variant="rectangular" height={480} />;
  if (error) return <Alert severity="error">{error.status === 404 ? 'Return not found.' : errorMessage(error)}</Alert>;

  const r = ret.details;
  const cash = ret.paymentMethod === 'CASH_ON_DELIVERY';
  const done = (message) => { setDialog(null); showToast(message); };
  const by = ret.decidedBy ? ` by ${ret.decidedBy}` : '';
  const goodsTotal = r.items.reduce((sum, i) => sum + Number(i.unitPrice) * i.quantity, 0);

  return (
    <>
      <Button component={RouterLink} to="/admin/returns" sx={{ ml: -1, mb: 1 }}>All returns</Button>
      <PageHeader
        title={`Return #${r.id}`}
        description={<>
          For <Link component={RouterLink} to={`/admin/orders/${r.orderId}`}>order #{r.orderId}</Link>
          {` by ${ret.customer || ret.username} (${ret.email}), requested ${dateTime(r.createdAt)}.`}
        </>}
        actions={<>
          {r.status === 'REQUESTED' && <Button variant="contained" onClick={() => setDialog('approve')}>Approve</Button>}
          {r.status === 'APPROVED' && <Button variant="contained" onClick={() => setDialog('refund')}>{cash ? 'Record refund' : 'Refund'}</Button>}
          {r.status === 'REFUNDING' && <Button variant="contained" onClick={() => setDialog('refund')}>Finish refund</Button>}
          {(r.status === 'REQUESTED' || r.status === 'APPROVED') && (
            <Button variant="outlined" color="error" onClick={() => setDialog('reject')}>Reject</Button>
          )}
        </>}
      />
      {r.status === 'REQUESTED' && (
        <Alert severity="info" sx={{ mb: 2 }}>
          Approving emails the customer to send the items back, with your instructions. Refund once the items arrive.
        </Alert>
      )}
      {r.status === 'APPROVED' && (
        <Alert severity="info" sx={{ mb: 2 }}>Waiting for the items. Refund once they arrive and you've checked them.</Alert>
      )}
      {r.status === 'REFUNDING' && (
        <Alert severity="warning" sx={{ mb: 2 }}>
          A refund for this return started but did not finish. Finish it: money that already went out is not sent again.
        </Alert>
      )}
      {r.restock === 'PENDING' && <Alert severity="warning" sx={{ mb: 2 }}>{RESTOCK.PENDING}</Alert>}
      {r.restock === 'FAILED' && <Alert severity="error" sx={{ mb: 2 }}>{RESTOCK.FAILED}</Alert>}

      <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', lg: '1fr 340px' }, gap: 3, alignItems: 'start' }}>
        <Paper variant="outlined" sx={{ p: 3 }}>
          <Box sx={{ display: 'flex', alignItems: 'center', gap: 1, mb: 2 }}>
            <Typography variant="h4" component="h2">Items</Typography>
            <Box sx={{ ml: 'auto' }}><ReturnStatusChip status={r.status} /></Box>
          </Box>
          <Table size="small">
            <TableBody>
              {r.items.map((i) => (
                <TableRow key={i.orderItemId}>
                  <TableCell sx={{ width: 64, pl: 0 }}><ProductImage src={i.imageUrl} alt="" ratio="1 / 1" sx={{ width: 48 }} /></TableCell>
                  <TableCell>
                    <Typography sx={{ fontWeight: 600 }}>{i.productName}</Typography>
                    <Typography variant="body2" sx={{ color: 'text.secondary' }}>{[i.brand, i.option].filter(Boolean).join(', ')}</Typography>
                  </TableCell>
                  <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>{i.quantity} × {money(i.unitPrice, ret.currency)}</TableCell>
                </TableRow>
              ))}
              <TableRow>
                <TableCell colSpan={2} sx={{ pl: 0, color: 'text.secondary', borderBottom: 0 }}>At full price</TableCell>
                <TableCell align="right" sx={{ borderBottom: 0 }}>{money(goodsTotal, ret.currency)}</TableCell>
              </TableRow>
            </TableBody>
          </Table>
          <Typography variant="h5" component="h3" sx={{ mt: 3, mb: 0.5 }}>Customer's reason</Typography>
          <Typography>{reasonLabel(r.reason)}</Typography>
          {r.customerNote && <Typography sx={{ color: 'text.secondary', mt: 0.5, whiteSpace: 'pre-wrap' }}>{r.customerNote}</Typography>}
          {r.storeNote && (
            <>
              <Typography variant="h5" component="h3" sx={{ mt: 3, mb: 0.5 }}>
                {r.status === 'REJECTED' ? 'Why it was rejected' : 'Your instructions'}
              </Typography>
              <Typography sx={{ whiteSpace: 'pre-wrap' }}>{r.storeNote}</Typography>
            </>
          )}
        </Paper>
        <Box sx={{ display: 'grid', gap: 3 }}>
          <Paper variant="outlined" sx={{ p: 3 }}>
            <Typography variant="h4" component="h2" sx={{ mb: 1.5 }}>Money</Typography>
            <Box component="dl" sx={{ m: 0, display: 'grid', rowGap: 0.75 }}>
              <MoneyRow label="Paid by" value={cash ? 'Cash on delivery' : 'Card'} />
              <MoneyRow label="Order total" value={money(ret.orderTotal, ret.currency)} />
              {r.refund == null ? (
                <>
                  <MoneyRow label="Still refundable" value={money(ret.refundable, ret.currency)} />
                  <MoneyRow label="Suggested refund" value={money(ret.suggestedRefund, ret.currency)} />
                </>
              ) : <MoneyRow label="Refunded" value={money(r.refund, ret.currency)} />}
            </Box>
            {r.status === 'REFUNDED' && (
              <Typography variant="body2" sx={{ color: 'text.secondary', mt: 1.5 }}>{RESTOCK[r.restock] ?? r.restock}</Typography>
            )}
          </Paper>
          <Paper variant="outlined" sx={{ p: 3 }}>
            <Typography variant="h4" component="h2" sx={{ mb: 1.5 }}>History</Typography>
            <Typography variant="body2">Requested {dateTime(r.createdAt)}</Typography>
            {r.decidedAt && r.decidedAt !== r.refundedAt && (
              <Typography variant="body2">{r.status === 'REJECTED' ? 'Rejected' : 'Approved'}{by} {dateTime(r.decidedAt)}</Typography>
            )}
            {r.refundedAt && (
              <Typography variant="body2">Refunded{r.decidedAt === r.refundedAt ? by : ''} {dateTime(r.refundedAt)}</Typography>
            )}
            {r.status === 'WITHDRAWN' && <Typography variant="body2">Withdrawn by the customer</Typography>}
          </Paper>
        </Box>
      </Box>

      {dialog === 'approve' && (
        <NoteDialog ret={ret} useMutation={useApproveReturnMutation} title={`Approve return #${r.id}?`}
          intro="The customer is emailed that the return is approved, with your instructions."
          label="How to send the items back (optional)" helper="For example the address to post them to, and by when."
          confirmLabel="Approve return" onClose={() => setDialog(null)} onDone={() => done('Return approved, the customer is emailed')} />
      )}
      {dialog === 'reject' && (
        <NoteDialog ret={ret} useMutation={useRejectReturnMutation} title={`Reject return #${r.id}?`} required destructive
          intro="The customer is emailed that the return was not accepted, with your reason. They can ask again later."
          label="Reason shown to the customer" confirmLabel="Reject return"
          onClose={() => setDialog(null)} onDone={() => done('Return rejected, the customer is emailed')} />
      )}
      {dialog === 'refund' && (
        <RefundDialog ret={ret} onClose={() => setDialog(null)}
          onDone={(updated) => done(`${cash ? 'Refund recorded' : 'Refunded'}: ${money(updated.details.refund, updated.currency)}`)} />
      )}
      {toast}
    </>
  );
}
