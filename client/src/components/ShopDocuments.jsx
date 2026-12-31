import { useState } from 'react';
import { useSelector } from 'react-redux';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Typography from '@mui/material/Typography';
import DescriptionOutlined from '@mui/icons-material/DescriptionOutlined';
import { downloadFile } from '../api/download';
import { DOCUMENT_KINDS } from '../api/sellerApi';
import { shortDate } from '../utils/format';

const size = (bytes) => (bytes >= 1024 * 1024 ? `${(bytes / 1024 / 1024).toFixed(1)} MB` : `${Math.max(1, Math.round(bytes / 1024))} KB`);

/**
 * A shop's verification documents. They open through the signed-in user's own request (a plain link can't send
 * the token), as downloads. path(doc): where the file is; onRemove: when the seller may still remove them.
 */
export default function ShopDocuments({ documents, path, onRemove, busy }) {
  const token = useSelector((state) => state.auth.token);
  const [problem, setProblem] = useState(null);
  if (!documents.length) {
    return <Typography sx={{ color: 'text.secondary' }}>No documents yet.</Typography>;
  }
  const open = async (doc) => {
    setProblem(null);
    try {
      await downloadFile(path(doc), token, doc.name);
    } catch (e) {
      setProblem(e.message);
    }
  };
  return (
    <Box>
      {problem && <Alert severity="error" sx={{ mb: 1 }}>{problem}</Alert>}
      <Box component="ul" sx={{ listStyle: 'none', p: 0, m: 0 }}>
        {documents.map((d) => (
          <Box component="li" key={d.id} sx={{ display: 'flex', alignItems: 'center', gap: 1.5, py: 1, borderBottom: 1, borderColor: 'divider' }}>
            <DescriptionOutlined sx={{ color: 'text.secondary' }} />
            <Box sx={{ flex: 1, minWidth: 0 }}>
              <Typography sx={{ fontWeight: 600 }}>{DOCUMENT_KINDS[d.kind] ?? d.kind}</Typography>
              <Typography variant="body2" sx={{ color: 'text.secondary', overflowWrap: 'anywhere' }}>
                {d.name}, {size(d.size)}, added {shortDate(d.uploadedAt)}
              </Typography>
            </Box>
            <Button size="small" onClick={() => open(d)} aria-label={`Open ${d.name}`}>Open</Button>
            {onRemove && (
              <Button size="small" color="error" disabled={busy} onClick={() => onRemove(d)} aria-label={`Remove ${d.name}`}>Remove</Button>
            )}
          </Box>
        ))}
      </Box>
    </Box>
  );
}
