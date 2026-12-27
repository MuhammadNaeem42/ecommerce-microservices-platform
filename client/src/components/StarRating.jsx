import Box from '@mui/material/Box';
import Rating from '@mui/material/Rating';
import Typography from '@mui/material/Typography';

const one = (n) => Number(n).toFixed(1).replace(/\.0$/, '');

/** Average rating with the number of reviews, e.g. ★★★★☆ 4.5 (12). Renders nothing without reviews. */
export default function StarRating({ rating, count, size = 'small', showAverage = true }) {
  if (!count || rating == null) return null;
  const text = `Rated ${one(rating)} out of 5 from ${count} ${count === 1 ? 'review' : 'reviews'}`;
  return (
    <Box role="img" aria-label={text} sx={{ display: 'inline-flex', alignItems: 'center', gap: 0.5 }}>
      <Rating value={Number(rating)} precision={0.5} readOnly size={size} aria-hidden
        sx={{ color: '#B7791F', '& .MuiRating-iconEmpty': { color: 'rgba(27,42,65,0.25)' } }} />
      <Typography component="span" variant="body2" aria-hidden sx={{ color: 'text.secondary', fontWeight: 600 }}>
        {showAverage ? `${one(rating)} ` : ''}({count})
      </Typography>
    </Box>
  );
}
