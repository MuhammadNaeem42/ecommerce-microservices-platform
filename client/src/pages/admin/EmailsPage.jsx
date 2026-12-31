import { useState } from 'react';
import { Link as RouterLink, useSearchParams } from 'react-router';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Chip from '@mui/material/Chip';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogTitle from '@mui/material/DialogTitle';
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
import Typography from '@mui/material/Typography';
import SearchIcon from '@mui/icons-material/Search';
import { useGetEmailQuery, useGetEmailSummaryQuery, useGetEmailsQuery, useRetryEmailMutation } from '../../api/notificationsApi';
import { errorMessage } from '../../api/api';
import { dateTime } from '../../utils/format';
import { PageHeader, StatTile } from './common';
import { useDebounced, useToast } from './helpers';

const KIND = {
  ORDER_PLACED: 'Order confirmed',
  ORDER_SHIPPED: 'Order shipped',
  ORDER_DELIVERED: 'Order delivered',
  ORDER_CANCELLED: 'Order cancelled',
  PASSWORD_RESET: 'Password reset',
  RETURN_APPROVED: 'Return approved',
  RETURN_REJECTED: 'Return rejected',
  RETURN_REFUNDED: 'Return refunded',
  BACK_IN_STOCK: 'Back in stock',
  LOW_STOCK: 'Low stock (staff)',
  SELLER_APPLIED: 'Seller applied (staff)',
  SELLER_APPROVED: 'Shop approved',
  SELLER_REJECTED: 'Shop rejected',
  SELLER_SUSPENDED: 'Shop suspended',
  SELLER_REINSTATED: 'Shop reinstated',
  ORDER_PACKAGE_SHIPPED: 'Package shipped',
  ORDER_PACKAGE_REJECTED: 'Package rejected',
  SELLER_NEW_ORDER: 'New order (seller)',
  SELLER_ORDER_CANCELLED: 'Order cancelled (seller)',
  PAYOUT_REQUESTED: 'Payout request (staff)',
  SELLER_VERIFICATION_SUBMITTED: 'Documents to check (staff)',
  SELLER_VERIFIED: 'Shop verified (seller)',
  SELLER_VERIFICATION_REJECTED: 'Documents sent back (seller)',
  PAYOUT_PAID: 'Payout paid (seller)',
  PAYOUT_REJECTED: 'Payout rejected (seller)',
};
const STATUS = {
  PENDING: { label: 'Waiting', color: 'default' },
  SENT: { label: 'Sent', color: 'success' },
  FAILED: { label: 'Failed', color: 'error' },
  EXPIRED: { label: 'Expired', color: 'warning' },
};

/** "order-12" links to the order (return emails point at their order too), "product-5" to the product, "shop-3" to the shop. */
function Reference({ value }) {
  const order = /^order-(\d+)$/.exec(value ?? '');
  if (order) return <Link component={RouterLink} to={`/admin/orders/${order[1]}`}>Order #{order[1]}</Link>;
  const product = /^product-(\d+)$/.exec(value ?? '');
  if (product) return <Link component={RouterLink} to={`/admin/products/${product[1]}`}>Product #{product[1]}</Link>;
  const shop = /^shop-(\d+)$/.exec(value ?? '');
  if (shop) return <Link component={RouterLink} to={`/admin/sellers/${shop[1]}`}>Shop #{shop[1]}</Link>;
  return null;
}

function MailServerNote({ summary }) {
  if (!summary) return null;
  if (!summary.mailServerConfigured) {
    return (
      <Alert severity="warning" sx={{ mb: 2 }}>
        No mail server is set up, so emails wait here unsent. Set SMTP_HOST and the other SMTP settings in .env, then
        restart the notification service; waiting emails go out then (password reset links expire after 30 minutes).
      </Alert>
    );
  }
  if (summary.testMailbox) {
    return (
      <Alert severity="info" sx={{ mb: 2 }}>
        Emails go to the Mailpit test mailbox, so customers don't receive them. Read them at http://localhost:8025 on
        the server. To email customers, set the SMTP settings in .env from your mail provider.
      </Alert>
    );
  }
  return null;
}

function EmailDialog({ id, onClose, onRetry, retrying }) {
  const { data: email, error } = useGetEmailQuery(id, { skip: id == null });
  const canRetry = email?.status === 'FAILED' && email.kind !== 'PASSWORD_RESET';
  return (
    <Dialog open={id != null} onClose={onClose} maxWidth="md" fullWidth>
      <DialogTitle>{email?.subject ?? 'Email'}</DialogTitle>
      <DialogContent dividers>
        {error && <Alert severity="error">{errorMessage(error)}</Alert>}
        {email && (
          <>
            <Box component="dl" sx={{ display: 'grid', gridTemplateColumns: 'max-content 1fr', columnGap: 2, rowGap: 0.5, m: 0, mb: 2,
              '& dt': { color: 'text.secondary' }, '& dd': { m: 0 } }}>
              <dt>To</dt><dd>{email.recipient}</dd>
              <dt>Type</dt><dd>{KIND[email.kind] ?? email.kind}</dd>
              <dt>Status</dt>
              <dd>
                {STATUS[email.status]?.label ?? email.status}
                {email.sentAt ? `, ${dateTime(email.sentAt)}` : ''}
                {email.attempts > 0 && email.status !== 'SENT' ? ` after ${email.attempts} ${email.attempts === 1 ? 'try' : 'tries'}` : ''}
              </dd>
              <dt>Queued</dt><dd>{dateTime(email.createdAt)}</dd>
              {email.reference && <><dt>About</dt><dd><Reference value={email.reference} /></dd></>}
              {email.lastError && <><dt>Last error</dt><dd>{email.lastError}</dd></>}
            </Box>
            <Paper variant="outlined" component="pre"
              sx={{ p: 2, m: 0, whiteSpace: 'pre-wrap', wordBreak: 'break-word', fontFamily: 'inherit', fontSize: '0.875rem', bgcolor: 'background.default' }}>
              {email.text}
            </Paper>
          </>
        )}
      </DialogContent>
      <DialogActions>
        {canRetry && <Button onClick={() => onRetry(email)} disabled={retrying}>{retrying ? 'Sending…' : 'Send again'}</Button>}
        <Button variant="contained" onClick={onClose}>Close</Button>
      </DialogActions>
    </Dialog>
  );
}

export default function EmailsPage() {
  const [params, setParams] = useSearchParams();
  const [q, setQ] = useState(params.get('q') ?? '');
  const query = useDebounced(q.trim());
  const status = params.get('status') ?? '';
  const page = Number(params.get('page') ?? 0);
  const size = Number(params.get('size') ?? 25);
  const { data, isFetching, error } = useGetEmailsQuery({ q: query, status, page, size }, { pollingInterval: 15000 });
  const { data: summary } = useGetEmailSummaryQuery(undefined, { pollingInterval: 15000 });
  const [retry, { isLoading: retrying }] = useRetryEmailMutation();
  const [openId, setOpenId] = useState(null);
  const [toast, showToast] = useToast();

  const update = (changes) => {
    const next = new URLSearchParams(params);
    Object.entries(changes).forEach(([k, v]) => (v === undefined || v === '' ? next.delete(k) : next.set(k, String(v))));
    if (!('page' in changes)) next.delete('page');
    setParams(next, { replace: true });
  };

  const sendAgain = async (email) => {
    const result = await retry(email.id);
    if (result.error) showToast(errorMessage(result.error), 'error');
    else showToast(`Sending again to ${email.recipient}`);
  };

  const tile = (key, label, note) => (
    <StatTile label={label} value={summary?.[key]} note={note} component={RouterLink}
      to={`/admin/emails?status=${key.toUpperCase()}`} />
  );

  return (
    <>
      <PageHeader title="Emails"
        description={`Order confirmations, shipping and cancellation notices, return decisions, and password reset links${summary?.from ? `, sent from ${summary.from}` : ''}. Failed emails are retried for about four hours.`} />
      <MailServerNote summary={summary} />
      <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr 1fr', md: 'repeat(4, 1fr)' }, gap: 2, mb: 3 }}>
        {tile('sent', 'Sent')}
        {tile('pending', 'Waiting', 'Going out, or retrying')}
        {tile('failed', 'Failed', 'Gave up after retries')}
        {tile('expired', 'Expired', "Reset links that couldn't go out in time")}
      </Box>
      <Box sx={{ display: 'flex', gap: 2, mb: 2, flexWrap: 'wrap' }}>
        <TextField placeholder="Email address or subject" value={q}
          onChange={(e) => { setQ(e.target.value); update({ q: e.target.value }); }} sx={{ flex: 1, minWidth: 240, maxWidth: 400 }}
          slotProps={{ input: { startAdornment: <InputAdornment position="start"><SearchIcon fontSize="small" /></InputAdornment> } }} />
        <TextField select label="Status" value={status} onChange={(e) => update({ status: e.target.value })} sx={{ width: 160 }}>
          <MenuItem value="">Any</MenuItem>
          {Object.entries(STATUS).map(([value, s]) => <MenuItem key={value} value={value}>{s.label}</MenuItem>)}
        </TextField>
      </Box>
      {error && <Alert severity="error" sx={{ mb: 2 }}>{errorMessage(error)}</Alert>}
      <Paper variant="outlined" sx={{ opacity: isFetching && !data ? 0.7 : 1 }}>
        <TableContainer>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell>Email</TableCell>
                <TableCell>To</TableCell>
                <TableCell>About</TableCell>
                <TableCell>Status</TableCell>
                <TableCell>Queued</TableCell>
                <TableCell align="right" />
              </TableRow>
            </TableHead>
            <TableBody>
              {data?.items.map((m) => (
                <TableRow key={m.id} hover sx={{ verticalAlign: 'top' }}>
                  <TableCell sx={{ maxWidth: 340 }}>
                    <Link component="button" type="button" onClick={() => setOpenId(m.id)} sx={{ fontWeight: 600, textAlign: 'left' }}>{m.subject}</Link>
                    <Typography variant="body2" sx={{ color: 'text.secondary' }}>{KIND[m.kind] ?? m.kind}</Typography>
                  </TableCell>
                  <TableCell sx={{ wordBreak: 'break-all' }}>{m.recipient}</TableCell>
                  <TableCell sx={{ whiteSpace: 'nowrap' }}><Reference value={m.reference} /></TableCell>
                  <TableCell sx={{ maxWidth: 260 }}>
                    <Chip size="small" label={STATUS[m.status]?.label ?? m.status} color={STATUS[m.status]?.color ?? 'default'} />
                    {m.lastError && m.status !== 'SENT' && (
                      <Typography variant="body2" sx={{ color: 'text.secondary', mt: 0.5 }}>{m.lastError}</Typography>
                    )}
                  </TableCell>
                  <TableCell sx={{ whiteSpace: 'nowrap' }}>{dateTime(m.createdAt)}</TableCell>
                  <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                    {m.status === 'FAILED' && m.kind !== 'PASSWORD_RESET' && (
                      <Button size="small" onClick={() => sendAgain(m)} disabled={retrying}>Send again</Button>
                    )}
                  </TableCell>
                </TableRow>
              ))}
              {data?.items.length === 0 && (
                <TableRow>
                  <TableCell colSpan={6} sx={{ py: 4, textAlign: 'center', color: 'text.secondary' }}>
                    {query || status ? 'No emails match.' : 'No emails yet. Customers get one when they place an order or ask to reset their password.'}
                  </TableCell>
                </TableRow>
              )}
            </TableBody>
          </Table>
        </TableContainer>
        <TablePagination component="div" count={data?.total ?? 0} page={page} rowsPerPage={size} rowsPerPageOptions={[25, 50]}
          onPageChange={(_e, p) => update({ page: p || undefined })} onRowsPerPageChange={(e) => update({ size: e.target.value })} />
      </Paper>
      <EmailDialog id={openId} onClose={() => setOpenId(null)} retrying={retrying}
        onRetry={async (email) => { await sendAgain(email); setOpenId(null); }} />
      {toast}
    </>
  );
}
