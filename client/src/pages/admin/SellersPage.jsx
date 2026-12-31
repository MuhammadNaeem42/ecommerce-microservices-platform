import { useState } from 'react';
import { Link as RouterLink, useParams, useSearchParams } from 'react-router';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Chip from '@mui/material/Chip';
import VerifiedOutlined from '@mui/icons-material/VerifiedOutlined';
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
import TableContainer from '@mui/material/TableContainer';
import TableHead from '@mui/material/TableHead';
import TablePagination from '@mui/material/TablePagination';
import TableRow from '@mui/material/TableRow';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import SearchIcon from '@mui/icons-material/Search';
import { errorMessage, fieldErrors } from '../../api/api';
import {
  SHOP_STATUS, VERIFICATION, useDecideSellerMutation, useGetAdminSellerCountsQuery, useGetAdminSellerQuery, useGetAdminSellersQuery,
} from '../../api/sellerApi';
import { STORE_NAME } from '../../config';
import { dateTime, shortDate } from '../../utils/format';
import ShopDocuments from '../../components/ShopDocuments';
import { imageSrc } from '../../config';
import { PageHeader, StatTile } from './common';
import { useDebounced, useToast } from './helpers';

export function ShopStatusChip({ status }) {
  const s = SHOP_STATUS[status] ?? { admin: status, color: 'default' };
  return <Chip component="span" size="small" label={s.admin} color={s.color} />;
}

export default function SellersPage() {
  const [params, setParams] = useSearchParams();
  const [q, setQ] = useState(params.get('q') ?? '');
  const query = useDebounced(q.trim());
  const status = params.get('status') ?? '';
  const page = Number(params.get('page') ?? 0);
  const size = Number(params.get('size') ?? 25);
  const { data, isFetching, error } = useGetAdminSellersQuery({ q: query, status, page, size }, { pollingInterval: 60000 });
  const { data: counts } = useGetAdminSellerCountsQuery(undefined, { pollingInterval: 60000 });

  const update = (changes) => {
    const next = new URLSearchParams(params);
    Object.entries(changes).forEach(([k, v]) => (v === undefined || v === '' ? next.delete(k) : next.set(k, String(v))));
    if (!('page' in changes)) next.delete('page');
    setParams(next, { replace: true });
  };
  const tile = (key, value, label, note) => (
    <StatTile label={label} value={counts?.[key]} note={note} component={RouterLink} to={`/admin/sellers?status=${value}`} />
  );

  return (
    <>
      <PageHeader title="Sellers"
        description="Marketplace shops. Anyone with an account can apply; a shop's products go on sale only once you approve it, and suspending a shop hides them again." />
      <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: 'repeat(3, 1fr)' }, gap: 2, mb: 3 }}>
        {tile('pending', 'PENDING', 'Waiting for you', 'Approve or reject')}
        {tile('approved', 'APPROVED', 'Open shops', 'Selling now')}
        {tile('suspended', 'SUSPENDED', 'Suspended', 'Products hidden')}
      </Box>
      <Box sx={{ display: 'flex', gap: 2, mb: 2, flexWrap: 'wrap' }}>
        <TextField placeholder="Shop name, username or email" value={q}
          onChange={(e) => { setQ(e.target.value); update({ q: e.target.value }); }} sx={{ flex: 1, minWidth: 240, maxWidth: 400 }}
          slotProps={{ input: { startAdornment: <InputAdornment position="start"><SearchIcon fontSize="small" /></InputAdornment> } }} />
        <TextField select label="Status" value={status} onChange={(e) => update({ status: e.target.value })} sx={{ width: 200 }}>
          <MenuItem value="">Any</MenuItem>
          {Object.entries(SHOP_STATUS).map(([key, s]) => <MenuItem key={key} value={key}>{s.admin}</MenuItem>)}
        </TextField>
      </Box>
      {error && <Alert severity="error" sx={{ mb: 2 }}>{errorMessage(error)}</Alert>}
      <Paper variant="outlined" sx={{ opacity: isFetching && !data ? 0.7 : 1 }}>
        <TableContainer>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell>Shop</TableCell>
                <TableCell>Seller</TableCell>
                <TableCell>Status</TableCell>
                <TableCell>Applied</TableCell>
                <TableCell>Decided</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {data?.items.map((s) => (
                <TableRow key={s.id} hover sx={{ verticalAlign: 'top' }}>
                  <TableCell>
                    <Link component={RouterLink} to={`/admin/sellers/${s.id}`} sx={{ fontWeight: 600 }}>{s.name}</Link>
                    <Typography variant="body2" sx={{ color: 'text.secondary' }}>/shops/{s.slug}</Typography>
                  </TableCell>
                  <TableCell sx={{ wordBreak: 'break-word', maxWidth: 280 }}>
                    {s.ownerUsername}
                    <Typography variant="body2" sx={{ color: 'text.secondary' }}>{s.contactEmail}</Typography>
                  </TableCell>
                  <TableCell sx={{ whiteSpace: 'nowrap' }}>
                    <ShopStatusChip status={s.status} />
                    {s.verification === 'VERIFIED' && (
                      <VerifiedOutlined color="success" titleAccess="Verified" sx={{ fontSize: '1.1rem', ml: 0.75, verticalAlign: 'middle' }} />
                    )}
                    {s.verification === 'SUBMITTED' && <Chip size="small" label="Documents to check" color="warning" variant="outlined" sx={{ ml: 0.75 }} />}
                  </TableCell>
                  <TableCell sx={{ whiteSpace: 'nowrap' }}>{shortDate(s.createdAt)}</TableCell>
                  <TableCell sx={{ whiteSpace: 'nowrap' }}>{s.decidedAt ? shortDate(s.decidedAt) : '–'}</TableCell>
                </TableRow>
              ))}
              {data?.items.length === 0 && (
                <TableRow>
                  <TableCell colSpan={5} sx={{ py: 4, textAlign: 'center', color: 'text.secondary' }}>
                    {query || status ? 'No shops match.' : `No applications yet. People apply from the "Sell on ${STORE_NAME}" page in the store.`}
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

// ---- one shop ----

const ACTIONS = {
  approve: { title: 'Approve this shop?', confirm: 'Approve', done: 'Shop approved',
    intro: 'The seller can add products right away, and they go on sale under the shop’s name. The seller is emailed.' },
  reject: { title: 'Reject this application?', confirm: 'Reject', done: 'Application rejected', reason: true, destructive: true,
    intro: 'The seller is emailed your reason and can change the application and send it again.' },
  suspend: { title: 'Suspend this shop?', confirm: 'Suspend', done: 'Shop suspended', reason: true, destructive: true,
    intro: 'Its products are hidden from the store at once, and the seller can no longer change them. The seller is emailed your reason. Reinstating the shop puts back what it had on sale.' },
  reinstate: { title: 'Reinstate this shop?', confirm: 'Reinstate', done: 'Shop reinstated',
    intro: 'The products it had on sale go back in the store, and the seller can manage them again. The seller is emailed.' },
  verify: { title: 'Verify this shop?', confirm: 'Verify', done: 'Shop verified',
    intro: 'Only once you have checked that the documents match the shop and the person running it. The shop gets the Verified badge and can be paid out. The seller is emailed.' },
  'verification/reject': { title: 'Send the documents back?', confirm: 'Send back', done: 'Documents sent back', reason: true, destructive: true,
    intro: 'The seller is emailed your reason, and can fix the documents and send them again.' },
};

function DecisionDialog({ action, shop, onClose, onDone }) {
  const a = ACTIONS[action];
  const [decide, { error, isLoading }] = useDecideSellerMutation();
  const [reason, setReason] = useState('');
  const [touched, setTouched] = useState(false);
  const missing = a.reason && !reason.trim();
  const server = fieldErrors(error);
  const submit = async (e) => {
    e.preventDefault();
    setTouched(true);
    if (missing) return;
    const result = await decide({ id: shop.id, action, reason: a.reason ? reason.trim() : undefined });
    if (!result.error) onDone(a.done);
  };
  return (
    <Dialog open onClose={isLoading ? undefined : onClose} maxWidth="sm" fullWidth>
      <Box component="form" noValidate onSubmit={submit}>
        <DialogTitle>{a.title}</DialogTitle>
        <DialogContent sx={{ display: 'grid', gap: 2 }}>
          <DialogContentText>{a.intro}</DialogContentText>
          {a.reason && (
            <TextField label="Reason" value={reason} onChange={(e) => setReason(e.target.value)} multiline minRows={3} required autoFocus
              slotProps={{ htmlInput: { maxLength: 500 } }} error={Boolean((touched && missing) || server.reason)}
              helperText={(touched && missing ? 'Tell the seller why' : server.reason) ?? 'The seller sees this in the email and when they next sign in.'} />
          )}
          {error && !server.reason && <Alert severity="error">{errorMessage(error)}</Alert>}
        </DialogContent>
        <DialogActions sx={{ px: 3, pb: 2 }}>
          <Button onClick={onClose} disabled={isLoading}>Cancel</Button>
          <Button type="submit" variant="contained" color={a.destructive ? 'error' : 'primary'} disabled={isLoading}>
            {isLoading ? 'Saving…' : a.confirm}
          </Button>
        </DialogActions>
      </Box>
    </Dialog>
  );
}

function Row({ label, children }) {
  return (
    <>
      <Typography component="dt" sx={{ color: 'text.secondary' }}>{label}</Typography>
      <Typography component="dd" sx={{ m: 0, mb: { xs: 1, sm: 0 }, wordBreak: 'break-word' }}>{children}</Typography>
    </>
  );
}

export function SellerDetailPage() {
  const { id } = useParams();
  const { data: shop, isLoading, error } = useGetAdminSellerQuery(id, { pollingInterval: 15000 });
  const [dialog, setDialog] = useState(null);
  const [toast, showToast] = useToast();
  if (isLoading) return <Skeleton variant="rectangular" height={420} />;
  if (error) return <Alert severity="error">{error.status === 404 ? 'Shop not found.' : errorMessage(error)}</Alert>;
  const s = shop;
  const v = s.verification ?? { status: 'NONE', documents: [] };
  return (
    <>
      <Button component={RouterLink} to="/admin/sellers" sx={{ ml: -1, mb: 1 }}>All sellers</Button>
      <PageHeader
        title={s.name}
        description={<><ShopStatusChip status={s.status} /> Applied {dateTime(s.createdAt)} by {s.ownerUsername}.</>}
        actions={<>
          {s.status === 'PENDING' && <>
            <Button color="error" onClick={() => setDialog('reject')}>Reject</Button>
            <Button variant="contained" onClick={() => setDialog('approve')}>Approve</Button>
          </>}
          {s.status === 'APPROVED' && <Button color="error" variant="outlined" onClick={() => setDialog('suspend')}>Suspend</Button>}
          {s.status === 'SUSPENDED' && <Button variant="contained" onClick={() => setDialog('reinstate')}>Reinstate</Button>}
        </>}
      />
      {!s.catalogUpToDate && (
        <Alert severity="info" sx={{ mb: 3 }}>
          The catalog hasn't heard of the latest change yet. It is retried every few seconds; until then the shop&apos;s products show as they were.
        </Alert>
      )}
      <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', lg: '1fr 340px' }, gap: 3, alignItems: 'start' }}>
        <Paper variant="outlined" sx={{ p: 3 }}>
          <Typography variant="h4" component="h2" sx={{ mb: 2 }}>Application</Typography>
          <Box component="dl" sx={{ m: 0, display: 'grid', gridTemplateColumns: { sm: '170px 1fr' }, gap: 1 }}>
            <Row label="Shop name">{s.name}</Row>
            <Row label="Shop page">/shops/{s.slug}</Row>
            <Row label="About"><Box component="span" sx={{ whiteSpace: 'pre-line' }}>{s.description || 'Nothing given.'}</Box></Row>
            <Row label="Seller's account">{s.ownerUsername}{s.ownerUserId ? ` (user #${s.ownerUserId})` : ''}</Row>
            <Row label="Contact email"><Link href={`mailto:${s.contactEmail}`}>{s.contactEmail}</Link></Row>
            <Row label="Last changed">{dateTime(s.updatedAt)}</Row>
          </Box>
          <Typography variant="h4" component="h2" sx={{ mt: 4, mb: 2 }}>Shop page</Typography>
          <Box component="dl" sx={{ m: 0, display: 'grid', gridTemplateColumns: { sm: '170px 1fr' }, gap: 1 }}>
            <Row label="Logo">{s.logoUrl
              ? <Box component="img" src={imageSrc(s.logoUrl)} alt="Logo" sx={{ width: 64, height: 64, objectFit: 'cover', borderRadius: 1, border: 1, borderColor: 'divider' }} />
              : 'None'}</Row>
            <Row label="Banner">{s.bannerUrl
              ? <Box component="img" src={imageSrc(s.bannerUrl)} alt="Banner" sx={{ width: '100%', maxWidth: 360, aspectRatio: '4 / 1', objectFit: 'cover', borderRadius: 1 }} />
              : 'None'}</Row>
            <Row label="Shipping policy"><Box component="span" sx={{ whiteSpace: 'pre-line' }}>{s.shippingPolicy || 'None given.'}</Box></Row>
            <Row label="Return policy"><Box component="span" sx={{ whiteSpace: 'pre-line' }}>{s.returnPolicy || 'None given.'}</Box></Row>
            <Row label="Holiday">{s.onHoliday
              ? `On holiday${s.holidayBackOn ? ` until ${s.holidayBackOn}` : ''}: its products are hidden.${s.holidayMessage ? ` "${s.holidayMessage}"` : ''}`
              : 'Not on holiday'}</Row>
          </Box>
        </Paper>
        <Box sx={{ display: 'grid', gap: 3 }}>
          <Paper variant="outlined" sx={{ p: 3 }}>
            <Typography variant="h4" component="h2" sx={{ mb: 1 }}>Decision</Typography>
            {s.decidedAt ? (
              <Typography>{SHOP_STATUS[s.status]?.admin} {dateTime(s.decidedAt)}{s.decidedBy ? ` by ${s.decidedBy}` : ''}.</Typography>
            ) : <Typography sx={{ color: 'text.secondary' }}>Waiting for you.</Typography>}
            {s.statusNote && <Typography sx={{ mt: 1 }}>Reason given: {s.statusNote}</Typography>}
          </Paper>
          <Paper variant="outlined" sx={{ p: 3, display: 'grid', gap: 1.5 }} component="section" aria-labelledby="verification-heading">
            <Box sx={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 1 }}>
              <Typography id="verification-heading" variant="h4" component="h2">Verification</Typography>
              <Chip size="small" label={VERIFICATION[v.status].label} color={VERIFICATION[v.status].color} />
            </Box>
            {v.status === 'NONE' && <Typography sx={{ color: 'text.secondary' }}>No documents sent yet. Shops need verifying to be paid out.</Typography>}
            {v.status === 'SUBMITTED' && <Typography>Waiting for you: check the documents match the shop and its owner.</Typography>}
            {v.decidedAt && v.status !== 'SUBMITTED' && (
              <Typography>{VERIFICATION[v.status].label} {dateTime(v.decidedAt)}{s.verificationDecidedBy ? ` by ${s.verificationDecidedBy}` : ''}.</Typography>
            )}
            {v.note && v.status === 'REJECTED' && <Typography>Reason given: {v.note}</Typography>}
            <ShopDocuments documents={v.documents} path={(d) => `seller/admin/sellers/${s.id}/documents/${d.id}/file`} />
            {v.status === 'SUBMITTED' && (
              <Box sx={{ display: 'flex', gap: 1, flexWrap: 'wrap' }}>
                <Button variant="contained" onClick={() => setDialog('verify')}>Verify</Button>
                <Button color="error" onClick={() => setDialog('verification/reject')}>Send back</Button>
              </Box>
            )}
          </Paper>
          <Paper variant="outlined" sx={{ p: 3, display: 'grid', gap: 1, justifyItems: 'start' }}>
            <Typography variant="h4" component="h2">Products and orders</Typography>
            <Button component={RouterLink} to={`/admin/products?seller=${s.id}`} sx={{ ml: -1 }}>See this shop’s products</Button>
            <Button component={RouterLink} to={`/admin/orders?seller=${s.id}`} sx={{ ml: -1 }}>See orders with its items</Button>
            <Button component={RouterLink} to={`/admin/finance/sellers/${s.id}`} sx={{ ml: -1 }}>Balance and payouts</Button>
            {s.status === 'APPROVED' && <Button component={RouterLink} to={`/shops/${s.slug}`} sx={{ ml: -1 }}>Open the shop page</Button>}
          </Paper>
        </Box>
      </Box>
      {dialog && <DecisionDialog action={dialog} shop={s} onClose={() => setDialog(null)} onDone={(m) => { setDialog(null); showToast(m); }} />}
      {toast}
    </>
  );
}
