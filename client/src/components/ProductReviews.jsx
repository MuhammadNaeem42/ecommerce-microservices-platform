import { useEffect, useRef, useState } from 'react';
import { Link as RouterLink, useLocation } from 'react-router';
import { useSelector } from 'react-redux';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Link from '@mui/material/Link';
import MenuItem from '@mui/material/MenuItem';
import Rating from '@mui/material/Rating';
import Skeleton from '@mui/material/Skeleton';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import VerifiedOutlined from '@mui/icons-material/VerifiedOutlined';
import { selectUser } from '../app/authSlice';
import { errorMessage, fieldErrors } from '../api/api';
import {
  useDeleteMyReviewMutation, useGetMyReviewQuery, useGetReviewsQuery, useSaveReviewMutation,
} from '../api/reviewsApi';
import { shortDate } from '../utils/format';
import { palette } from '../theme';

const PAGE = 5;
const STAR_COLOR = '#B7791F';
const SORTS = [['newest', 'Newest'], ['highest', 'Highest rated'], ['lowest', 'Lowest rated']];

function Distribution({ summary }) {
  return (
    <Box component="ul" aria-label="Ratings breakdown" sx={{ listStyle: 'none', p: 0, m: 0, mt: 2, maxWidth: 320 }}>
      {[5, 4, 3, 2, 1].map((stars) => {
        const n = summary.distribution[stars - 1];
        const share = summary.count ? n / summary.count : 0;
        return (
          <Box component="li" key={stars} aria-label={`${stars} stars: ${n} ${n === 1 ? 'review' : 'reviews'}`}
            sx={{ display: 'grid', gridTemplateColumns: '52px 1fr 28px', alignItems: 'center', gap: 1, py: 0.25 }}>
            <Typography variant="body2" aria-hidden sx={{ color: 'text.secondary' }}>{stars} star</Typography>
            <Box aria-hidden sx={{ height: 6, borderRadius: 3, bgcolor: palette.line, overflow: 'hidden' }}>
              <Box sx={{ height: '100%', width: `${share * 100}%`, bgcolor: STAR_COLOR, borderRadius: 3 }} />
            </Box>
            <Typography variant="body2" aria-hidden sx={{ color: 'text.secondary', textAlign: 'right' }}>{n}</Typography>
          </Box>
        );
      })}
    </Box>
  );
}

function ReviewForm({ productId, existing, onDone }) {
  const [rating, setRating] = useState(existing?.rating ?? 0);
  const [title, setTitle] = useState(existing?.title ?? '');
  const [body, setBody] = useState(existing?.body ?? '');
  const [save, { isLoading: saving, error }] = useSaveReviewMutation();
  const [remove, { isLoading: removing }] = useDeleteMyReviewMutation();
  const [missingRating, setMissingRating] = useState(false);
  const errors = fieldErrors(error);

  const submit = async (event) => {
    event.preventDefault();
    if (!rating) {
      setMissingRating(true);
      return;
    }
    const result = await save({ productId, body: { rating, title: title.trim() || null, body: body.trim() || null } });
    if (!result.error) onDone(existing ? 'Your review was updated.' : 'Thanks, your review is live.');
  };

  const del = async () => {
    const result = await remove(productId);
    if (!result.error) onDone('Your review was deleted.');
  };

  return (
    <Box component="form" noValidate onSubmit={submit} sx={{ mt: 2, p: { xs: 2, sm: 3 }, border: 1, borderColor: 'divider', borderRadius: 1, maxWidth: 640 }}>
      <Typography id="your-rating" sx={{ fontWeight: 600, mb: 0.5 }}>Your rating</Typography>
      <Rating value={rating} onChange={(_e, v) => { setRating(v ?? 0); setMissingRating(false); }} size="large"
        aria-labelledby="your-rating" sx={{ color: STAR_COLOR }} />
      {(missingRating || errors.rating) && (
        <Typography role="alert" variant="body2" sx={{ color: 'error.main' }}>{errors.rating ?? 'Choose 1 to 5 stars.'}</Typography>
      )}
      <TextField label="Title (optional)" value={title} onChange={(e) => setTitle(e.target.value)} fullWidth sx={{ mt: 2 }}
        slotProps={{ htmlInput: { maxLength: 120 } }} error={Boolean(errors.title)} helperText={errors.title} />
      <TextField label="Review (optional)" value={body} onChange={(e) => setBody(e.target.value)} fullWidth multiline minRows={3}
        sx={{ mt: 2 }} slotProps={{ htmlInput: { maxLength: 2000 } }} error={Boolean(errors.body)}
        helperText={errors.body ?? 'Fit, fabric, colour: what would help the next shopper?'} />
      {error && !Object.keys(errors).length && <Alert severity="error" sx={{ mt: 2 }}>{errorMessage(error)}</Alert>}
      <Box sx={{ display: 'flex', gap: 1, mt: 2, flexWrap: 'wrap' }}>
        <Button type="submit" variant="contained" disabled={saving}>{existing ? 'Update review' : 'Post review'}</Button>
        <Button onClick={() => onDone(null)}>Cancel</Button>
        {existing && <Button color="error" onClick={del} disabled={removing} sx={{ ml: 'auto' }}>Delete review</Button>}
      </Box>
    </Box>
  );
}

function YourReview({ productId, openForm }) {
  const user = useSelector(selectUser);
  const location = useLocation();
  const { data: mine, isLoading } = useGetMyReviewQuery(productId, { skip: !user });
  const [editing, setEditing] = useState(false);
  const [notice, setNotice] = useState(null);
  const opened = useRef(false);
  const scrollToForm = useRef(false);
  const formBox = useRef(null);
  // arriving from "Write a review" on an order: the form is open and in view
  useEffect(() => {
    if (openForm && mine?.canReview && !opened.current) {
      opened.current = true;
      scrollToForm.current = true;
      setEditing(true);
    }
  }, [openForm, mine]);
  useEffect(() => {
    if (!editing || !scrollToForm.current) return undefined;
    scrollToForm.current = false;
    // after the page has laid out, so the whole form ends up on screen
    const timer = setTimeout(() => formBox.current?.scrollIntoView?.({ block: 'center' }), 150);
    return () => clearTimeout(timer);
  }, [editing]);

  if (!user) {
    return (
      <Typography sx={{ color: 'text.secondary' }}>
        Customers who received this item can review it.{' '}
        <Link component={RouterLink} to="/signin" state={{ from: location.pathname }}>Sign in</Link> to write yours.
      </Typography>
    );
  }
  if (isLoading || !mine) return null;
  if (editing) {
    return (
      <Box ref={formBox}>
        <ReviewForm productId={productId} existing={mine.review} onDone={(message) => { setEditing(false); setNotice(message); }} />
      </Box>
    );
  }
  return (
    <Box>
      {notice && <Alert severity="success" onClose={() => setNotice(null)} sx={{ mb: 2, maxWidth: 640 }}>{notice}</Alert>}
      {mine.canReview ? (
        <Button variant="outlined" onClick={() => { setNotice(null); setEditing(true); }}>
          {mine.review ? 'Edit your review' : 'Write a review'}
        </Button>
      ) : (
        <Typography sx={{ color: 'text.secondary' }}>{mine.reason}</Typography>
      )}
    </Box>
  );
}

/** Ratings summary, the customer's own review, and the visible reviews. */
export default function ProductReviews({ productId, openForm = false }) {
  const [sort, setSort] = useState('newest');
  const [pages, setPages] = useState(1);
  const { data, isLoading, isFetching, error } = useGetReviewsQuery({ productId, sort, page: 0, size: PAGE * pages });
  const summary = data?.summary;

  return (
    <Box component="section" aria-labelledby="reviews" sx={{ mt: { xs: 6, md: 8 }, pt: 4, borderTop: 1, borderColor: 'divider' }}>
      <Typography id="reviews" variant="h2" sx={{ mb: 2, scrollMarginTop: 120 }}>Reviews</Typography>
      {error && <Alert severity="error">{errorMessage(error)}</Alert>}
      {isLoading && <Skeleton width={240} height={48} />}
      {summary && (
        <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', md: '320px 1fr' }, gap: { xs: 3, md: 6 }, alignItems: 'start' }}>
          <Box>
            {summary.count > 0 ? (
              <>
                <Box sx={{ display: 'flex', alignItems: 'baseline', gap: 1 }}>
                  <Typography sx={{ fontSize: '2.75rem', fontWeight: 700, lineHeight: 1, fontFamily: 'inherit' }}>
                    {Number(summary.average).toFixed(1)}
                  </Typography>
                  <Typography sx={{ color: 'text.secondary' }}>out of 5</Typography>
                </Box>
                <Rating value={Number(summary.average)} precision={0.5} readOnly sx={{ color: STAR_COLOR, mt: 0.5 }}
                  aria-label={`Rated ${Number(summary.average).toFixed(1)} out of 5`} />
                <Typography variant="body2" sx={{ color: 'text.secondary' }}>
                  {summary.count} {summary.count === 1 ? 'review' : 'reviews'} from verified buyers
                </Typography>
                <Distribution summary={summary} />
              </>
            ) : (
              <Typography sx={{ color: 'text.secondary', mb: 1 }}>No reviews yet.</Typography>
            )}
            <Box sx={{ mt: 3 }}><YourReview productId={productId} openForm={openForm} /></Box>
          </Box>

          {data.total > 0 && (
            <Box>
              <TextField select size="small" label="Sort reviews" value={sort} sx={{ width: 200, mb: 1 }}
                onChange={(e) => { setSort(e.target.value); setPages(1); }}>
                {SORTS.map(([id, label]) => <MenuItem key={id} value={id}>{label}</MenuItem>)}
              </TextField>
              <Box component="ul" sx={{ listStyle: 'none', p: 0, m: 0 }}>
                {data.items.map((r) => (
                  <Box component="li" key={r.id} sx={{ py: 2.5, borderBottom: 1, borderColor: 'divider', maxWidth: '72ch' }}>
                    <Rating value={r.rating} readOnly size="small" sx={{ color: STAR_COLOR }}
                      aria-label={`${r.rating} out of 5 stars`} />
                    {r.title && <Typography sx={{ fontWeight: 700, mt: 0.5 }}>{r.title}</Typography>}
                    {r.body && <Typography sx={{ mt: 0.5, whiteSpace: 'pre-line' }}>{r.body}</Typography>}
                    <Typography variant="body2" sx={{ color: 'text.secondary', mt: 1, display: 'flex', alignItems: 'center', gap: 0.5, flexWrap: 'wrap' }}>
                      <span>{r.author}, {shortDate(r.createdAt)}</span>
                      <VerifiedOutlined sx={{ fontSize: 16, ml: 1 }} aria-hidden /> <span>Verified purchase</span>
                    </Typography>
                  </Box>
                ))}
              </Box>
              {data.items.length < data.total && (
                <Button onClick={() => setPages((p) => p + 1)} disabled={isFetching} sx={{ mt: 2 }}>
                  Show more reviews
                </Button>
              )}
            </Box>
          )}
        </Box>
      )}
    </Box>
  );
}
