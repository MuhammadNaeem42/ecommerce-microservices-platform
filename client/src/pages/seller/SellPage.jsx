import { useState } from 'react';
import { Link as RouterLink, Navigate } from 'react-router';
import { useSelector } from 'react-redux';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Container from '@mui/material/Container';
import Link from '@mui/material/Link';
import Paper from '@mui/material/Paper';
import Skeleton from '@mui/material/Skeleton';
import Typography from '@mui/material/Typography';
import { errorMessage } from '../../api/api';
import { useApplyForShopMutation, useGetMyShopQuery, useUpdateMyShopMutation, withReason } from '../../api/sellerApi';
import { selectUser } from '../../app/authSlice';
import { STORE_NAME } from '../../config';
import { palette } from '../../theme';
import { shortDate } from '../../utils/format';
import ShopForm from './ShopForm';

const STEPS = [
  ['Apply', "Tell us your shop's name and what you sell."],
  ['Get approved', 'The store reviews your application and emails you the answer.'],
  ['Add your products', 'They go on sale beside ours, with your shop’s name on them and a shop page of their own.'],
];

/** Applying to sell, and where the application stands. Open shops go to the seller dashboard. */
export default function SellPage() {
  const user = useSelector(selectUser);
  return (
    <Container maxWidth="md" sx={{ pt: { xs: 3, md: 6 } }}>
      <Typography variant="h1" sx={{ fontSize: { xs: '2rem', md: '2.75rem' } }}>Sell on {STORE_NAME}</Typography>
      <Typography sx={{ color: 'text.secondary', mt: 1, mb: 4, maxWidth: '60ch', fontSize: '1.05rem' }}>
        Open your own shop inside the store. You list your products and keep their stock up to date; shoppers buy them
        with everything else in their bag.
      </Typography>
      <Box component="ol" sx={{ listStyle: 'none', p: 0, m: 0, mb: 5, display: 'grid', gap: 2, gridTemplateColumns: { sm: 'repeat(3, 1fr)' } }}>
        {STEPS.map(([title, text], i) => (
          <Box component="li" key={title} sx={{ borderTop: `2px dashed ${palette.stitch}`, pt: 1.5 }}>
            <Typography sx={{ fontWeight: 700 }}>{i + 1}. {title}</Typography>
            <Typography variant="body2" sx={{ color: 'text.secondary', mt: 0.5 }}>{text}</Typography>
          </Box>
        ))}
      </Box>
      {user ? <Application /> : (
        <Paper variant="outlined" sx={{ p: 3 }}>
          <Typography variant="h3" component="h2">Sign in to apply</Typography>
          <Typography sx={{ color: 'text.secondary', mt: 1, mb: 2 }}>Your shop belongs to your {STORE_NAME} account.</Typography>
          <Box sx={{ display: 'flex', gap: 1, flexWrap: 'wrap' }}>
            <Button variant="contained" component={RouterLink} to="/signin" state={{ from: '/sell' }}>Sign in</Button>
            <Button component={RouterLink} to="/signup" state={{ from: '/sell' }}>Create an account</Button>
          </Box>
          <Typography variant="body2" sx={{ color: 'text.secondary', mt: 2 }}>
            Already selling here? <Link component={RouterLink} to="/signin" state={{ from: '/seller' }}>Sign in to your seller panel</Link>.
          </Typography>
        </Paper>
      )}
    </Container>
  );
}

function Application() {
  const { data: shop, error, isLoading } = useGetMyShopQuery();
  const [apply, applying] = useApplyForShopMutation();
  const [update, updating] = useUpdateMyShopMutation();
  const [editing, setEditing] = useState(false);

  if (isLoading) return <Skeleton variant="rectangular" height={360} />;
  if (error && error.status !== 404) return <Alert severity="error">{errorMessage(error)}</Alert>;
  if (shop?.status === 'APPROVED' || shop?.status === 'SUSPENDED') return <Navigate to="/seller" replace />;

  if (!shop || shop.status === 'REJECTED') {
    return (
      <Paper variant="outlined" sx={{ p: 3 }} component="section" aria-labelledby="apply-heading">
        <Typography id="apply-heading" variant="h3" component="h2" sx={{ mb: 2 }}>
          {shop ? 'Send your application again' : 'Apply for a shop'}
        </Typography>
        {shop && (
          <Alert severity="warning" sx={{ mb: 3 }}>
            The store didn't approve your shop{withReason(shop.statusNote)} Change what's needed and send it again.
          </Alert>
        )}
        <ShopForm initial={shop} submitLabel={shop ? 'Send again' : 'Send application'} busy={applying.isLoading}
          error={applying.error} onSubmit={(body) => apply(body)} />
      </Paper>
    );
  }

  // waiting for the store
  return (
    <Paper variant="outlined" sx={{ p: 3 }} component="section" aria-labelledby="waiting-heading">
      <Typography id="waiting-heading" variant="h3" component="h2">Your application is with the store</Typography>
      <Typography sx={{ color: 'text.secondary', mt: 1, mb: 3 }}>
        Sent {shortDate(shop.createdAt)}. We'll email {shop.contactEmail} when the store decides.
      </Typography>
      {editing ? (
        <ShopForm initial={shop} submitLabel="Save changes" busyLabel="Saving…" busy={updating.isLoading} error={updating.error}
          onCancel={() => setEditing(false)}
          onSubmit={async (body) => { if (!(await update(body)).error) setEditing(false); }} />
      ) : (
        <>
          <Box component="dl" sx={{ m: 0, display: 'grid', gridTemplateColumns: { sm: '160px 1fr' }, gap: 1, '& dd': { m: 0, mb: { xs: 1, sm: 0 } } }}>
            <Typography component="dt" sx={{ color: 'text.secondary' }}>Shop name</Typography>
            <Typography component="dd" sx={{ fontWeight: 600 }}>{shop.name}</Typography>
            <Typography component="dt" sx={{ color: 'text.secondary' }}>About</Typography>
            <Typography component="dd" sx={{ whiteSpace: 'pre-line' }}>{shop.description || 'Nothing yet.'}</Typography>
            <Typography component="dt" sx={{ color: 'text.secondary' }}>Email for the store</Typography>
            <Typography component="dd">{shop.contactEmail}</Typography>
          </Box>
          <Button sx={{ mt: 2, ml: -1 }} onClick={() => setEditing(true)}>Edit application</Button>
        </>
      )}
    </Paper>
  );
}
