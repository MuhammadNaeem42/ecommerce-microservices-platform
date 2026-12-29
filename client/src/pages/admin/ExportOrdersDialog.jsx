import { useState } from 'react';
import { useSelector } from 'react-redux';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogTitle from '@mui/material/DialogTitle';
import FormControlLabel from '@mui/material/FormControlLabel';
import Radio from '@mui/material/Radio';
import RadioGroup from '@mui/material/RadioGroup';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import { toQuery } from '../../api/api';
import { downloadFile } from '../../api/download';
import { fulfillmentStatus, paymentStatus } from '../../utils/format';

/** yyyy-mm-dd for a date in the admin's own time zone. */
const day = (date) => [date.getFullYear(), String(date.getMonth() + 1).padStart(2, '0'), String(date.getDate()).padStart(2, '0')].join('-');
const daysAgo = (n) => { const d = new Date(); d.setDate(d.getDate() - n); return day(d); };

/** What the page's filters narrow the export to, in words; null when nothing is filtered. */
function filterSummary({ q, paymentStatus: payment, fulfillmentStatus: fulfillment, includeUnpaid }) {
  const parts = [
    q && `matching "${q}"`,
    payment && `payment ${paymentStatus(payment).label.toLowerCase()}`,
    fulfillment && fulfillmentStatus(fulfillment).label.toLowerCase(),
    includeUnpaid && 'including unpaid checkouts',
  ].filter(Boolean);
  return parts.length ? parts.join(', ') : null;
}

/**
 * Download orders as a CSV file (opens in Excel, Numbers or Google Sheets): one row per order, or one row per item
 * sold. It uses the Orders page's filters and a date range (days the orders were placed, in the admin's time zone).
 */
export default function ExportOrdersDialog({ open, onClose, filters, onDone }) {
  const token = useSelector((state) => state.auth.token);
  const [kind, setKind] = useState('ORDERS');
  const [from, setFrom] = useState(() => daysAgo(29));
  const [to, setTo] = useState(() => day(new Date()));
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const backwards = from && to && from > to;
  const narrowed = filterSummary(filters);

  const download = async () => {
    setBusy(true);
    setError(null);
    try {
      const query = toQuery({
        kind, from, to, q: filters.q, paymentStatus: filters.paymentStatus, fulfillmentStatus: filters.fulfillmentStatus,
        includeUnpaid: filters.includeUnpaid || undefined, timeZone: Intl.DateTimeFormat().resolvedOptions().timeZone,
      });
      const response = await downloadFile(`payment/admin/orders/export${query}`, token, kind === 'ORDERS' ? 'orders.csv' : 'items-sold.csv');
      const count = Number(response.headers.get('X-Order-Count') ?? 0);
      onDone(count === 0 ? 'Downloaded: no orders matched, so the file has only headings.'
        : `Downloaded ${count} ${count === 1 ? 'order' : 'orders'}${kind === 'ITEMS' ? ' as items sold' : ''}.`);
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  };

  return (
    <Dialog open={open} onClose={busy ? undefined : onClose} maxWidth="xs" fullWidth>
      <DialogTitle>Export orders</DialogTitle>
      <DialogContent sx={{ display: 'grid', gap: 2 }}>
        <Typography sx={{ color: 'text.secondary' }}>A CSV file that opens in Excel, Numbers or Google Sheets.</Typography>
        <RadioGroup value={kind} onChange={(e) => setKind(e.target.value)} aria-label="What to export">
          <FormControlLabel value="ORDERS" control={<Radio />} label="Orders: one row per order, with totals and delivery" />
          <FormControlLabel value="ITEMS" control={<Radio />} label="Items sold: one row per item, for sales by product" />
        </RadioGroup>
        <Box sx={{ display: 'flex', gap: 1.5 }}>
          <TextField label="Placed from" type="date" value={from} onChange={(e) => setFrom(e.target.value)} fullWidth
            slotProps={{ inputLabel: { shrink: true } }} error={Boolean(backwards)} />
          <TextField label="to" type="date" value={to} onChange={(e) => setTo(e.target.value)} fullWidth
            slotProps={{ inputLabel: { shrink: true } }} error={Boolean(backwards)}
            helperText={backwards ? 'Pick an end date after the start' : undefined} />
        </Box>
        <Typography variant="body2" sx={{ color: 'text.secondary', mt: -1 }}>Clear both dates to export every order.</Typography>
        {narrowed && <Alert severity="info">Only orders {narrowed}, as filtered on the Orders page.</Alert>}
        {error && <Alert severity="error">{error}</Alert>}
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose} disabled={busy}>Cancel</Button>
        <Button variant="contained" onClick={download} disabled={busy || Boolean(backwards)}>{busy ? 'Preparing…' : 'Download CSV'}</Button>
      </DialogActions>
    </Dialog>
  );
}
