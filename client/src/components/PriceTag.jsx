import Box from '@mui/material/Box';
import { palette } from '../theme';
import { money } from '../utils/format';

/**
 * The price on a hang tag: a small card with a punched hole and a stitched edge, tilted like a tag
 * hanging from a garment.
 */
export default function PriceTag({ price, currency, size = 'small', tilt = true }) {
  const large = size === 'large';
  return (
    <Box
      component="span"
      sx={{
        display: 'inline-flex',
        alignItems: 'center',
        gap: large ? 1.25 : 0.75,
        pl: large ? 1.25 : 0.75,
        pr: large ? 2 : 1.25,
        py: large ? 0.75 : 0.25,
        bgcolor: '#FFFFFF',
        color: palette.ink,
        border: `1px solid ${palette.ink}`,
        borderRadius: '3px 10px 10px 3px',
        outline: `1px dashed ${palette.stitch}`,
        outlineOffset: '-4px',
        transform: tilt ? 'rotate(-3deg)' : 'none',
        fontFamily: '"Bricolage Grotesque Variable", sans-serif',
        fontWeight: 700,
        fontSize: large ? '1.6rem' : '0.95rem',
        lineHeight: 1.4,
        whiteSpace: 'nowrap',
      }}
    >
      <Box
        component="span"
        aria-hidden
        sx={{
          width: large ? 9 : 6,
          height: large ? 9 : 6,
          borderRadius: '50%',
          border: `1.5px solid ${palette.ink}`,
          flexShrink: 0,
        }}
      />
      {money(price, currency)}
    </Box>
  );
}
