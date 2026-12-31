import { useState } from 'react';
import Box from '@mui/material/Box';
import ImageOutlined from '@mui/icons-material/ImageOutlined';
import { imageSrc } from '../config';
import { palette } from '../theme';

/** A product or banner image with a quiet placeholder when there is no image or it fails to load. */
export default function ProductImage({ src, alt, ratio = '4 / 5', sx, ...rest }) {
  const [failed, setFailed] = useState(false);
  const url = imageSrc(src);
  return (
    <Box sx={{ position: 'relative', aspectRatio: ratio, bgcolor: '#E9EDF2', overflow: 'hidden', ...sx }} {...rest}>
      {url && !failed ? (
        <Box
          component="img"
          src={url}
          alt={alt}
          loading="lazy"
          onError={() => setFailed(true)}
          sx={{ width: '100%', height: '100%', objectFit: 'cover', display: 'block' }}
        />
      ) : (
        <Box sx={{ position: 'absolute', inset: 0, display: 'grid', placeItems: 'center', color: palette.muted }}>
          <ImageOutlined sx={{ fontSize: 40, opacity: 0.5 }} />
        </Box>
      )}
    </Box>
  );
}
