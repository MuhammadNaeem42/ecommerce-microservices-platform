import Chip from '@mui/material/Chip';
import { fulfillmentStatus, packageStatus, paymentStatus } from '../utils/format';

export function PaymentChip({ status }) {
  const s = paymentStatus(status);
  return <Chip size="small" label={s.label} color={s.color} variant={s.color === 'default' ? 'outlined' : 'filled'} />;
}

export function FulfillmentChip({ status }) {
  const s = fulfillmentStatus(status);
  return <Chip size="small" label={s.label} color={s.color} variant="outlined" />;
}

export function PackageChip({ status, label }) {
  const s = packageStatus(status);
  return <Chip size="small" label={label ?? s.label} color={s.color} variant="outlined" />;
}
