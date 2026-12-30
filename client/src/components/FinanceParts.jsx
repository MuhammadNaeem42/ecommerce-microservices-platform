import { useState } from 'react';
import { useSelector } from 'react-redux';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Chip from '@mui/material/Chip';
import Paper from '@mui/material/Paper';
import Skeleton from '@mui/material/Skeleton';
import Stack from '@mui/material/Stack';
import Table from '@mui/material/Table';
import TableBody from '@mui/material/TableBody';
import TableCell from '@mui/material/TableCell';
import TableContainer from '@mui/material/TableContainer';
import TableHead from '@mui/material/TableHead';
import TablePagination from '@mui/material/TablePagination';
import TableRow from '@mui/material/TableRow';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import DownloadOutlined from '@mui/icons-material/DownloadOutlined';
import { errorMessage } from '../api/api';
import { downloadFile } from '../api/download';
import { StatTile } from '../pages/admin/common';
import { dateTime, money, shortDate } from '../utils/format';
import { ENTRY_FILTERS, entryState, monthLabel, payoutStatus, thisMonth } from '../utils/finance';

/** A signed amount: credits plain, debits with a minus. */
export function Amount({ value, currency, strong }) {
  const n = Number(value ?? 0);
  return (
    <Box component="span" sx={{ fontWeight: strong ? 650 : 500, color: n < 0 ? 'error.main' : 'text.primary', whiteSpace: 'nowrap' }}>
      {n < 0 ? `−${money(-n, currency)}` : money(n, currency)}
    </Box>
  );
}

export function PayoutChip({ status }) {
  const s = payoutStatus(status);
  return <Chip size="small" label={s.label} color={s.color} variant={s.color === 'default' ? 'outlined' : 'filled'} />;
}

/** Available, on hold and paid out: the three figures a shop asks about. */
export function WalletTiles({ wallet }) {
  const c = wallet.currency;
  const owes = Number(wallet.available) < 0;
  const holdNote = wallet.heldByReturns > 0
    ? `${wallet.heldByReturns} ${wallet.heldByReturns === 1 ? 'order' : 'orders'} kept back by a return`
    : wallet.nextRelease ? `Until the return window ends: next on ${shortDate(wallet.nextRelease)}` : 'Nothing waiting';
  return (
    <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', sm: 'repeat(3, 1fr)' } }}>
      <StatTile label={owes ? 'You owe the store' : 'Available to pay out'}
        value={owes ? money(-Number(wallet.available), c) : money(wallet.available, c)}
        note={owes ? 'Commission on cash orders your courier collected' : 'Ready to pay out now'} />
      <StatTile label="On hold" value={<Amount value={wallet.pending} currency={c} />} note={holdNote} />
      <StatTile label="Paid out" value={money(wallet.paidOut, c)} note="To your bank account, all time" />
    </Box>
  );
}

/** Every movement on a shop's balance, newest first, narrowed by kind. */
export function EntriesTable({ useEntries, args = {}, showBy = false }) {
  const [filter, setFilter] = useState('ALL');
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(25);
  const types = ENTRY_FILTERS.find((f) => f.key === filter).types;
  const { data, isFetching, error } = useEntries({ ...args, type: types || undefined, page, size });
  return (
    <Paper variant="outlined" component="section" aria-labelledby="entries-heading">
      <Box sx={{ p: 2, pb: 1 }}>
        <Typography id="entries-heading" variant="h4" component="h2">Transactions</Typography>
        <Stack direction="row" useFlexGap sx={{ flexWrap: 'wrap', gap: 1, mt: 1.5 }} role="group" aria-label="Show">
          {ENTRY_FILTERS.map((f) => (
            <Chip key={f.key} label={f.label} clickable color={filter === f.key ? 'primary' : 'default'}
              variant={filter === f.key ? 'filled' : 'outlined'} aria-pressed={filter === f.key}
              onClick={() => { setFilter(f.key); setPage(0); }} />
          ))}
        </Stack>
      </Box>
      {error && <Alert severity="error" sx={{ m: 2 }}>{errorMessage(error)}</Alert>}
      <TableContainer>
        <Table size="small" aria-labelledby="entries-heading">
          <TableHead>
            <TableRow>
              <TableCell>Date</TableCell>
              <TableCell>What</TableCell>
              <TableCell align="right">Amount</TableCell>
              <TableCell>Status</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {!data && isFetching && [0, 1, 2].map((i) => (
              <TableRow key={i}><TableCell colSpan={4}><Skeleton /></TableCell></TableRow>
            ))}
            {data?.items.length === 0 && (
              <TableRow>
                <TableCell colSpan={4} sx={{ color: 'text.secondary', py: 4, textAlign: 'center' }}>
                  {filter === 'ALL' ? 'Nothing yet. Your sales show up here once their orders are delivered.' : 'Nothing of this kind yet.'}
                </TableCell>
              </TableRow>
            )}
            {data?.items.map((e) => (
              <TableRow key={e.id}>
                <TableCell sx={{ whiteSpace: 'nowrap' }}>{dateTime(e.createdAt)}</TableCell>
                <TableCell>
                  <Typography variant="body2" sx={{ fontWeight: 600 }}>{e.typeLabel}</Typography>
                  <Typography variant="body2" sx={{ color: 'text.secondary' }}>
                    {e.description}{showBy && e.createdBy ? ` (by ${e.createdBy})` : ''}
                  </Typography>
                </TableCell>
                <TableCell align="right"><Amount value={e.amount} currency={e.currency} /></TableCell>
                <TableCell sx={{ color: e.available ? 'text.secondary' : 'warning.dark' }}>{entryState(e)}</TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </TableContainer>
      {data && data.total > 0 && (
        <TablePagination component="div" count={data.total} page={page} rowsPerPage={size} rowsPerPageOptions={[25, 50, 100]}
          onPageChange={(_e, p) => setPage(p)} onRowsPerPageChange={(e) => { setSize(Number(e.target.value)); setPage(0); }} />
      )}
    </Paper>
  );
}

/** One month of the ledger: opening balance, what moved it, closing balance; and the same as a CSV file. */
export function StatementPanel({ useStatement, args, csvPath }) {
  const [month, setMonth] = useState(thisMonth);
  const token = useSelector((state) => state.auth.token);
  const [downloadError, setDownloadError] = useState(null);
  const [busy, setBusy] = useState(false);
  const valid = /^\d{4}-\d{2}$/.test(month);
  const { data: s, isFetching, error } = useStatement({ ...args, month }, { skip: !valid });
  const download = async () => {
    setBusy(true);
    setDownloadError(null);
    try {
      await downloadFile(`${csvPath}?month=${month}`, token, `statement-${month}.csv`);
    } catch (e) {
      setDownloadError(e.message);
    } finally {
      setBusy(false);
    }
  };
  return (
    <Paper variant="outlined" component="section" aria-labelledby="statement-heading" sx={{ p: 2 }}>
      <Box sx={{ display: 'flex', flexWrap: 'wrap', gap: 2, alignItems: 'center', justifyContent: 'space-between', mb: 2 }}>
        <Typography id="statement-heading" variant="h4" component="h2">Monthly statement</Typography>
        <Box sx={{ display: 'flex', flexWrap: 'wrap', gap: 1, alignItems: 'center' }}>
          <TextField type="month" label="Month" size="small" value={month} onChange={(e) => setMonth(e.target.value)}
            slotProps={{ inputLabel: { shrink: true } }} />
          <Button variant="outlined" startIcon={<DownloadOutlined />} onClick={download} disabled={!valid || busy}
            sx={{ whiteSpace: 'nowrap', flexShrink: 0 }}>
            {busy ? 'Preparing…' : 'Download CSV'}
          </Button>
        </Box>
      </Box>
      {(error || downloadError) && <Alert severity="error" sx={{ mb: 2 }}>{downloadError ?? errorMessage(error)}</Alert>}
      {isFetching && !s && <Skeleton variant="rectangular" height={120} />}
      {s && valid && (
        <Box component="dl" sx={{ m: 0, display: 'grid', gridTemplateColumns: '1fr auto', rowGap: 0.75, columnGap: 3, maxWidth: 480 }}>
          <Typography component="dt" sx={{ color: 'text.secondary' }}>Balance on 1 {monthLabel(s.month)}</Typography>
          <Typography component="dd" sx={{ m: 0, textAlign: 'right' }}><Amount value={s.opening} currency={s.currency} /></Typography>
          {s.totals.map((t) => (
            <Box key={t.type} sx={{ display: 'contents' }}>
              <Typography component="dt">{t.label}</Typography>
              <Typography component="dd" sx={{ m: 0, textAlign: 'right' }}><Amount value={t.amount} currency={s.currency} /></Typography>
            </Box>
          ))}
          {s.totals.length === 0 && (
            <Typography component="dt" sx={{ gridColumn: '1 / -1', color: 'text.secondary' }}>Nothing moved in {monthLabel(s.month)}.</Typography>
          )}
          <Typography component="dt" sx={{ fontWeight: 650, borderTop: 1, borderColor: 'divider', pt: 0.75 }}>
            Balance at the end of {monthLabel(s.month)}
          </Typography>
          <Typography component="dd" sx={{ m: 0, textAlign: 'right', borderTop: 1, borderColor: 'divider', pt: 0.75 }}>
            <Amount value={s.closing} currency={s.currency} strong />
          </Typography>
        </Box>
      )}
      {s && (
        <Typography variant="body2" sx={{ color: 'text.secondary', mt: 1.5 }}>
          By the date each entry was booked ({s.timeZone}), whether or not it is on hold yet.
        </Typography>
      )}
    </Paper>
  );
}
