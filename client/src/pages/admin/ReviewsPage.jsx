import { useState } from 'react';
import { Link as RouterLink, useSearchParams } from 'react-router';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import InputAdornment from '@mui/material/InputAdornment';
import Link from '@mui/material/Link';
import MenuItem from '@mui/material/MenuItem';
import Paper from '@mui/material/Paper';
import Rating from '@mui/material/Rating';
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
import { useDeleteReviewMutation, useGetAdminReviewsQuery, useSetReviewHiddenMutation } from '../../api/catalogApi';
import { errorMessage } from '../../api/api';
import { shortDate } from '../../utils/format';
import { ConfirmDialog, PageHeader } from './common';
import { useDebounced, useToast } from './helpers';

export default function ReviewsPage() {
  const [params, setParams] = useSearchParams();
  const [q, setQ] = useState(params.get('q') ?? '');
  const query = useDebounced(q.trim());
  const hidden = params.get('hidden') ?? '';
  const rating = params.get('rating') ?? '';
  const page = Number(params.get('page') ?? 0);
  const size = Number(params.get('size') ?? 20);
  const { data, isFetching, error } = useGetAdminReviewsQuery({ q: query, hidden, rating, page, size });
  const [setHidden] = useSetReviewHiddenMutation();
  const [deleteReview, { isLoading: deleting, error: deleteError, reset }] = useDeleteReviewMutation();
  const [toDelete, setToDelete] = useState(null);
  const [toast, showToast] = useToast();

  const update = (changes) => {
    const next = new URLSearchParams(params);
    Object.entries(changes).forEach(([k, v]) => (v === undefined || v === '' ? next.delete(k) : next.set(k, String(v))));
    if (!('page' in changes)) next.delete('page');
    setParams(next, { replace: true });
  };

  const toggle = async (review) => {
    const result = await setHidden({ id: review.id, hidden: !review.hidden });
    if (result.error) showToast(errorMessage(result.error), 'error');
    else showToast(review.hidden ? 'Review shown on the product page' : 'Review hidden; it no longer counts in the rating');
  };

  const confirmDelete = async () => {
    const result = await deleteReview(toDelete.id);
    if (!result.error) {
      setToDelete(null);
      showToast('Review deleted');
    }
  };

  return (
    <>
      <PageHeader title="Reviews"
        description="Only customers whose order was delivered can review a product. Hide a review to take it off the product page and out of the rating; the customer can still see and edit it." />
      <Box sx={{ display: 'flex', gap: 2, mb: 2, flexWrap: 'wrap' }}>
        <TextField placeholder="Product, customer or words in the review" value={q}
          onChange={(e) => { setQ(e.target.value); update({ q: e.target.value }); }} sx={{ flex: 1, minWidth: 240, maxWidth: 400 }}
          slotProps={{ input: { startAdornment: <InputAdornment position="start"><SearchIcon fontSize="small" /></InputAdornment> } }} />
        <TextField select label="Visibility" value={hidden} onChange={(e) => update({ hidden: e.target.value })} sx={{ width: 160 }}>
          <MenuItem value="">Any</MenuItem>
          <MenuItem value="false">Shown</MenuItem>
          <MenuItem value="true">Hidden</MenuItem>
        </TextField>
        <TextField select label="Rating" value={rating} onChange={(e) => update({ rating: e.target.value })} sx={{ width: 140 }}>
          <MenuItem value="">Any</MenuItem>
          {[5, 4, 3, 2, 1].map((n) => <MenuItem key={n} value={String(n)}>{n} {n === 1 ? 'star' : 'stars'}</MenuItem>)}
        </TextField>
      </Box>
      {error && <Alert severity="error" sx={{ mb: 2 }}>{errorMessage(error)}</Alert>}
      <Paper variant="outlined" sx={{ opacity: isFetching ? 0.7 : 1 }}>
        <TableContainer>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell>Product</TableCell>
                <TableCell>Review</TableCell>
                <TableCell>Customer</TableCell>
                <TableCell>Date</TableCell>
                <TableCell align="right" />
              </TableRow>
            </TableHead>
            <TableBody>
              {data?.items.map((r) => (
                <TableRow key={r.id} sx={{ verticalAlign: 'top', opacity: r.hidden ? 0.65 : 1 }}>
                  <TableCell sx={{ maxWidth: 220 }}>
                    <Link component={RouterLink} to={`/products/${r.productId}`} sx={{ fontWeight: 600 }}>{r.productName}</Link>
                  </TableCell>
                  <TableCell sx={{ maxWidth: 420 }}>
                    <Rating value={r.rating} readOnly size="small" sx={{ color: '#B7791F' }} aria-label={`${r.rating} out of 5 stars`} />
                    {r.title && <Typography variant="body2" sx={{ fontWeight: 700 }}>{r.title}</Typography>}
                    {r.body && (
                      <Typography variant="body2" sx={{ color: 'text.secondary', display: '-webkit-box', WebkitLineClamp: 3, WebkitBoxOrient: 'vertical', overflow: 'hidden' }}>
                        {r.body}
                      </Typography>
                    )}
                    {r.hidden && <Typography variant="body2" sx={{ color: 'error.main', fontWeight: 600, mt: 0.5 }}>Hidden</Typography>}
                  </TableCell>
                  <TableCell>
                    <Typography variant="body2" sx={{ fontWeight: 600 }}>{r.author}</Typography>
                    <Typography variant="body2" sx={{ color: 'text.secondary' }}>{r.username}</Typography>
                  </TableCell>
                  <TableCell sx={{ whiteSpace: 'nowrap' }}>{shortDate(r.createdAt)}</TableCell>
                  <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                    <Button size="small" onClick={() => toggle(r)}>{r.hidden ? 'Show' : 'Hide'}</Button>
                    <Button size="small" color="error" onClick={() => { reset(); setToDelete(r); }}>Delete</Button>
                  </TableCell>
                </TableRow>
              ))}
              {data?.items.length === 0 && (
                <TableRow>
                  <TableCell colSpan={5} sx={{ py: 4, textAlign: 'center', color: 'text.secondary' }}>
                    {query || hidden || rating ? 'No reviews match.' : 'No reviews yet. They appear here once customers review delivered orders.'}
                  </TableCell>
                </TableRow>
              )}
            </TableBody>
          </Table>
        </TableContainer>
        <TablePagination component="div" count={data?.total ?? 0} page={page} rowsPerPage={size} rowsPerPageOptions={[20, 50]}
          onPageChange={(_e, p) => update({ page: p || undefined })} onRowsPerPageChange={(e) => update({ size: e.target.value })} />
      </Paper>
      <ConfirmDialog open={Boolean(toDelete)} title="Delete this review?" confirmLabel="Delete review" busy={deleting}
        onConfirm={confirmDelete} onClose={() => setToDelete(null)}>
        It is removed for good and the product rating is recalculated. The customer can write a new one. To keep it but take it off the store, hide it instead.
        {deleteError && <Alert severity="error" sx={{ mt: 2 }}>{errorMessage(deleteError)}</Alert>}
      </ConfirmDialog>
      {toast}
    </>
  );
}
