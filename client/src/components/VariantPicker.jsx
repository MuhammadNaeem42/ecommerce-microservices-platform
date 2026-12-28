import Box from '@mui/material/Box';
import ToggleButton from '@mui/material/ToggleButton';
import ToggleButtonGroup from '@mui/material/ToggleButtonGroup';
import Typography from '@mui/material/Typography';
import { palette } from '../theme';
import { findVariant } from '../utils/variants';

const unique = (values) => [...new Set(values.filter(Boolean))];

/** A colour name the browser can draw ("Black", "Navy"), for a small swatch beside it. */
function swatch(name) {
  const css = name.toLowerCase().replace(/\s+/g, '');
  return typeof CSS !== 'undefined' && CSS.supports?.('color', css) ? css : null;
}

/**
 * Colour and size buttons. A size that is sold out (in the chosen colour) stays visible but cannot be picked, so
 * shoppers can see it exists. error: shown when they try to add to the bag without choosing.
 */
export default function VariantPicker({ variants, color, size, onChange, error, sizeAction }) {
  const colors = unique(variants.map((v) => v.color));
  const sizes = unique(variants.map((v) => v.size));
  const stockOf = (c, s) => variants
    .filter((v) => (!c || v.color === c) && (!s || v.size === s))
    .reduce((n, v) => n + v.stock, 0);

  return (
    <Box sx={{ display: 'grid', gap: 2, mb: 2.5 }}>
      {colors.length > 0 && (
        <Box>
          <Typography id="colour-label" sx={{ fontWeight: 700, mb: 1 }}>
            Colour{color && <Box component="span" sx={{ fontWeight: 400, color: 'text.secondary' }}>: {color}</Box>}
          </Typography>
          <ToggleButtonGroup exclusive value={color} aria-labelledby="colour-label"
            onChange={(_, c) => onChange({ color: c, size })} sx={{ flexWrap: 'wrap', gap: 1 }}>
            {colors.map((c) => {
              const soldOut = stockOf(c, null) === 0;
              const dot = swatch(c);
              return (
                <ToggleButton key={c} value={c} aria-label={soldOut ? `${c}, sold out` : c}
                  sx={{ textTransform: 'none', borderRadius: '8px !important', border: `1px solid ${palette.line} !important`, px: 1.5, gap: 1,
                    color: soldOut ? 'text.disabled' : 'text.primary', '&.Mui-selected': { borderColor: `${palette.ink} !important`, boxShadow: `inset 0 0 0 1px ${palette.ink}` } }}>
                  {dot && <Box component="span" aria-hidden sx={{ width: 14, height: 14, borderRadius: '50%', bgcolor: dot, border: `1px solid ${palette.line}` }} />}
                  {c}
                </ToggleButton>
              );
            })}
          </ToggleButtonGroup>
        </Box>
      )}
      {sizes.length > 0 && (
        <Box>
          <Box sx={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 1, mb: 1 }}>
            <Typography id="size-label" sx={{ fontWeight: 700 }}>
              Size{size && <Box component="span" sx={{ fontWeight: 400, color: 'text.secondary' }}>: {size}</Box>}
            </Typography>
            {sizeAction}
          </Box>
          <ToggleButtonGroup exclusive value={size} aria-labelledby="size-label"
            onChange={(_, s) => onChange({ color, size: s })} sx={{ flexWrap: 'wrap', gap: 1 }}>
            {sizes.map((s) => {
              // a size missing in the chosen colour counts as sold out
              const available = color && colors.length ? findVariant(variants, color, s)?.stock > 0 : stockOf(null, s) > 0;
              return (
                <ToggleButton key={s} value={s} disabled={!available} aria-label={available ? s : `${s}, sold out`}
                  sx={{ minWidth: 52, borderRadius: '8px !important', border: `1px solid ${palette.line} !important`, fontWeight: 700,
                    '&.Mui-disabled': { textDecoration: 'line-through', color: 'text.disabled' },
                    '&.Mui-selected': { bgcolor: `${palette.ink} !important`, color: '#fff', borderColor: `${palette.ink} !important` } }}>
                  {s}
                </ToggleButton>
              );
            })}
          </ToggleButtonGroup>
        </Box>
      )}
      {error && <Typography role="alert" sx={{ color: 'error.main', fontWeight: 600 }}>{error}</Typography>}
    </Box>
  );
}
