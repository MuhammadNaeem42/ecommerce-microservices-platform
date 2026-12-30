import { useState } from 'react';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogContentText from '@mui/material/DialogContentText';
import DialogTitle from '@mui/material/DialogTitle';
import Paper from '@mui/material/Paper';
import Skeleton from '@mui/material/Skeleton';
import Table from '@mui/material/Table';
import TableBody from '@mui/material/TableBody';
import TableCell from '@mui/material/TableCell';
import TableContainer from '@mui/material/TableContainer';
import TableHead from '@mui/material/TableHead';
import TableRow from '@mui/material/TableRow';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import { errorMessage, fieldErrors } from '../../api/api';
import {
  useCancelPayoutMutation, useGetSellerFinanceEntriesQuery, useGetSellerFinanceQuery, useGetSellerPayoutsQuery,
  useGetSellerStatementQuery, useRequestPayoutMutation, useSaveBankAccountMutation,
} from '../../api/financeApi';
import { EntriesTable, PayoutChip, StatementPanel, WalletTiles } from '../../components/FinanceParts';
import { percent } from '../../utils/finance';
import { dateTime, money, shortDate } from '../../utils/format';
import { PageHeader } from '../admin/common';
import { useToast } from '../admin/helpers';

function PayoutDialog({ wallet, onClose, onDone }) {
  const c = wallet.currency;
  const [amount, setAmount] = useState(String(Number(wallet.available).toFixed(2)));
  const [touched, setTouched] = useState(false);
  const [request, { error, isLoading }] = useRequestPayoutMutation();
  const value = Number(amount);
  const problem = !amount.trim() || Number.isNaN(value) ? 'Enter an amount.'
    : value < Number(wallet.minimumPayout) ? `The smallest payout is ${money(wallet.minimumPayout, c)}.`
      : value > Number(wallet.available) ? `You can ask for at most ${money(wallet.available, c)}.`
        : !/^\d+(\.\d{1,2})?$/.test(amount.trim()) ? 'Use at most 2 decimals.' : null;
  const submit = async () => {
    setTouched(true);
    if (problem) return;
    const result = await request({ amount: value });
    if (!result.error) onDone(`Payout of ${money(value, c)} requested`);
  };
  const account = wallet.bankAccount;
  return (
    <Dialog open onClose={isLoading ? undefined : onClose} maxWidth="xs" fullWidth>
      <DialogTitle>Request a payout</DialogTitle>
      <DialogContent sx={{ display: 'grid', gap: 2 }}>
        <DialogContentText>
          The store sends it by bank transfer to {account.bankName} {account.accountNumber} ({account.accountTitle}).
          It leaves your balance now, and comes back if the store can't pay it.
        </DialogContentText>
        <TextField label={`Amount (${c.toUpperCase()})`} value={amount} onChange={(e) => setAmount(e.target.value)}
          onBlur={() => setTouched(true)} inputMode="decimal" autoFocus
          error={touched && Boolean(problem || fieldErrors(error).amount)}
          helperText={(touched && problem) || fieldErrors(error).amount || `${money(wallet.available, c)} available`} />
        {error && !fieldErrors(error).amount && <Alert severity="error">{errorMessage(error)}</Alert>}
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose} disabled={isLoading}>Cancel</Button>
        <Button variant="contained" onClick={submit} disabled={isLoading}>{isLoading ? 'Requesting…' : 'Request payout'}</Button>
      </DialogActions>
    </Dialog>
  );
}

function BankAccountDialog({ account, onClose, onDone }) {
  const [form, setForm] = useState({ accountTitle: account?.accountTitle ?? '', bankName: account?.bankName ?? '', accountNumber: '' });
  const [touched, setTouched] = useState(false);
  const [save, { error, isLoading }] = useSaveBankAccountMutation();
  const server = fieldErrors(error);
  const local = {
    accountTitle: form.accountTitle.trim() ? null : 'Enter the name on the account.',
    bankName: form.bankName.trim() ? null : "Enter the bank's name.",
    accountNumber: /^[A-Za-z0-9]{6,34}$/.test(form.accountNumber.replace(/[\s-]/g, '')) ? null : 'Enter the account number or IBAN: 6 to 34 letters and digits.',
  };
  const field = (name) => ({
    value: form[name],
    onChange: (e) => setForm((f) => ({ ...f, [name]: e.target.value })),
    error: (touched && Boolean(local[name])) || Boolean(server[name]),
    helperText: (touched && local[name]) || server[name] || ' ',
  });
  const submit = async () => {
    setTouched(true);
    if (Object.values(local).some(Boolean)) return;
    const result = await save(form);
    if (!result.error) onDone('Bank account saved');
  };
  return (
    <Dialog open onClose={isLoading ? undefined : onClose} maxWidth="xs" fullWidth>
      <DialogTitle>{account ? 'Change bank account' : 'Add your bank account'}</DialogTitle>
      <DialogContent sx={{ display: 'grid', gap: 1, pt: '8px !important' }}>
        <TextField label="Name on the account" autoComplete="off" required autoFocus {...field('accountTitle')} />
        <TextField label="Bank" autoComplete="off" required {...field('bankName')} />
        <TextField label="Account number or IBAN" autoComplete="off" required {...field('accountNumber')}
          placeholder={account ? `Enter it again to change it (now ${account.accountNumber})` : undefined} />
        <Typography variant="body2" sx={{ color: 'text.secondary' }}>
          The number is stored encrypted. The store sees it only to send your payouts.
        </Typography>
        {error && !Object.keys(server).length && <Alert severity="error">{errorMessage(error)}</Alert>}
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose} disabled={isLoading}>Cancel</Button>
        <Button variant="contained" onClick={submit} disabled={isLoading}>{isLoading ? 'Saving…' : 'Save'}</Button>
      </DialogActions>
    </Dialog>
  );
}

function PayoutHistory() {
  const { data } = useGetSellerPayoutsQuery({ size: 20 });
  if (!data || data.items.length === 0) return null;
  return (
    <Paper variant="outlined" component="section" aria-labelledby="payouts-heading">
      <Typography id="payouts-heading" variant="h4" component="h2" sx={{ p: 2, pb: 1 }}>Payouts</Typography>
      <TableContainer>
        <Table size="small" aria-labelledby="payouts-heading">
          <TableHead>
            <TableRow>
              <TableCell>Asked for</TableCell>
              <TableCell align="right">Amount</TableCell>
              <TableCell>To</TableCell>
              <TableCell>Status</TableCell>
              <TableCell>Details</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {data.items.map((p) => (
              <TableRow key={p.id}>
                <TableCell sx={{ whiteSpace: 'nowrap' }}>{dateTime(p.requestedAt)}</TableCell>
                <TableCell align="right">{money(p.amount, p.currency)}</TableCell>
                <TableCell>{p.bankName} {p.accountNumber}</TableCell>
                <TableCell><PayoutChip status={p.status} /></TableCell>
                <TableCell sx={{ color: 'text.secondary' }}>
                  {p.status === 'PAID' && `Sent ${shortDate(p.decidedAt)}, reference ${p.transferReference}${p.note ? `. ${p.note}` : ''}`}
                  {p.status === 'REJECTED' && p.note}
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </TableContainer>
    </Paper>
  );
}

export default function SellerFinancePage() {
  const { data, isLoading, error } = useGetSellerFinanceQuery();
  const [dialog, setDialog] = useState(null);
  const [toast, showToast] = useToast();
  const [cancel, cancelState] = useCancelPayoutMutation();
  if (isLoading) return <Skeleton variant="rectangular" height={420} />;
  if (error) return <Alert severity={error.status === 403 ? 'info' : 'error'}>{errorMessage(error)}</Alert>;
  const { wallet, rates } = data;
  const c = wallet.currency;
  const open = wallet.openPayout;
  const done = (message) => { setDialog(null); showToast(message); };

  return (
    <>
      <PageHeader title="Finance"
        description="What you've earned, the store's commission and what's been paid to you. A sale counts once its order is delivered and the return window is over."
        actions={<Button variant="contained" onClick={() => setDialog('payout')} disabled={Boolean(wallet.payoutBlocked)}>Request payout</Button>} />
      {open && (
        <Alert severity="info" sx={{ mb: 2 }}
          action={<Button color="inherit" size="small" disabled={cancelState.isLoading}
            onClick={async () => { const r = await cancel(open.id); if (!r.error) showToast('Payout request cancelled'); }}>Cancel request</Button>}>
          You asked for {money(open.amount, c)} on {shortDate(open.requestedAt)}, to {open.bankName} {open.accountNumber}. It's waiting for the store.
        </Alert>
      )}
      {cancelState.error && <Alert severity="error" sx={{ mb: 2 }}>{errorMessage(cancelState.error)}</Alert>}
      {wallet.payoutBlocked && !open && <Alert severity="info" sx={{ mb: 2 }}>{wallet.payoutBlocked}</Alert>}
      <WalletTiles wallet={wallet} />

      <Box sx={{ display: 'grid', gap: 3, mt: 3, gridTemplateColumns: { xs: '1fr', md: 'minmax(0, 2fr) minmax(260px, 1fr)' }, alignItems: 'start' }}>
        <Box sx={{ display: 'grid', gap: 3, minWidth: 0 }}>
          <EntriesTable useEntries={useGetSellerFinanceEntriesQuery} />
          <StatementPanel useStatement={useGetSellerStatementQuery} csvPath="finance/seller/finance/statement.csv" />
          <PayoutHistory />
        </Box>
        <Box sx={{ display: 'grid', gap: 3 }}>
          <Paper variant="outlined" component="section" aria-labelledby="bank-heading" sx={{ p: 2 }}>
            <Typography id="bank-heading" variant="h4" component="h2" sx={{ mb: 1 }}>Bank account</Typography>
            {!wallet.bankDetailsAvailable ? (
              <Typography sx={{ color: 'text.secondary' }}>Bank details are switched off on this store for now.</Typography>
            ) : wallet.bankAccount ? (
              <>
                <Typography sx={{ fontWeight: 600 }}>{wallet.bankAccount.bankName}</Typography>
                <Typography>{wallet.bankAccount.accountTitle}</Typography>
                <Typography sx={{ color: 'text.secondary' }}>{wallet.bankAccount.accountNumber}</Typography>
                <Button sx={{ mt: 1, ml: -1 }} onClick={() => setDialog('bank')}>Change</Button>
              </>
            ) : (
              <>
                <Typography sx={{ color: 'text.secondary', mb: 1 }}>Add the account the store should pay you into.</Typography>
                <Button variant="outlined" onClick={() => setDialog('bank')}>Add bank account</Button>
              </>
            )}
          </Paper>
          <Paper variant="outlined" component="section" aria-labelledby="commission-heading" sx={{ p: 2 }}>
            <Typography id="commission-heading" variant="h4" component="h2" sx={{ mb: 1 }}>Commission</Typography>
            {rates.shop != null ? (
              <Typography>Your shop's rate: <strong>{percent(rates.shop)}</strong> of each item's price.</Typography>
            ) : (
              <>
                <Typography>The store keeps <strong>{percent(rates.standard)}</strong> of each item's price.</Typography>
                {rates.categories.length > 0 && (
                  <Box component="ul" sx={{ pl: 2.5, my: 1 }}>
                    {rates.categories.map((r) => <li key={r.id}>{r.name}: {percent(r.rate)}</li>)}
                  </Box>
                )}
              </>
            )}
            <Typography variant="body2" sx={{ color: 'text.secondary', mt: 1 }}>
              Taken when an order is delivered, at the rate in force when it was placed. You keep the delivery charge. On cash
              orders your courier keeps the cash, so the store's commission comes off your balance instead.
            </Typography>
          </Paper>
        </Box>
      </Box>

      {dialog === 'payout' && <PayoutDialog wallet={wallet} onClose={() => setDialog(null)} onDone={done} />}
      {dialog === 'bank' && <BankAccountDialog account={wallet.bankAccount} onClose={() => setDialog(null)} onDone={done} />}
      {toast}
    </>
  );
}
