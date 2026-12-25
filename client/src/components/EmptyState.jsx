import Box from '@mui/material/Box';
import Typography from '@mui/material/Typography';

export default function EmptyState({ icon, title, children, action }) {
  return (
    <Box sx={{ py: { xs: 6, md: 10 }, px: 2, maxWidth: 520 }}>
      {icon && <Box sx={{ color: 'text.secondary', mb: 2, '& svg': { fontSize: 40 } }}>{icon}</Box>}
      <Typography variant="h3" component="h2" sx={{ mb: 1 }}>{title}</Typography>
      {children && <Typography sx={{ color: 'text.secondary', mb: action ? 3 : 0 }}>{children}</Typography>}
      {action}
    </Box>
  );
}
