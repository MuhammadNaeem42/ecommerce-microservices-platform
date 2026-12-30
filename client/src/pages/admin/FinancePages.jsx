import { useState } from 'react';
import { Link as RouterLink, useParams, useSearchParams } from 'react-router';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogContentText from '@mui/material/DialogContentText';
import DialogTitle from '@mui/material/DialogTitle';
import IconButton from '@mui/material/IconButton';
import Link from '@mui/material/Link';
import MenuItem from '@mui/material/MenuItem';
import Paper from '@mui/material/Paper';
import Skeleton from '@mui/material/Skeleton';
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
import Tooltip from '@mui/material/Tooltip';
import Typography from '@mui/material/Typography';
import ContentCopyOutlined from '@mui/icons-material/ContentCopyOutlined';
import DeleteOutlined from '@mui/icons-material/DeleteOutlined';
import { errorMessage, fieldErrors } from '../../api/api';
import { useGetTaxonomyQuery } from '../../api/catalogApi';
import {
  useAddAdjustmentMutation, useGetCommissionQuery, useGetFinanceSellerEntriesQuery, useGetFinanceSellerQuery,
  useGetFinanceSellerStatementQuery, useGetFinanceSellersQuery, useGetFinanceSummaryQuery, useGetPayoutQuery,
  useGetPayoutsQuery, useMarkPayoutPaidMutation, useRejectPayoutMutation, useRemoveCommissionRateMutation,
  useSetCommissionRateMutation,
} from '../../api/financeApi';
import { useGetAdminSellersQuery } from '../../api/sellerApi';
import { Amount, EntriesTable, PayoutChip, StatementPanel, WalletTiles } from '../../components/FinanceParts';
import { percent } from '../../utils/finance';
import { dateTime, money, shortDate } from '../../utils/format';
import { PageHeader, StatTile } from './common';
import { useDebounced, useToast } from './helpers';

const PAYOUT_TABS = [
  { value: 'REQUESTED', label: 'To pay' },
  { value: 'PAID', label: 'Paid' },
  { value: 'REJECTED', label: 'Rejected' },
  { value: 'CANCELLED', label: 'Cancelled' },
  { value: 'ALL', label: 'All' },
];

function PayoutsTable() {
  const [status, setStatus] = useState('REQUESTED');
  const [page, setPage] = useState(0);
  const { data, error } = useGetPayoutsQuery({ status, page, size: 20 }, { pollingInterval: 60000 });
  return (
    <Paper variant="outlined" component="section" aria-labelledby="payouts-heading">
      <Typography id="payouts-heading" variant="h4" component="h2" sx={{ p: 2, pb: 0 }}>Payouts</Typography>
      <Tabs value={status} onChange={(_e, v) => { setStatus(v); setPage(0); }} variant="scrollable" sx={{ px: 1, borderBottom: 1, borderColor: 'divider' }}>
        {PAYOUT_TABS.map((t) => <Tab key={t.value} value={t.value} label={t.label} />)}
      </Tabs>
      {error && <Alert severity="error" sx={{ m: 2 }}>{errorMessage(error)}</Alert>}
      <TableContainer>
        <Table size="small" aria-labelledby="payouts-heading">
          <TableHead>
            <TableRow>
              <TableCell>Payout</TableCell>
              <TableCell>Shop</TableCell>
              <TableCell align="right">Amount</TableCell>
              <TableCell>To</TableCell>
              <TableCell>Asked for</TableCell>
              <TableCell>Status</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {data?.items.length === 0 && (
              <TableRow>
                <TableCell colSpan={6} sx={{ color: 'text.secondary', py: 4, textAlign: 'center' }}>
                  {status === 'REQUESTED' ? 'No payouts to pay. Shops ask for them from their Finance page.' : 'None.'}
                </TableCell>
              </TableRow>
            )}
            {data?.items.map((p) => (
              <TableRow key={p.id} hover>
                <TableCell><Link component={RouterLink} to={`/admin/finance/payouts/${p.id}`} sx={{ fontWeight: 600 }}>#{p.id}</Link></TableCell>
                <TableCell>{p.shopName}</TableCell>
                <TableCell align="right">{money(p.amount, p.currency)}</TableCell>
                <TableCell>{p.bankName} {p.accountNumber}</TableCell>
                <TableCell sx={{ whiteSpace: 'nowrap' }}>{dateTime(p.requestedAt)}</TableCell>
                <TableCell><PayoutChip status={p.status} /></TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </TableContainer>
      {data && data.total > data.size && (
        <TablePagination component="div" count={data.total} page={page} rowsPerPage={20} rowsPerPageOptions={[20]}
          onPageChange={(_e, p) => setPage(p)} />
      )}
    </Paper>
  );
}

function BalancesTable() {
  const [q, setQ] = useState('');
  const query = useDebounced(q.trim());
  const { data: rows, error } = useGetFinanceSellersQuery(query);
  return (
    <Paper variant="outlined" component="section" aria-labelledby="balances-heading">
      <Box sx={{ p: 2, display: 'flex', flexWrap: 'wrap', gap: 2, alignItems: 'center', justifyContent: 'space-between' }}>
        <Typography id="balances-heading" variant="h4" component="h2">Shops' balances</Typography>
        <TextField size="small" label="Find a shop" value={q} onChange={(e) => setQ(e.target.value)} sx={{ width: { xs: '100%', sm: 260 } }} />
      </Box>
      {error && <Alert severity="error" sx={{ m: 2 }}>{errorMessage(error)}</Alert>}
      <TableContainer>
        <Table size="small" aria-labelledby="balances-heading">
          <TableHead>
            <TableRow>
              <TableCell>Shop</TableCell>
              <TableCell align="right">Available</TableCell>
              <TableCell align="right">On hold</TableCell>
              <TableCell>Payout asked for</TableCell>
              <TableCell>Last change</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {rows?.length === 0 && (
              <TableRow>
                <TableCell colSpan={5} sx={{ color: 'text.secondary', py: 4, textAlign: 'center' }}>
                  {query ? 'No shop matches.' : "No shop has earned anything yet. A shop's balance starts with its first delivered order."}
                </TableCell>
              </TableRow>
            )}
            {rows?.map((r) => (
              <TableRow key={r.sellerId} hover>
                <TableCell><Link component={RouterLink} to={`/admin/finance/sellers/${r.sellerId}`} sx={{ fontWeight: 600 }}>{r.shopName ?? `Shop #${r.sellerId}`}</Link></TableCell>
                <TableCell align="right"><Amount value={r.available} currency={r.currency} /></TableCell>
                <TableCell align="right"><Amount value={r.pending} currency={r.currency} /></TableCell>
                <TableCell>{r.openPayout ? <Link component={RouterLink} to={`/admin/finance/payouts/${r.openPayout.id}`}>{money(r.openPayout.amount, r.currency)}</Link> : '–'}</TableCell>
                <TableCell sx={{ whiteSpace: 'nowrap' }}>{shortDate(r.lastActivity)}</TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </TableContainer>
    </Paper>
  );
}

/** The marketplace's money at a glance: the store's commission, payouts to pay and what each shop is owed. */
export function AdminFinancePage() {
  const { data: s } = useGetFinanceSummaryQuery(30, { pollingInterval: 120000 });
  return (
    <>
      <PageHeader title="Finance"
        description="The commission the store keeps on shops' sales, what each shop is owed and the payouts to send them."
        actions={<Button variant="outlined" component={RouterLink} to="/admin/finance/commission">Commission rates</Button>} />
      <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', sm: 'repeat(2, 1fr)', lg: 'repeat(4, 1fr)' }, mb: 3 }}>
        <StatTile label="Commission, last 30 days" value={s ? money(s.commission, s.currency) : undefined}
          note={s ? `${money(s.commissionAllTime, s.currency)} in all` : undefined} />
        <StatTile label="Payouts to pay" value={s?.payoutsWaiting}
          note={s ? (s.payoutsWaiting ? `${money(s.payoutsWaitingAmount, s.currency)} in all` : 'Nothing waiting') : undefined} />
        <StatTile label="Owed to shops" value={s ? money(s.owedToSellers, s.currency) : undefined}
          note={s ? `Available now; ${Number(s.pendingForSellers) >= 0
            ? `${money(s.pendingForSellers, s.currency)} more on hold`
            : `orders on hold will take off ${money(-Number(s.pendingForSellers), s.currency)}`}` : undefined} />
        <StatTile label="Owed by shops" value={s ? money(s.owedBySellers, s.currency) : undefined}
          note="Commission on cash their couriers collected" />
      </Box>
      <Box sx={{ display: 'grid', gap: 3 }}>
        <PayoutsTable />
        <BalancesTable />
      </Box>
    </>
  );
}

function CopyButton({ text, label }) {
  const [copied, setCopied] = useState(false);
  return (
    <Tooltip title={copied ? 'Copied' : label}>
      <IconButton size="small" aria-label={label}
        onClick={async () => { try { await navigator.clipboard.writeText(text); setCopied(true); } catch { /* not allowed */ } }}>
        <ContentCopyOutlined fontSize="small" />
      </IconButton>
    </Tooltip>
  );
}

function DecideDialog({ payout, kind, onClose, onDone }) {
  const paid = kind === 'paid';
  const [reference, setReference] = useState('');
  const [note, setNote] = useState('');
  const [touched, setTouched] = useState(false);
  const [markPaid, paidState] = useMarkPayoutPaidMutation();
  const [reject, rejectState] = useRejectPayoutMutation();
  const state = paid ? paidState : rejectState;
  const problem = paid
    ? (reference.trim().length < 3 ? "Enter the transfer's reference (3 to 100 characters)." : null)
    : (note.trim().length < 3 ? 'Tell the shop why (3 to 500 characters).' : null);
  const submit = async () => {
    setTouched(true);
    if (problem) return;
    const result = paid
      ? await markPaid({ id: payout.id, body: { reference: reference.trim(), note: note.trim() || undefined } })
      : await reject({ id: payout.id, body: { reason: note.trim() } });
    if (!result.error) onDone(paid ? `Payout #${payout.id} marked paid` : `Payout #${payout.id} rejected`);
  };
  return (
    <Dialog open onClose={state.isLoading ? undefined : onClose} maxWidth="xs" fullWidth>
      <DialogTitle>{paid ? `Record ${money(payout.amount, payout.currency)} as paid` : `Reject payout #${payout.id}?`}</DialogTitle>
      <DialogContent sx={{ display: 'grid', gap: 2 }}>
        <DialogContentText>
          {paid
            ? `Only once you've sent it. ${payout.shopName} is emailed with the reference.`
            : `${money(payout.amount, payout.currency)} goes back on ${payout.shopName}'s balance, and the shop is emailed the reason.`}
        </DialogContentText>
        {paid && (
          <TextField label="Transfer reference" value={reference} onChange={(e) => setReference(e.target.value)} required autoFocus
            error={touched && Boolean(problem)} helperText={touched && problem ? problem : 'As shown by your bank.'}
            slotProps={{ htmlInput: { maxLength: 100 } }} />
        )}
        <TextField label={paid ? 'Note to the shop (optional)' : 'Reason shown to the shop'} value={note}
          onChange={(e) => setNote(e.target.value)} multiline minRows={2} required={!paid} autoFocus={!paid}
          error={!paid && touched && Boolean(problem)} helperText={!paid && touched && problem ? problem : ' '}
          slotProps={{ htmlInput: { maxLength: 500 } }} />
        {state.error && <Alert severity="error">{errorMessage(state.error)}</Alert>}
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose} disabled={state.isLoading}>Cancel</Button>
        <Button variant="contained" color={paid ? 'primary' : 'error'} onClick={submit} disabled={state.isLoading}>
          {paid ? (state.isLoading ? 'Saving…' : 'Mark paid') : (state.isLoading ? 'Rejecting…' : 'Reject payout')}
        </Button>
      </DialogActions>
    </Dialog>
  );
}

/** One payout: where to send it, then record it with the bank's reference (or reject it). */
export function AdminPayoutPage() {
  const { id } = useParams();
  const { data: p, isLoading, error } = useGetPayoutQuery(id);
  const [dialog, setDialog] = useState(null);
  const [toast, showToast] = useToast();
  if (isLoading) return <Skeleton variant="rectangular" height={360} />;
  if (error) return <Alert severity="error">{error.status === 404 ? 'Payout not found.' : errorMessage(error)}</Alert>;
  const waiting = p.status === 'REQUESTED';
  return (
    <>
      <Button component={RouterLink} to="/admin/finance" sx={{ ml: -1, mb: 1 }}>Finance</Button>
      <PageHeader title={`Payout #${p.id}`}
        description={`${money(p.amount, p.currency)} for ${p.shopName}, asked for ${dateTime(p.requestedAt)}${p.requestedBy ? ` by ${p.requestedBy}` : ''}.`}
        actions={waiting && (
          <>
            <Button variant="contained" onClick={() => setDialog('paid')}>Mark paid</Button>
            <Button variant="outlined" color="error" onClick={() => setDialog('reject')}>Reject</Button>
          </>
        )} />
      {waiting && (
        <Alert severity="info" sx={{ mb: 3 }}>
          Send {money(p.amount, p.currency)} by bank transfer to the account below, then record it here with the transfer's reference.
        </Alert>
      )}
      <Box sx={{ display: 'grid', gap: 3, gridTemplateColumns: { xs: '1fr', md: '1fr 1fr' }, alignItems: 'start' }}>
        <Paper variant="outlined" component="section" aria-labelledby="account-heading" sx={{ p: 2 }}>
          <Typography id="account-heading" variant="h4" component="h2" sx={{ mb: 1.5 }}>Pay to</Typography>
          <Box component="dl" sx={{ m: 0, display: 'grid', gridTemplateColumns: 'auto 1fr', rowGap: 1, columnGap: 2, alignItems: 'center' }}>
            <Typography component="dt" sx={{ color: 'text.secondary' }}>Name</Typography>
            <Typography component="dd" sx={{ m: 0 }}>{p.accountTitle}</Typography>
            <Typography component="dt" sx={{ color: 'text.secondary' }}>Bank</Typography>
            <Typography component="dd" sx={{ m: 0 }}>{p.bankName}</Typography>
            <Typography component="dt" sx={{ color: 'text.secondary' }}>Account</Typography>
            <Typography component="dd" sx={{ m: 0, fontFamily: 'monospace', fontSize: '1rem', display: 'flex', alignItems: 'center', gap: 0.5, wordBreak: 'break-all' }}>
              {p.accountNumber}<CopyButton text={p.accountNumber} label="Copy the account number" />
            </Typography>
            <Typography component="dt" sx={{ color: 'text.secondary' }}>Amount</Typography>
            <Typography component="dd" sx={{ m: 0, fontWeight: 650 }}>{money(p.amount, p.currency)}</Typography>
          </Box>
          <Typography variant="body2" sx={{ color: 'text.secondary', mt: 1.5 }}>
            The account the shop gave when it asked; later changes don't affect this payout.
          </Typography>
        </Paper>
        <Paper variant="outlined" component="section" aria-labelledby="status-heading" sx={{ p: 2 }}>
          <Box sx={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', mb: 1.5 }}>
            <Typography id="status-heading" variant="h4" component="h2">Status</Typography>
            <PayoutChip status={p.status} />
          </Box>
          {p.status === 'PAID' && <Typography>Paid {dateTime(p.decidedAt)} by {p.decidedBy}. Reference <strong>{p.transferReference}</strong>.</Typography>}
          {p.status === 'REJECTED' && <Typography>Rejected {dateTime(p.decidedAt)} by {p.decidedBy}: {p.note}</Typography>}
          {p.status === 'CANCELLED' && <Typography>Cancelled by the shop {dateTime(p.decidedAt)}.</Typography>}
          {waiting && <Typography sx={{ color: 'text.secondary' }}>Waiting for you. The amount is already off the shop's balance.</Typography>}
          {p.status === 'PAID' && p.note && <Typography sx={{ color: 'text.secondary', mt: 1 }}>Note: {p.note}</Typography>}
          <Button component={RouterLink} to={`/admin/finance/sellers/${p.sellerId}`} sx={{ mt: 1.5, ml: -1 }}>{p.shopName}'s balance</Button>
        </Paper>
      </Box>
      {dialog && <DecideDialog payout={p} kind={dialog} onClose={() => setDialog(null)} onDone={(m) => { setDialog(null); showToast(m); }} />}
      {toast}
    </>
  );
}

function AdjustmentDialog({ sellerId, shopName, currency, onClose, onDone }) {
  const [direction, setDirection] = useState('CREDIT');
  const [amount, setAmount] = useState('');
  const [reason, setReason] = useState('');
  const [touched, setTouched] = useState(false);
  const [add, { error, isLoading }] = useAddAdjustmentMutation();
  const server = fieldErrors(error);
  const value = Number(amount);
  const problems = {
    amount: !/^\d+(\.\d{1,2})?$/.test(amount.trim()) || value <= 0 ? 'Enter an amount, with at most 2 decimals.' : null,
    reason: reason.trim().length < 3 ? 'Give the reason (3 to 200 characters); the shop sees it.' : null,
  };
  const submit = async () => {
    setTouched(true);
    if (problems.amount || problems.reason) return;
    const result = await add({ id: sellerId, body: { direction, amount: value, reason: reason.trim() } });
    if (!result.error) onDone(direction === 'CREDIT' ? `${money(value, currency)} credited` : `${money(value, currency)} charged`);
  };
  return (
    <Dialog open onClose={isLoading ? undefined : onClose} maxWidth="xs" fullWidth>
      <DialogTitle>Adjust {shopName}'s balance</DialogTitle>
      <DialogContent sx={{ display: 'grid', gap: 1.5, pt: '8px !important' }}>
        <TextField select label="Kind" value={direction} onChange={(e) => setDirection(e.target.value)}>
          <MenuItem value="CREDIT">Credit: the store owes the shop</MenuItem>
          <MenuItem value="DEBIT">Charge: the shop owes the store</MenuItem>
        </TextField>
        <TextField label={`Amount (${currency.toUpperCase()})`} value={amount} onChange={(e) => setAmount(e.target.value)} inputMode="decimal"
          error={(touched && Boolean(problems.amount)) || Boolean(server.amount)} helperText={(touched && problems.amount) || server.amount || ' '} />
        <TextField label="Reason shown to the shop" value={reason} onChange={(e) => setReason(e.target.value)} multiline minRows={2}
          error={(touched && Boolean(problems.reason)) || Boolean(server.reason)} helperText={(touched && problems.reason) || server.reason || ' '}
          slotProps={{ htmlInput: { maxLength: 200 } }} />
        {error && !Object.keys(server).length && <Alert severity="error">{errorMessage(error)}</Alert>}
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose} disabled={isLoading}>Cancel</Button>
        <Button variant="contained" onClick={submit} disabled={isLoading}>{isLoading ? 'Saving…' : 'Save adjustment'}</Button>
      </DialogActions>
    </Dialog>
  );
}

/** One shop's money, as the store sees it. */
export function AdminSellerFinancePage() {
  const { id } = useParams();
  const { data, isLoading, error } = useGetFinanceSellerQuery(id);
  const [adjusting, setAdjusting] = useState(false);
  const [toast, showToast] = useToast();
  if (isLoading) return <Skeleton variant="rectangular" height={420} />;
  if (error) return <Alert severity="error">{error.status === 404 ? 'Shop not found.' : errorMessage(error)}</Alert>;
  const { wallet, rates } = data;
  const name = wallet.shopName ?? `Shop #${id}`;
  return (
    <>
      <Button component={RouterLink} to="/admin/finance" sx={{ ml: -1, mb: 1 }}>Finance</Button>
      <PageHeader title={name}
        description={`Balance, ledger and statements.${wallet.shopStatus === 'SUSPENDED' ? ' The shop is suspended: it can\'t ask for payouts.' : ''}`}
        actions={(
          <>
            <Button variant="outlined" component={RouterLink} to={`/admin/sellers/${id}`}>Shop</Button>
            <Button variant="contained" onClick={() => setAdjusting(true)}>Add adjustment</Button>
          </>
        )} />
      {wallet.openPayout && (
        <Alert severity="warning" sx={{ mb: 2 }}
          action={<Button color="inherit" size="small" component={RouterLink} to={`/admin/finance/payouts/${wallet.openPayout.id}`}>Open</Button>}>
          {name} asked for a payout of {money(wallet.openPayout.amount, wallet.currency)} on {shortDate(wallet.openPayout.requestedAt)}.
        </Alert>
      )}
      <WalletTiles wallet={wallet} />
      <Box sx={{ display: 'grid', gap: 3, mt: 3, gridTemplateColumns: { xs: '1fr', md: 'minmax(0, 2fr) minmax(260px, 1fr)' }, alignItems: 'start' }}>
        <Box sx={{ display: 'grid', gap: 3, minWidth: 0 }}>
          <EntriesTable useEntries={useGetFinanceSellerEntriesQuery} args={{ id }} showBy />
          <StatementPanel useStatement={useGetFinanceSellerStatementQuery} args={{ id }} csvPath={`finance/admin/finance/sellers/${id}/statement.csv`} />
        </Box>
        <Box sx={{ display: 'grid', gap: 3 }}>
          <Paper variant="outlined" sx={{ p: 2 }} component="section" aria-labelledby="bank-heading">
            <Typography id="bank-heading" variant="h4" component="h2" sx={{ mb: 1 }}>Bank account</Typography>
            {wallet.bankAccount ? (
              <>
                <Typography sx={{ fontWeight: 600 }}>{wallet.bankAccount.bankName}</Typography>
                <Typography>{wallet.bankAccount.accountTitle}</Typography>
                <Typography sx={{ color: 'text.secondary' }}>{wallet.bankAccount.accountNumber}</Typography>
                <Typography variant="body2" sx={{ color: 'text.secondary', mt: 1 }}>The full number shows on each payout to pay.</Typography>
              </>
            ) : <Typography sx={{ color: 'text.secondary' }}>Not added yet.</Typography>}
          </Paper>
          <Paper variant="outlined" sx={{ p: 2 }} component="section" aria-labelledby="rate-heading">
            <Typography id="rate-heading" variant="h4" component="h2" sx={{ mb: 1 }}>Commission</Typography>
            <Typography>{rates.shop != null ? `Agreed rate: ${percent(rates.shop)}` : `Standard and category rates (standard ${percent(rates.standard)})`}</Typography>
            <Button component={RouterLink} to="/admin/finance/commission" sx={{ mt: 1, ml: -1 }}>Change rates</Button>
          </Paper>
        </Box>
      </Box>
      {adjusting && <AdjustmentDialog sellerId={id} shopName={name} currency={wallet.currency}
        onClose={() => setAdjusting(false)} onDone={(m) => { setAdjusting(false); showToast(m); }} />}
      {toast}
    </>
  );
}

function RateForm({ label, onSave, busy, error, initial = '', children, submitLabel = 'Save' }) {
  const [rate, setRate] = useState(initial === '' ? '' : String(initial));
  const [touched, setTouched] = useState(false);
  const value = Number(rate);
  const problem = !/^\d{1,3}(\.\d{1,2})?$/.test(rate.trim()) || value > 100 ? 'A percentage from 0 to 100, at most 2 decimals.' : null;
  const server = fieldErrors(error);
  return (
    <Box component="form" noValidate sx={{ display: 'flex', flexWrap: 'wrap', gap: 1.5, alignItems: 'flex-start' }}
      onSubmit={async (e) => {
        e.preventDefault();
        setTouched(true);
        if (problem) return;
        if (await onSave(value)) setTouched(false);
      }}>
      {children}
      <TextField size="small" label={label} value={rate} onChange={(e) => setRate(e.target.value)} inputMode="decimal" sx={{ width: 140 }}
        error={(touched && Boolean(problem)) || Boolean(server.rate)} helperText={(touched && problem) || server.rate || ' '}
        slotProps={{ input: { endAdornment: <Typography sx={{ color: 'text.secondary' }}>%</Typography> } }} />
      <Button type="submit" variant="outlined" disabled={busy} sx={{ mt: 0.25 }}>{busy ? 'Saving…' : submitLabel}</Button>
    </Box>
  );
}

function RatesTable({ title, rows, scope, empty, onRemove, busy }) {
  return (
    <TableContainer>
      <Table size="small" aria-label={title}>
        <TableHead>
          <TableRow>
            <TableCell>{scope === 'categories' ? 'Category' : 'Shop'}</TableCell>
            <TableCell align="right">Rate</TableCell>
            <TableCell>Since</TableCell>
            <TableCell align="right"><span style={{ position: 'absolute', clip: 'rect(0 0 0 0)' }}>Remove</span></TableCell>
          </TableRow>
        </TableHead>
        <TableBody>
          {rows.length === 0 && <TableRow><TableCell colSpan={4} sx={{ color: 'text.secondary' }}>{empty}</TableCell></TableRow>}
          {rows.map((r) => (
            <TableRow key={r.id}>
              <TableCell>{r.name}</TableCell>
              <TableCell align="right">{percent(r.rate)}</TableCell>
              <TableCell>{shortDate(r.since)}</TableCell>
              <TableCell align="right">
                <IconButton size="small" aria-label={`Remove the rate for ${r.name}`} disabled={busy} onClick={() => onRemove(scope, r)}>
                  <DeleteOutlined fontSize="small" />
                </IconButton>
              </TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
    </TableContainer>
  );
}

/** The store's commission: a standard rate, rates for some categories and rates agreed with some shops. */
export function AdminCommissionPage() {
  const { data, isLoading, error } = useGetCommissionQuery();
  const { data: categories = [] } = useGetTaxonomyQuery('categories');
  const { data: shops } = useGetAdminSellersQuery({ status: 'APPROVED', size: 100 });
  const [set, setState] = useSetCommissionRateMutation();
  const [remove, removeState] = useRemoveCommissionRateMutation();
  const [params] = useSearchParams();
  const [categoryId, setCategoryId] = useState('');
  const [shopId, setShopId] = useState(params.get('shop') ?? '');
  const [toast, showToast] = useToast();
  if (isLoading) return <Skeleton variant="rectangular" height={420} />;
  if (error) return <Alert severity="error">{errorMessage(error)}</Alert>;
  const save = async (scope, id, rate, name, message) => {
    const result = await set({ scope, id, body: { rate, name } });
    if (!result.error) showToast(message);
    return !result.error;
  };
  const onRemove = async (scope, r) => {
    const result = await remove({ scope, id: r.id });
    showToast(result.error ? errorMessage(result.error) : `${r.name} now uses the ${scope === 'sellers' ? 'category and standard rates' : 'standard rate'}`,
      result.error ? 'error' : 'success');
  };
  const shopList = shops?.items ?? [];
  return (
    <>
      <Button component={RouterLink} to="/admin/finance" sx={{ ml: -1, mb: 1 }}>Finance</Button>
      <PageHeader title="Commission rates"
        description="The share of each item's price the store keeps when a shop's order is delivered. A shop's own rate wins, then its product's category, then the standard rate. Changes apply to orders placed from now on." />
      {setState.error && <Alert severity="error" sx={{ mb: 2 }}>{errorMessage(setState.error)}</Alert>}
      <Box sx={{ display: 'grid', gap: 3 }}>
        <Paper variant="outlined" sx={{ p: 2 }} component="section" aria-labelledby="standard-heading">
          <Typography id="standard-heading" variant="h4" component="h2">Standard rate</Typography>
          <Typography sx={{ color: 'text.secondary', mb: 2 }}>
            Now {percent(data.standard.rate)}{data.standard.since ? `, since ${shortDate(data.standard.since)}` : ''}.
          </Typography>
          <RateForm key={`standard-${data.standard.rate}`} label="Standard rate" initial={data.standard.rate} busy={setState.isLoading}
            onSave={(rate) => save('standard', null, rate, null, `Standard rate set to ${rate}%`)} />
        </Paper>

        <Paper variant="outlined" sx={{ p: 2 }} component="section" aria-labelledby="categories-heading">
          <Typography id="categories-heading" variant="h4" component="h2" sx={{ mb: 1 }}>By category</Typography>
          <RatesTable title="Rates by category" rows={data.categories} scope="categories" empty="None: every category uses the standard rate."
            onRemove={onRemove} busy={removeState.isLoading} />
          <Box sx={{ mt: 2 }}>
            <RateForm label="Rate" busy={setState.isLoading} submitLabel="Set rate"
              onSave={(rate) => {
                const c = categories.find((x) => String(x.id) === String(categoryId));
                if (!c) { showToast('Choose a category first.', 'error'); return false; }
                return save('categories', c.id, rate, c.name, `${c.name}: ${rate}%`);
              }}>
              <TextField select fullWidth={false} size="small" label="Category" value={categoryId} onChange={(e) => setCategoryId(e.target.value)} sx={{ minWidth: 220 }} helperText=" ">
                {categories.map((c) => <MenuItem key={c.id} value={c.id}>{c.name}</MenuItem>)}
              </TextField>
            </RateForm>
          </Box>
        </Paper>

        <Paper variant="outlined" sx={{ p: 2 }} component="section" aria-labelledby="shops-heading">
          <Typography id="shops-heading" variant="h4" component="h2" sx={{ mb: 1 }}>Agreed with a shop</Typography>
          <RatesTable title="Rates agreed with shops" rows={data.sellers} scope="sellers" empty="None."
            onRemove={onRemove} busy={removeState.isLoading} />
          <Box sx={{ mt: 2 }}>
            <RateForm label="Rate" busy={setState.isLoading} submitLabel="Set rate"
              onSave={(rate) => {
                const shop = shopList.find((x) => String(x.id) === String(shopId));
                if (!shop) { showToast('Choose a shop first.', 'error'); return false; }
                return save('sellers', shop.id, rate, shop.name, `${shop.name}: ${rate}%`);
              }}>
              <TextField select fullWidth={false} size="small" label="Shop" value={shopId} onChange={(e) => setShopId(e.target.value)} sx={{ minWidth: 220 }} helperText=" ">
                {shopList.map((s) => <MenuItem key={s.id} value={String(s.id)}>{s.name}</MenuItem>)}
              </TextField>
            </RateForm>
          </Box>
        </Paper>

        <Paper variant="outlined" component="section" aria-labelledby="history-heading">
          <Typography id="history-heading" variant="h4" component="h2" sx={{ p: 2, pb: 1 }}>Changes</Typography>
          <TableContainer>
            <Table size="small" aria-labelledby="history-heading">
              <TableHead>
                <TableRow><TableCell>When</TableCell><TableCell>Rate for</TableCell><TableCell align="right">Rate</TableCell><TableCell>By</TableCell></TableRow>
              </TableHead>
              <TableBody>
                {data.history.map((h) => (
                  <TableRow key={h.id}>
                    <TableCell sx={{ whiteSpace: 'nowrap' }}>{dateTime(h.at)}</TableCell>
                    <TableCell>{h.name}</TableCell>
                    <TableCell align="right">{h.rate == null ? 'Removed' : percent(h.rate)}</TableCell>
                    <TableCell>{h.by ?? 'First start'}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </TableContainer>
        </Paper>
      </Box>
      {toast}
    </>
  );
}
