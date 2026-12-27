import { useState } from 'react';
import { useLocation, useNavigate } from 'react-router';
import { useSelector } from 'react-redux';
import IconButton from '@mui/material/IconButton';
import Snackbar from '@mui/material/Snackbar';
import Tooltip from '@mui/material/Tooltip';
import Favorite from '@mui/icons-material/Favorite';
import FavoriteBorder from '@mui/icons-material/FavoriteBorder';
import { selectUser } from '../app/authSlice';
import { errorMessage } from '../api/api';
import { useAddToWishlistMutation, useRemoveFromWishlistMutation } from '../api/wishlistApi';
import { useSavedIds } from '../hooks/useSavedIds';
import { palette } from '../theme';

/**
 * Heart that saves a product for later. Guests are sent to sign in and brought back.
 * variant "overlay" sits on a product image; "outlined" goes next to the Add to bag button.
 */
export default function WishlistButton({ product, variant = 'overlay' }) {
  const user = useSelector(selectUser);
  const navigate = useNavigate();
  const location = useLocation();
  const saved = useSavedIds().has(product.id);
  const [add] = useAddToWishlistMutation();
  const [remove] = useRemoveFromWishlistMutation();
  const [notice, setNotice] = useState(null);

  const toggle = async (event) => {
    event.preventDefault();
    event.stopPropagation();
    if (!user) {
      navigate('/signin', { state: { from: location.pathname + location.search } });
      return;
    }
    const result = saved ? await remove(product.id) : await add({ product });
    if (result.error) setNotice(errorMessage(result.error, 'Could not update your saved items. Try again.'));
  };

  const label = saved ? `Remove ${product.name} from saved items` : `Save ${product.name}`;
  const overlay = variant === 'overlay';
  return (
    <>
      <Tooltip title={saved ? 'Saved' : 'Save for later'}>
        <IconButton
          onClick={toggle}
          aria-label={label}
          aria-pressed={saved}
          size={overlay ? 'small' : 'large'}
          sx={overlay
            ? { bgcolor: 'rgba(255,255,255,0.92)', color: saved ? palette.ink : 'text.primary', boxShadow: '0 1px 2px rgba(27,42,65,0.18)',
              '&:hover': { bgcolor: '#FFFFFF' } }
            : { border: 1, borderColor: saved ? palette.ink : 'divider', borderRadius: 1, color: palette.ink, width: 52, height: 52 }}
        >
          {saved ? <Favorite fontSize={overlay ? 'small' : 'medium'} /> : <FavoriteBorder fontSize={overlay ? 'small' : 'medium'} />}
        </IconButton>
      </Tooltip>
      <Snackbar open={Boolean(notice)} autoHideDuration={5000} onClose={() => setNotice(null)} message={notice} />
    </>
  );
}
